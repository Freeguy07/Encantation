#version 150

uniform sampler2D DiffuseSampler;
uniform sampler2D DepthSampler;
uniform sampler2D OpaqueDepthSampler;

uniform mat4 InvProjMat;
uniform mat4 InvViewRotMat;

uniform float HorizonFogStart;
uniform float HorizonFogEnd;
uniform int HorizonFogShape;

uniform vec3 BaseFogColor;
uniform vec3 BaseSkyColor;
uniform float HorizonLift;
uniform float DirectionalWeight;
// x = morningMistDiffusion, y = stormHazeDiffusion, z/w = reserved
uniform vec4 MorningMistParams;

// Shared TwilightHorizonRenderer atmospheric uniforms
uniform vec3 SunDir;
uniform vec3 HorizonColor;
uniform vec3 MidSkyColor;
uniform vec3 ZenithColor;
uniform vec3 AntiSolarShadowColor;
uniform vec3 AntiSolarBeltColor;
uniform vec3 MieHaloColor;
// x = envelope, y = solarGlow, z = afterglow, w = antiSolarStrength
uniform vec4 TwilightWeights;
// x = mieStrength, y = mieTightness, z = overcastDamping, w = dramaIntensity
uniform vec4 ScatteringParams;
uniform float SunVisibility;

// Distant water opacity uniforms
// x = startDist, y = endDist, z = fresnelStrength, w = waterOpacitySkyExposure (0 when inactive)
uniform vec4 WaterOpacityParams;
uniform vec3 DeepWaterBodyColor;

in vec2 texCoord;

out vec4 fragColor;

vec3 safePow3(vec3 c, float p) {
    vec3 clamped = max(c, vec3(0.0));
    return mix(vec3(0.0), pow(max(clamped, vec3(1e-6)), vec3(p)), greaterThan(clamped, vec3(0.0)));
}

vec3 srgbToLinear(vec3 c) {
    return safePow3(clamp(c, 0.0, 1.0), 2.2);
}

vec3 linearToSrgb(vec3 c) {
    return clamp(safePow3(clamp(c, 0.0, 1.0), 1.0 / 2.2), 0.0, 1.0);
}

vec3 mixLinearSrgb(vec3 a, vec3 b, float t) {
    vec3 linA = srgbToLinear(a);
    vec3 linB = srgbToLinear(b);
    return linearToSrgb(mix(linA, linB, clamp(t, 0.0, 1.0)));
}

float atmosphereHorizonWeight(float elevPos, float horizonLift) {
    float e = clamp(elevPos, 0.0, 1.0);
    float oneMinusE = 1.0 - e;
    if (oneMinusE <= 0.0) {
        return 0.0;
    }
    float lift = clamp(horizonLift, 0.0, 1.0);
    float broadExp = mix(2.6, 1.85, lift);
    float veilExp = mix(7.0, 4.5, lift);
    float veilShare = mix(0.28, 0.36, lift);
    float safeBase = max(oneMinusE, 1e-6);
    float broad = pow(safeBase, broadExp);
    float veil = pow(safeBase, veilExp);
    return clamp((1.0 - veilShare) * broad + veilShare * veil, 0.0, 1.0);
}

// Keep canonical all-day/all-night horizon-clamped atmospheric evaluation synchronized with
// twilight_horizon.fsh, gradient_clouds.fsh, and ScreenSpaceHorizonFogMath.evaluatePixelFogColorInto
vec3 evaluateAtmosphericSky(vec3 dir, vec3 baseFog, vec3 baseSky, float horizonLift, float tightMieWeight, out float outSolarSide) {
    outSolarSide = 0.0;

    float horizLenSq = dot(dir.xz, dir.xz);
    float horizLen = sqrt(horizLenSq);
    float poleAzimuthMask = smoothstep(0.0, 0.08, horizLen);

    float elevPos = max(dir.y, 0.0);
    float horizonWeight = atmosphereHorizonWeight(elevPos, horizonLift);
    vec3 baseAtmosphere = mixLinearSrgb(baseSky, baseFog, horizonWeight);

    float envelope = TwilightWeights.x;
    if (envelope <= 0.001) {
        return baseAtmosphere;
    }

    vec3 evalDir;
    if (dir.y >= 0.0) {
        evalDir = dir;
    } else if (horizLenSq > 1e-8) {
        evalDir = vec3(dir.x / horizLen, 0.0, dir.z / horizLen);
    } else {
        evalDir = vec3(0.0, 1.0, 0.0);
    }

    float sunDot = dot(evalDir, SunDir);
    if (dir.y < 0.0) {
        sunDot *= poleAzimuthMask;
    }

    float sHorizLenSq = dot(SunDir.xz, SunDir.xz);
    float horizSunDot = 0.0;
    if (horizLenSq > 1e-6 && sHorizLenSq > 1e-6) {
        vec2 vHoriz = dir.xz / horizLen;
        vec2 sHoriz = SunDir.xz * inversesqrt(sHorizLenSq);
        horizSunDot = clamp(dot(vHoriz, sHoriz), -1.0, 1.0) * poleAzimuthMask;
    }

    float solarSide = smoothstep(-0.35, 0.85, horizSunDot);
    float antiSolarSide = smoothstep(0.15, 0.92, -horizSunDot);
    outSolarSide = solarSide;

    float midPivot = mix(0.14, 0.28, solarSide);
    float lowT = smoothstep(0.0, midPivot, elevPos);
    float highT = smoothstep(midPivot * 0.65, 0.82, elevPos);

    vec3 grad = mix(HorizonColor, MidSkyColor, lowT);
    grad = mix(grad, ZenithColor, highT);

    float solarBandLift = (1.0 - smoothstep(0.0, 0.34, elevPos)) * solarSide * TwilightWeights.y;
    grad = mix(grad, HorizonColor, solarBandLift * 0.42);

    float antiSolarStrength = TwilightWeights.w;
    if (antiSolarStrength > 0.001 && antiSolarSide > 0.001) {
        float shadowMask = (1.0 - smoothstep(0.015, 0.12, elevPos)) * antiSolarSide * antiSolarStrength;
        float beltRise = smoothstep(0.035, 0.115, elevPos);
        float beltFall = 1.0 - smoothstep(0.125, 0.26, elevPos);
        float beltMask = beltRise * beltFall * antiSolarSide * antiSolarStrength;

        grad = mix(grad, AntiSolarShadowColor, clamp(shadowMask * 0.78, 0.0, 1.0));
        grad = mix(grad, AntiSolarBeltColor, clamp(beltMask * 0.62, 0.0, 1.0));
    }

    float mieStrength = ScatteringParams.x;
    if (mieStrength > 0.001 && sunDot > 0.0) {
        float aligned = min(sunDot, 1.0);
        float tightness = max(ScatteringParams.y, 2.0);
        float tight = pow(aligned, tightness);
        float broad = pow(aligned, max(2.5, tightness * 0.28));
        float sunGlare = 0.15 + 0.85 * clamp(SunVisibility, 0.0, 1.0);
        float mieAdd = (tight * 0.52 * sunGlare * tightMieWeight + broad * 0.24) * mieStrength;
        grad += MieHaloColor * mieAdd;
    }

    float horizonCoverage = 1.0 - smoothstep(0.05, 0.72, elevPos);
    float directionalCoverage = mix(0.58, 0.94, horizonCoverage) + solarSide * horizonCoverage * 0.06;
    float alpha = clamp(envelope * directionalCoverage, 0.0, 1.0);

    return mixLinearSrgb(baseAtmosphere, clamp(grad, 0.0, 1.0), alpha);
}

vec3 reconstructWorldOffset(vec2 uv, float depthValue, out bool valid) {
    vec4 ndc = vec4(uv * 2.0 - 1.0, depthValue * 2.0 - 1.0, 1.0);
    vec4 viewPosH = InvProjMat * ndc;
    if (abs(viewPosH.w) < 1e-6) {
        valid = false;
        return vec3(0.0);
    }
    valid = true;
    vec3 viewPos = viewPosH.xyz / viewPosH.w;
    return (InvViewRotMat * vec4(viewPos, 0.0)).xyz;
}

// Quantization-immune multi-pixel surface horizontality test.
// 1-pixel dFdx/dFdy on a 24-bit hyperbolic depth buffer at 100-240 blocks (especially under spyglass zoom)
// suffers from depth-step staircase noise that tilts flat water normals away from +Y. Using a 5-pixel
// closer-depth sided tap suppresses quantization noise and avoids silhouette jumps across boats/shorelines.
float estimateHorizontalMask(vec2 uv, float centerDepth, vec3 centerOffset, vec3 fallbackCross) {
    vec2 invRes = 1.0 / max(vec2(textureSize(DepthSampler, 0)), vec2(1.0));
    vec2 stepX = vec2(invRes.x * 5.0, 0.0);
    vec2 stepY = vec2(0.0, invRes.y * 5.0);

    vec2 uvL = clamp(uv - stepX, vec2(0.0), vec2(1.0));
    vec2 uvR = clamp(uv + stepX, vec2(0.0), vec2(1.0));
    vec2 uvD = clamp(uv - stepY, vec2(0.0), vec2(1.0));
    vec2 uvU = clamp(uv + stepY, vec2(0.0), vec2(1.0));

    float dL = texture(DepthSampler, uvL).r;
    float dR = texture(DepthSampler, uvR).r;
    float dD = texture(DepthSampler, uvD).r;
    float dU = texture(DepthSampler, uvU).r;

    bool useL = (dL < 0.99999) && (dR >= 0.99999 || abs(dL - centerDepth) <= abs(dR - centerDepth));
    bool useD = (dD < 0.99999) && (dU >= 0.99999 || abs(dD - centerDepth) <= abs(dU - centerDepth));

    float dX = useL ? dL : dR;
    vec2 uvX = useL ? uvL : uvR;
    float dY = useD ? dD : dU;
    vec2 uvY = useD ? uvD : uvU;

    vec3 nCross = fallbackCross;
    if (dX < 0.99999 && dY < 0.99999) {
        bool validX;
        bool validY;
        vec3 offX = reconstructWorldOffset(uvX, dX, validX);
        vec3 offY = reconstructWorldOffset(uvY, dY, validY);
        if (validX && validY) {
            vec3 tX = useL ? (centerOffset - offX) : (offX - centerOffset);
            vec3 tY = useD ? (centerOffset - offY) : (offY - centerOffset);
            vec3 wideCross = cross(tX, tY);
            if (dot(wideCross, wideCross) > 1e-12) {
                nCross = wideCross;
            }
        }
    }

    float crossLenSq = dot(nCross, nCross);
    if (crossLenSq <= 1e-12) {
        return 0.0;
    }
    vec3 surfNormal = nCross * inversesqrt(crossLenSq);
    return smoothstep(0.76, 0.90, abs(surfNormal.y));
}

void main() {
    vec4 sceneColor = texture(DiffuseSampler, texCoord);
    float depth = texture(DepthSampler, texCoord).r;

    // Reconstruct worldOffset and evaluate 2x2 quad derivatives UNCONDITIONALLY before any
    // divergent branch so fallback normals stay artifact-free along shorelines and horizons.
    bool validOffset;
    vec3 worldOffset = reconstructWorldOffset(texCoord, depth, validOffset);
    vec3 rawCross = cross(dFdx(worldOffset), dFdy(worldOffset));

    // Leave sky dome, sun, moon, and stars untouched
    if (depth >= 0.99999 || !validOffset) {
        fragColor = sceneColor;
        return;
    }

    vec3 baseColor = clamp(BaseFogColor, 0.0, 1.0);
    vec3 baseSky = clamp(BaseSkyColor, 0.0, 1.0);
    vec3 workingRgb = sceneColor.rgb;

    float offsetLenSq = dot(worldOffset, worldOffset);
    float surfaceDist = sqrt(offsetLenSq);
    bool hasViewDir = offsetLenSq > 1e-10;
    vec3 viewDir = hasViewDir ? (worldOffset * inversesqrt(offsetLenSq)) : vec3(0.0, -1.0, 0.0);

    // Distance-based water opacity (evaluated BEFORE distance fog and before fogFactor early return)
    float waterSkyExposure = WaterOpacityParams.w;
    if (waterSkyExposure > 0.001 && hasViewDir && viewDir.y <= 0.05) {
        float opaqueDepth = texture(OpaqueDepthSampler, texCoord).r;
        // 24-bit hyperbolic depth ULP is ~6e-8; use 1e-7 (~2 ULPs) so distant seabed/kelp at 150-240m
        // are never dropped by raw depth epsilon while world-space rayThickness performs meter filtering.
        if (depth < opaqueDepth - 1e-7) {
            float waterStart = WaterOpacityParams.x;
            float waterEnd = WaterOpacityParams.y;
            float distRamp;
            if (waterEnd <= waterStart + 0.001) {
                distRamp = surfaceDist >= waterEnd ? 1.0 : 0.0;
            } else {
                distRamp = smoothstep(waterStart, waterEnd, surfaceDist);
            }
            if (distRamp > 0.0001) {
                float horizontalMask = estimateHorizontalMask(texCoord, depth, worldOffset, rawCross);
                if (horizontalMask > 0.001) {
                    float rayThickness = 0.0;
                    bool hasThickness = false;
                    if (opaqueDepth < 0.99999) {
                        bool validSeabed;
                        vec3 seabedOffset = reconstructWorldOffset(texCoord, opaqueDepth, validSeabed);
                        if (validSeabed) {
                            rayThickness = max(length(seabedOffset) - surfaceDist, 0.0);
                            hasThickness = true;
                        }
                    } else if (surfaceDist >= waterEnd * 0.85 && viewDir.y < 0.0) {
                        // Far chunk-edge ocean ray exiting into unloaded void beneath the horizon
                        rayThickness = 16.0;
                        hasThickness = true;
                    }

                    if (hasThickness) {
                        float minThick = mix(1.2, 0.20, distRamp);
                        float maxThick = mix(5.0, 1.50, distRamp);
                        float thicknessRamp = smoothstep(minThick, maxThick, rayThickness);
                        float absY = clamp(abs(viewDir.y), 0.0, 1.0);
                        float oneMinusCos = 1.0 - absY;
                        float grazingBoost = 1.0 + 0.25 * (oneMinusCos * oneMinusCos * oneMinusCos);
                        float waterOpacity = clamp(distRamp * thicknessRamp * grazingBoost, 0.0, 1.0)
                                * horizontalMask * waterSkyExposure;
                        if (waterOpacity > 0.0001) {
                            vec3 opaqueWaterColor = clamp(DeepWaterBodyColor, 0.0, 1.0);
                            float fresnelStrength = clamp(WaterOpacityParams.z, 0.0, 1.0);
                            float f2 = oneMinusCos * oneMinusCos;
                            float fresnel = clamp(
                                    f2 * f2 * 0.45 * fresnelStrength * clamp(DirectionalWeight, 0.0, 1.0),
                                    0.0,
                                    0.45
                            );
                            if (fresnel > 0.001) {
                                vec3 reflectDir = normalize(vec3(viewDir.x, max(-viewDir.y, 0.02), viewDir.z));
                                float dummySolarSide;
                                vec3 reflectedSky = evaluateAtmosphericSky(
                                        reflectDir, baseColor, baseSky, HorizonLift, 0.0, dummySolarSide
                                );
                                opaqueWaterColor = mix(opaqueWaterColor, reflectedSky, fresnel);
                            }
                            workingRgb = mix(workingRgb, opaqueWaterColor, waterOpacity);
                        }
                    }
                }
            }
        }
    }

    // Match vanilla fog.glsl distance calculation (0 = SPHERE, 1 = CYLINDER)
    float fogDist;
    if (HorizonFogShape == 1) {
        fogDist = max(length(worldOffset.xz), abs(worldOffset.y));
    } else {
        fogDist = surfaceDist;
    }

    // Guard smoothstep against degenerate HorizonFogEnd <= HorizonFogStart
    float fogFactor;
    if (HorizonFogEnd <= HorizonFogStart + 0.001) {
        fogFactor = fogDist >= HorizonFogEnd ? 1.0 : 0.0;
    } else {
        fogFactor = smoothstep(HorizonFogStart, HorizonFogEnd, fogDist);
    }

    if (fogFactor <= 0.0001) {
        fragColor = vec4(workingRgb, sceneColor.a);
        return;
    }

    vec3 pixelFogColor = baseColor;

    if (DirectionalWeight > 0.001 && hasViewDir) {
        // Suppress tight solar Mie core on foreground/midground terrain ridges while converging cleanly at fogFactor = 1.0
        float farMieRamp = smoothstep(0.55, 1.0, fogFactor);
        float farMieWeight = farMieRamp * farMieRamp;

        float solarSide;
        vec3 skyColor = evaluateAtmosphericSky(viewDir, baseColor, baseSky, HorizonLift, farMieWeight, solarSide);

        float effDirWeight = clamp(DirectionalWeight, 0.0, 1.0);
        pixelFogColor = mix(baseColor, skyColor, effDirWeight);

        // Mid-range haze softness tapers cleanly to 0 as fogFactor -> 1.0 for zero horizon seam
        float midRangeMask = 1.0 - smoothstep(0.60, 1.0, fogFactor);

        float morningMistDiffusion = MorningMistParams.x;
        if (TwilightWeights.x > 0.001 && morningMistDiffusion > 0.001 && effDirWeight > 0.001 && midRangeMask > 0.001) {
            vec3 pastelMist = mix(vec3(0.68, 0.72, 0.84), vec3(0.95, 0.80, 0.64), solarSide);
            vec3 mistTarget = mix(baseColor, pastelMist, 0.45);
            float mistBlend = clamp(morningMistDiffusion * midRangeMask * effDirWeight * 0.48, 0.0, 1.0);
            pixelFogColor = mix(pixelFogColor, mistTarget, mistBlend);
        }

        float stormHazeDiffusion = MorningMistParams.y;
        if (stormHazeDiffusion > 0.001 && midRangeMask > 0.001) {
            float stormBlend = clamp(stormHazeDiffusion * midRangeMask * 0.42, 0.0, 1.0);
            pixelFogColor = mix(pixelFogColor, baseColor, stormBlend);
        }
    }

    // Subtle triangular-like interleaved gradient noise dithering (~1/255) to prevent 8-bit banding across distant fog
    float dither = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)))) - 0.5;
    vec3 outRgb = clamp(mix(workingRgb, clamp(pixelFogColor, 0.0, 1.0), fogFactor) + dither / 255.0, 0.0, 1.0);

    fragColor = vec4(outRgb, sceneColor.a);
}
