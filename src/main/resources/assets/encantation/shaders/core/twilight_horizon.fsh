#version 150

uniform vec4 ColorModulator;
uniform vec3 BaseFogColor;
uniform vec3 BaseSkyColor;
uniform float HorizonLift;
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

in vec3 worldDir;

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
// TwilightHorizonMath.evaluateSkyDirectionRgb, horizon_depth_fog.fsh, and gradient_clouds.fsh
void main() {
    vec3 dir = normalize(worldDir);
    float horizLenSq = dot(dir.xz, dir.xz);
    float horizLen = sqrt(horizLenSq);
    // Smooth azimuth damping only within ~4.5 deg of zenith/nadir pole to avoid pole pinwheel artifacts
    float poleAzimuthMask = smoothstep(0.0, 0.08, horizLen);

    float elevPos = max(dir.y, 0.0);
    vec3 baseFog = clamp(BaseFogColor, 0.0, 1.0);
    vec3 baseSky = clamp(BaseSkyColor, 0.0, 1.0);
    float horizonWeight = atmosphereHorizonWeight(elevPos, HorizonLift);
    vec3 baseAtmosphere = mixLinearSrgb(baseSky, baseFog, horizonWeight);

    vec3 outColor = baseAtmosphere;
    float envelope = TwilightWeights.x;
    if (envelope > 0.001) {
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

        // Safe horizontal azimuth alignment with the sun
        float sHorizLenSq = dot(SunDir.xz, SunDir.xz);
        float horizSunDot = 0.0;
        if (horizLenSq > 1e-6 && sHorizLenSq > 1e-6) {
            vec2 vHoriz = dir.xz / horizLen;
            vec2 sHoriz = SunDir.xz * inversesqrt(sHorizLenSq);
            horizSunDot = clamp(dot(vHoriz, sHoriz), -1.0, 1.0) * poleAzimuthMask;
        }

        float solarSide = smoothstep(-0.35, 0.85, horizSunDot);
        float antiSolarSide = smoothstep(0.15, 0.92, -horizSunDot);

        // Multi-stop vertical gradient (horizon -> mid-sky -> zenith) widened toward the solar azimuth
        float midPivot = mix(0.14, 0.28, solarSide);
        float lowT = smoothstep(0.0, midPivot, elevPos);
        float highT = smoothstep(midPivot * 0.65, 0.82, elevPos);

        vec3 grad = mix(HorizonColor, MidSkyColor, lowT);
        grad = mix(grad, ZenithColor, highT);

        // Directional solar horizon glow widening
        float solarBandLift = (1.0 - smoothstep(0.0, 0.34, elevPos)) * solarSide * TwilightWeights.y;
        grad = mix(grad, HorizonColor, solarBandLift * 0.42);

        // Anti-solar Earth's shadow wedge + Belt of Venus rose-violet arch
        float antiSolarStrength = TwilightWeights.w;
        if (antiSolarStrength > 0.001 && antiSolarSide > 0.001) {
            float shadowMask = (1.0 - smoothstep(0.015, 0.12, elevPos)) * antiSolarSide * antiSolarStrength;
            float beltRise = smoothstep(0.035, 0.115, elevPos);
            float beltFall = 1.0 - smoothstep(0.125, 0.26, elevPos);
            float beltMask = beltRise * beltFall * antiSolarSide * antiSolarStrength;

            grad = mix(grad, AntiSolarShadowColor, clamp(shadowMask * 0.78, 0.0, 1.0));
            grad = mix(grad, AntiSolarBeltColor, clamp(beltMask * 0.62, 0.0, 1.0));
        }

        // Forward-scattering Mie halo behind the sun disk: tight solar glare scales by SunVisibility
        // with a 0.15 indirect-scatter floor while the broad twilight lobe stays untouched.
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

        // Blend twilight over the continuous base atmosphere in linear light space
        float horizonCoverage = 1.0 - smoothstep(0.05, 0.72, elevPos);
        float directionalCoverage = mix(0.58, 0.94, horizonCoverage) + solarSide * horizonCoverage * 0.06;
        float alpha = clamp(envelope * directionalCoverage, 0.0, 1.0);
        outColor = mixLinearSrgb(baseAtmosphere, clamp(grad, 0.0, 1.0), alpha);
    }

    // Lightweight screen-space interleaved gradient noise dithering (~1/255) active across all 24 hours
    // (including deep night) to eliminate 8-bit sky banding after sRGB encoding.
    float dither = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)))) - 0.5;
    vec3 outRgb = clamp(outColor + dither / 255.0, 0.0, 1.0);

    fragColor = vec4(outRgb, 1.0) * ColorModulator;
}
