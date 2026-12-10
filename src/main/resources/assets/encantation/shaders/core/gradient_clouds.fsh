#version 150

uniform vec4 ColorModulator;
uniform vec4 FogColor;
uniform float CloudThickness;
uniform float CloudFadeStart;
uniform float CloudFadeEnd;
uniform float VerticalGradientEnabled;
uniform float FogBlendAmount;
uniform vec3 SunDirection;
uniform float SunHighlightStrength;
uniform float MoonHighlightStrength;
uniform vec3 SunHighlightColor;
uniform vec3 MoonHighlightColor;
uniform float TwilightStrength;
uniform vec3 TwilightWarmColor;
uniform vec3 TwilightCoolColor;
uniform vec3 TwilightAmbientColor;
uniform vec3 TwilightBounceColor;

// Shared TwilightHorizonRenderer atmospheric uniforms for exact per-pixel horizon aerial perspective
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
uniform vec3 BaseSkyColor;
uniform float HorizonLift;
uniform float AtmosphereActive;
// x = active (0.0 or 1.0), y = fogStart, z = fogEnd, w = fogShape (0.0 = SPHERE, 1.0 = CYLINDER)
uniform vec4 MediumFogParams;

in float vertexDistance;
in vec4 vertexColor;
in float cloudLocalY;
in vec3 worldRelPos;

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

// Canonical all-day/all-night horizon-clamped atmospheric sky evaluation synchronized with
// twilight_horizon.fsh, horizon_depth_fog.fsh, and TwilightHorizonMath.evaluateSkyDirectionRgb
vec3 evaluateAtmosphericSky(vec3 dir, vec3 baseFog, vec3 baseSky, float horizonLift) {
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

    float sunDot = dot(evalDir, SunDirection);
    if (dir.y < 0.0) {
        sunDot *= poleAzimuthMask;
    }

    float sHorizLenSq = dot(SunDirection.xz, SunDirection.xz);
    float horizSunDot = 0.0;
    if (horizLenSq > 1e-6 && sHorizLenSq > 1e-6) {
        vec2 vHoriz = dir.xz / horizLen;
        vec2 sHoriz = SunDirection.xz * inversesqrt(sHorizLenSq);
        horizSunDot = clamp(dot(vHoriz, sHoriz), -1.0, 1.0) * poleAzimuthMask;
    }

    float solarSide = smoothstep(-0.35, 0.85, horizSunDot);
    float antiSolarSide = smoothstep(0.15, 0.92, -horizSunDot);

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
        float mieAdd = (tight * 0.52 * sunGlare + broad * 0.24) * mieStrength;
        grad += MieHaloColor * mieAdd;
    }

    float horizonCoverage = 1.0 - smoothstep(0.05, 0.72, elevPos);
    float directionalCoverage = mix(0.58, 0.94, horizonCoverage) + solarSide * horizonCoverage * 0.06;
    float alpha = clamp(envelope * directionalCoverage, 0.0, 1.0);

    return mixLinearSrgb(baseAtmosphere, clamp(grad, 0.0, 1.0), alpha);
}

void main() {
    vec4 color = vertexColor * ColorModulator;

    float sunStrength = clamp(SunHighlightStrength, 0.0, 1.0);
    float moonStrength = clamp(MoonHighlightStrength, 0.0, 1.0);
    float twilightStrength = clamp(TwilightStrength, 0.0, 1.0);
    float twilightEnvelope = clamp(TwilightWeights.x, 0.0, 1.0);
    float rawAtmoActive = clamp(AtmosphereActive, 0.0, 1.0);
    float atmoActive = rawAtmoActive;

    float relLen = length(worldRelPos);
    vec3 viewDir = relLen > 0.0001 ? (worldRelPos / relLen) : vec3(0.0, 1.0, 0.0);

    float mediumFogFactor = 0.0;
    if (MediumFogParams.x > 0.5) {
        float mediumFogDist = MediumFogParams.w >= 0.5
                ? max(length(worldRelPos.xz), abs(worldRelPos.y))
                : relLen;
        float mediumSpan = MediumFogParams.z - MediumFogParams.y;
        if (mediumSpan <= 1e-4) {
            mediumFogFactor = mediumFogDist >= MediumFogParams.z ? 1.0 : 0.0;
        } else {
            float t = clamp((mediumFogDist - MediumFogParams.y) / mediumSpan, 0.0, 1.0);
            mediumFogFactor = t * t * (3.0 - 2.0 * t);
        }
        if (mediumFogFactor >= 0.999) {
            discard;
        }
        float mediumClearWeight = 1.0 - mediumFogFactor;
        sunStrength *= mediumClearWeight;
        moonStrength *= mediumClearWeight;
        twilightStrength *= mediumClearWeight;
        twilightEnvelope *= mediumClearWeight;
        atmoActive *= mediumClearWeight;
    }

    vec3 baseFogRgb = clamp(FogColor.rgb, 0.0, 1.0);
    vec3 baseSkyRgb = clamp(BaseSkyColor, 0.0, 1.0);
    vec3 skyBehindCloud = baseFogRgb;
    if ((atmoActive > 0.001 || twilightEnvelope > 0.001) && relLen > 0.0001) {
        vec3 effectiveZenith = rawAtmoActive > 0.5 ? baseSkyRgb : baseFogRgb;
        skyBehindCloud = evaluateAtmosphericSky(viewDir, baseFogRgb, effectiveZenith, HorizonLift);
    }

    // Blend cloud RGB toward the continuous atmospheric sky behind it across day, twilight, and night
    float skyTintWeight = max(atmoActive * 0.85, twilightStrength * 0.75);
    vec3 effectiveFogTint = mix(baseFogRgb, skyBehindCloud, skyTintWeight);
    color.rgb = mix(color.rgb, effectiveFogTint, clamp(FogBlendAmount, 0.0, 1.0));

    // Explicit cloud-distance aerial perspective (independent of suppressed vanilla FogStart/FogEnd):
    // full directional dissolve during twilight plus gentle far-horizon atmospheric dissolve during day/night
    float distNorm = clamp(vertexDistance / max(CloudFadeEnd, 1.0), 0.0, 1.0);
    float grazingBoost = 1.0 - smoothstep(0.02, 0.26, abs(viewDir.y));
    float twilightAerialEnv = smoothstep(0.0, 0.25, twilightEnvelope);
    float twilightAerial = smoothstep(0.32, 0.96, distNorm) * (0.72 + 0.28 * grazingBoost) * twilightAerialEnv;
    float dayNightAerial = atmoActive * smoothstep(0.50, 0.98, distNorm) * (0.35 + 0.55 * grazingBoost);
    float aerialBlend = clamp(max(twilightAerial, dayNightAerial), 0.0, 0.96);

    // Backlight clouds when the sun (golden-yellow) or moon (silver-blue) passes behind them,
    // and apply chromatic twilight sky-lit ambient/bounce + directional warm/cool shading.
    // Keep constants in sync with GradientCloudMath.celestialBacklightFactor / applyCloudTwilightShadingInto.
    if (relLen > 0.0001 && (sunStrength > 0.0001 || moonStrength > 0.0001 || twilightStrength > 0.0001 || aerialBlend > 0.0005)) {
        float sunAlign = dot(viewDir, SunDirection);
        float moonAlign = -sunAlign;

        float totalGlow = 0.0;
        if (twilightStrength > 0.0001) {
            float heightT = clamp(cloudLocalY / max(CloudThickness, 0.001), 0.0, 1.0);
            float baseMask = 1.0 - heightT;
            float sunSide = smoothstep(-0.25, 0.85, sunAlign);
            float antiSide = smoothstep(-0.25, 0.85, -sunAlign);

            // Universal twilight sky-lit ambient/shadow fill preserving crisp 3D face shading
            float faceLuma = clamp(dot(vertexColor.rgb, vec3(0.299, 0.587, 0.114)), 0.0, 1.0);
            float faceShadeScale = mix(0.84, 1.08, smoothstep(0.70, 1.0, faceLuma));
            vec3 ambientTarget = clamp(TwilightAmbientColor * faceShadeScale, 0.0, 1.0);
            color.rgb = mix(color.rgb, ambientTarget, clamp(twilightStrength * 0.62, 0.0, 0.72));

            // Subtle horizon-bounce fill on cloud undersides and horizon-facing edges
            float bounceMask = (0.35 + 0.65 * baseMask) * (0.30 + 0.70 * sunSide);
            color.rgb = mix(color.rgb, TwilightBounceColor, clamp(twilightStrength * bounceMask * 0.42, 0.0, 0.55));

            // Warm sunlit undersides/edges + cool violet-indigo anti-solar tops/sides
            float warmBlend = clamp(twilightStrength * sunSide * (0.32 + 0.46 * baseMask), 0.0, 0.78);
            color.rgb = mix(color.rgb, TwilightWarmColor, warmBlend);

            float coolBlend = clamp(twilightStrength * antiSide * (0.28 + 0.24 * heightT), 0.0, 0.55);
            color.rgb = mix(color.rgb, TwilightCoolColor, coolBlend);

            float posAlign = max(sunAlign, 0.0);
            float a2 = posAlign * posAlign;
            float a4 = a2 * a2;
            float rim = a4 * twilightStrength * (0.16 + 0.18 * (1.0 - aerialBlend));
            color.rgb += TwilightWarmColor * rim;
            totalGlow += twilightStrength;
        }

        float farHighlightAtten = 1.0 - aerialBlend * 0.75;
        if (sunStrength > 0.0001 && sunAlign > 0.0) {
            float m = min(sunAlign, 1.0);
            float m2 = m * m;
            float m4 = m2 * m2;
            float wide = m4 * m;
            float m8 = m4 * m4;
            float core = m8 * m8 * m2;
            float sunGlow = (wide * 0.60 + core * 0.40) * sunStrength * farHighlightAtten;
            color.rgb = mix(color.rgb, SunHighlightColor, sunGlow * 0.60);
            color.rgb += SunHighlightColor * (core * sunStrength * farHighlightAtten * 0.22);
            totalGlow += sunGlow;
        }

        if (moonStrength > 0.0001 && moonAlign > 0.0) {
            float m = min(moonAlign, 1.0);
            float m2 = m * m;
            float m4 = m2 * m2;
            float wide = m4 * m;
            float m8 = m4 * m4;
            float core = m8 * m8 * m2;
            float moonGlow = (wide * 0.60 + core * 0.40) * moonStrength * farHighlightAtten;
            color.rgb = mix(color.rgb, MoonHighlightColor, moonGlow * 0.62);
            color.rgb += MoonHighlightColor * (core * moonStrength * farHighlightAtten * 0.12);
            totalGlow += moonGlow;
        }

        // Directional horizon aerial perspective: distant twilight clouds melt smoothly into the exact sky behind them
        if (aerialBlend > 0.0005) {
            color.rgb = mix(color.rgb, skyBehindCloud, aerialBlend);
            totalGlow += aerialBlend;
        }

        if (totalGlow > 0.0005) {
            float dither = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)))) - 0.5;
            color.rgb += dither / 255.0;
        }
        color.rgb = clamp(color.rgb, 0.0, 1.0);
    }

    // Couple alpha attenuation into aerialBlend (strongest at low grazing angles) so sky-tinted
    // distant clouds dissolve softly instead of punching opaque cutouts out of stars, sun, or moon.
    if (aerialBlend > 0.0005) {
        float aerialAlphaScale = 1.0 - clamp(aerialBlend * (0.55 + 0.45 * grazingBoost), 0.0, 1.0);
        color.a *= aerialAlphaScale;
    }

    // C1-smooth distance alpha fade-out toward the cloud mesh edge (keep in sync with GradientCloudMath.distanceFadeAlpha)
    float fadeRange = max(CloudFadeEnd - CloudFadeStart, 1.0);
    float distFactor = 1.0 - smoothstep(CloudFadeStart, CloudFadeStart + fadeRange, vertexDistance);
    color.a *= distFactor;

    // Camera-relative vertical gradient fade for Fancy volumetric clouds
    // (keep constants 5.0, 10.0, 40.0 in sync with GradientCloudMath.verticalFadeAlpha)
    if (VerticalGradientEnabled > 0.5) {
        float fadeDirection = clamp((worldRelPos.y + 5.0) / 10.0, 0.0, 1.0);
        float fadeIntensity = clamp(abs(worldRelPos.y / 40.0), 0.0, 1.0);

        float topFadeHeight = clamp(cloudLocalY / max(CloudThickness, 0.001), 0.0, 1.0);
        float bottomFadeHeight = 1.0 - topFadeHeight;
        float fadeHeight = mix(topFadeHeight, bottomFadeHeight, fadeDirection);
        float fadeFinal = mix(1.0, fadeHeight, fadeIntensity);

        color.a *= fadeFinal;
    }

    // Dissolve clouds cleanly into underwater, lava, powder snow, Blindness, or Darkness medium fog
    if (MediumFogParams.x > 0.5 && mediumFogFactor > 0.0) {
        color.rgb = mix(color.rgb, baseFogRgb, mediumFogFactor);
        color.a *= (1.0 - mediumFogFactor);
        if (color.a <= 0.001) {
            discard;
        }
    }

    // Rendered back-to-front with depth testing enabled and depth writes disabled so soft gradients blend smoothly
    fragColor = color;
}
