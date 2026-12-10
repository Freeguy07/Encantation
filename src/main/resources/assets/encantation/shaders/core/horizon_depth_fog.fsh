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
// x = fresnelStrength, y = waterOpacitySkyExposure (0 when inactive)
uniform vec2 WaterOpacityParams;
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

// Shared fog distance + curve matching vanilla fog.glsl and ScreenSpaceHorizonFogMath
// (0 = SPHERE, 1 = CYLINDER) with degenerate-span guard.
float computeFogFactor(vec3 offset, float fogStart, float fogEnd, int fogShape) {
    float fogDist = (fogShape == 1)
            ? max(length(offset.xz), abs(offset.y))
            : length(offset);
    if (fogEnd <= fogStart + 0.001) {
        return fogDist >= fogEnd ? 1.0 : 0.0;
    }
    return smoothstep(fogStart, fogEnd, fogDist);
}

// Ultra-low-altitude edge-preserving 1-texel horizontal surface check.
// Evaluates the 4 immediate DepthSampler neighbors, skips sky pixels and screen-border clamps,
// and picks the side with smaller |neighbor.y - center.y| along X and Y so flat ocean strips
// even 0.15-0.5 blocks below the camera stay locked to the water plane up to the horizon/coastline.
// Validates horizontal flatness via edge-preserving slopes while keeping vertical glass panes/windows
// and sloped roofs reliably rejected at all distances and FOVs (including spyglass zoom).
float estimateHorizontalMask(vec2 uv, vec3 centerOffset) {
    vec2 texelSize = 1.0 / max(vec2(textureSize(DepthSampler, 0)), vec2(1.0));
    vec2 uvL = uv - vec2(texelSize.x, 0.0);
    vec2 uvR = uv + vec2(texelSize.x, 0.0);
    vec2 uvD = uv - vec2(0.0, texelSize.y);
    vec2 uvU = uv + vec2(0.0, texelSize.y);

    bool validL = false;
    bool validR = false;
    bool validD = false;
    bool validU = false;
    vec3 offL = vec3(0.0);
    vec3 offR = vec3(0.0);
    vec3 offD = vec3(0.0);
    vec3 offU = vec3(0.0);

    if (uvL.x >= 0.0) {
        float dL = texture(DepthSampler, uvL).r;
        if (dL < 0.99999) {
            offL = reconstructWorldOffset(uvL, dL, validL);
        }
    }
    if (uvR.x <= 1.0) {
        float dR = texture(DepthSampler, uvR).r;
        if (dR < 0.99999) {
            offR = reconstructWorldOffset(uvR, dR, validR);
        }
    }
    if (uvD.y >= 0.0) {
        float dD = texture(DepthSampler, uvD).r;
        if (dD < 0.99999) {
            offD = reconstructWorldOffset(uvD, dD, validD);
        }
    }
    if (uvU.y <= 1.0) {
        float dU = texture(DepthSampler, uvU).r;
        if (dU < 0.99999) {
            offU = reconstructWorldOffset(uvU, dU, validU);
        }
    }

    if ((!validL && !validR) || (!validD && !validU)) {
        return 0.0;
    }

    bool pickL = validL && (!validR || abs(offL.y - centerOffset.y) <= abs(offR.y - centerOffset.y));
    bool pickD = validD && (!validU || abs(offD.y - centerOffset.y) <= abs(offU.y - centerOffset.y));

    vec3 tX = pickL ? (centerOffset - offL) : (offR - centerOffset);
    vec3 tY = pickD ? (centerOffset - offD) : (offU - centerOffset);

    // 0.05m floor along X absorbs minor 24-bit depth quantization noise at grazing angles & spyglass zoom;
    // Y floor is capped proportionally to |tY| so vertical glass panes remain strictly rejected at all distances.
    float slopeX = abs(tX.y) / max(length(tX.xz), 0.05);
    float yHorizFloor = min(0.05, max(length(tY) * 0.25, 0.002));
    float slopeY = abs(tY.y) / max(length(tY.xz), yHorizFloor);
    return 1.0 - smoothstep(0.42, 0.78, max(slopeX, slopeY));
}

void main() {
    vec4 sceneColor = texture(DiffuseSampler, texCoord);
    float depth = texture(DepthSampler, texCoord).r;

    // Leave sky dome, sun, moon, and stars untouched
    if (depth >= 0.99999) {
        fragColor = sceneColor;
        return;
    }

    bool validOffset;
    vec3 worldOffset = reconstructWorldOffset(texCoord, depth, validOffset);
    if (!validOffset) {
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

    // Stage 1: Fog-matched seabed water opacity (evaluated BEFORE directional distance fog and
    // before fogFactor early return so underwater terrain and kelp fade in lockstep with live
    // FogStart / FogEnd / FogShape at every camera altitude).
    // Strict viewDir.y < 0.0 guard skips overhead translucent surfaces (e.g. stained-glass skylights).
    float waterSkyExposure = WaterOpacityParams.y;
    if (waterSkyExposure > 0.001 && hasViewDir && viewDir.y < 0.0) {
        float opaqueDepth = texture(OpaqueDepthSampler, texCoord).r;
        // Minimal raw inequality paired with a linear world-distance check below to avoid
        // 24-bit nonlinear depth blind spots at long range.
        if (depth < opaqueDepth) {
            bool hasWaterColumn = false;
            float seabedFogFactor = 0.0;
            if (opaqueDepth >= 0.99999) {
                // Chunk-edge sky/void behind detected water is cleanly hidden at full sky exposure
                hasWaterColumn = true;
                seabedFogFactor = 1.0;
            } else {
                bool validSeabed;
                vec3 seabedOffset = reconstructWorldOffset(texCoord, opaqueDepth, validSeabed);
                if (validSeabed && (length(seabedOffset) - surfaceDist) > 0.08) {
                    hasWaterColumn = true;
                    seabedFogFactor = computeFogFactor(
                            seabedOffset, HorizonFogStart, HorizonFogEnd, HorizonFogShape
                    );
                }
            }

            if (hasWaterColumn && seabedFogFactor > 0.0001) {
                float horizontalMask = estimateHorizontalMask(texCoord, worldOffset);
                float waterOpacity = clamp(seabedFogFactor, 0.0, 1.0) * horizontalMask * waterSkyExposure;
                if (waterOpacity > 0.0001) {
                    vec3 opaqueWaterColor = clamp(DeepWaterBodyColor, 0.0, 1.0);
                    float fresnelStrength = clamp(WaterOpacityParams.x, 0.0, 1.0);
                    float oneMinusCos = 1.0 - clamp(abs(viewDir.y), 0.0, 1.0);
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

    // Stage 2: Directional screen-space horizon distance fog at the surface position (worldOffset)
    float fogFactor = computeFogFactor(worldOffset, HorizonFogStart, HorizonFogEnd, HorizonFogShape);

    if (fogFactor <= 0.0001) {
        fragColor = vec4(workingRgb, sceneColor.a);
        return;
    }

    vec3 pixelFogColor = baseColor;

    if (DirectionalWeight > 0.001 && hasViewDir) {
        // Suppress tight solar Mie core on foreground/midground terrain ridges while finishing
        // convergence cleanly ahead of the chunk edge (fogFactor = 0.85).
        float farMieRamp = smoothstep(0.45, 0.85, fogFactor);
        float farMieWeight = farMieRamp * farMieRamp;

        float solarSide;
        vec3 skyColor = evaluateAtmosphericSky(viewDir, baseColor, baseSky, HorizonLift, farMieWeight, solarSide);

        float effDirWeight = clamp(DirectionalWeight, 0.0, 1.0);
        pixelFogColor = mix(baseColor, skyColor, effDirWeight);

        // Mid-range haze softness finishes converging ahead of the chunk edge (fogFactor = 0.88)
        // for zero luminance seam against twilight_horizon.fsh.
        float midRangeMask = 1.0 - smoothstep(0.50, 0.88, fogFactor);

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

    // Blend in linear light space so dark navy oceans lift cleanly into bright sunsets without an sRGB dip,
    // then apply subtle interleaved gradient noise dithering (~1/255) to prevent 8-bit banding.
    vec3 foggedRgb = mixLinearSrgb(workingRgb, clamp(pixelFogColor, 0.0, 1.0), fogFactor);
    float dither = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)))) - 0.5;
    vec3 outRgb = clamp(foggedRgb + dither / 255.0, 0.0, 1.0);

    fragColor = vec4(outRgb, sceneColor.a);
}
