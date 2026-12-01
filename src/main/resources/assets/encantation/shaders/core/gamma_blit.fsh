#version 150

uniform sampler2D DiffuseSampler;
uniform float GammaExponent;
uniform float DarknessSuppression;
uniform float ShadowHeadroom;

out vec4 fragColor;

vec3 applyEyeAdaptedBrightness(vec3 colorRgb, float suppression, float shadowHeadroom) {
    vec3 rgb = clamp(colorRgb, 0.0, 1.0);
    float s = clamp(suppression, 0.0, 1.0);
    float h = clamp(shadowHeadroom, 0.0, 1.0);

    // Smoothly map precision-preserving Overworld cave headroom (4/255 lightmap) from pitch black
    // when unadapted (s=0) to faint eye-adapted visibility (s=1) in 32-bit float without 8-bit pops.
    if (h > 0.0001) {
        float luma0 = dot(rgb, vec3(0.2126, 0.7152, 0.0722));
        float toe = smoothstep(0.007, 0.024, luma0);
        float unadaptedScale = 0.04 + 0.96 * toe;
        float adaptedScale = 0.65 + 0.35 * toe;
        float headroomScale = mix(1.0, mix(unadaptedScale, adaptedScale, s), h);
        rgb *= headroomScale;
    }

    if (s <= 0.0001) {
        return rgb;
    }
    // Exact vanilla Minecraft notGamma brightness curve (0%..5%), evaluated in 32-bit float
    // per frame in lockstep with eye-adaptation gamma and Purkinje suppression.
    float brightness = 0.05 * s;
    vec3 inv = 1.0 - rgb;
    vec3 inv2 = inv * inv;
    vec3 notGamma = 1.0 - inv2 * inv2;
    return mix(rgb, notGamma, brightness);
}

vec3 applyGameplayGamma(vec3 colorRgb) {
    vec3 rgb = clamp(colorRgb, 0.0, 1.0);
    if (abs(GammaExponent - 1.0) <= 0.0001) {
        return rgb;
    }
    vec3 safeRgb = max(rgb, vec3(1e-6));
    return mix(vec3(0.0), pow(safeRgb, vec3(GammaExponent)), greaterThan(rgb, vec3(0.0)));
}

vec3 applyDarknessVision(vec3 rgb, float suppression) {
    if (suppression <= 0.0001) {
        return rgb;
    }
    vec3 clamped = clamp(rgb, 0.0, 1.0);
    float luma = dot(clamped, vec3(0.2126, 0.7152, 0.0722));
    // Per-pixel mesopic ramp: bright light sources (torches, lava, stars, End flashes) stay vivid.
    float dim = 1.0 - smoothstep(0.02, 0.26, luma);
    float scotopic = dim * suppression;

    // Purkinje shift: rods are insensitive to deep red and peak in blue-green.
    // Luminance-normalized (Rec.709 dot = 1.000) so the cool rod tint never fights brightness lift.
    float rodLuma = dot(clamped, vec3(0.08, 0.62, 0.30));
    float effectiveLuma = mix(luma, rodLuma, 0.55 * scotopic);
    vec3 nightGray = effectiveLuma * vec3(0.903, 1.010, 1.190);

    // Primary saturation suppression in dim areas + gentle mesopic chroma compression in mid-dim transition.
    float midDim = (1.0 - smoothstep(0.08, 0.42, luma)) * suppression;
    vec3 midDesat = mix(clamped, vec3(luma), midDim * 0.28);
    vec3 result = mix(midDesat, nightGray, scotopic * 0.92);

    // Subtle Vlachos (GDC 2015) screen-space dithering on active non-black pixels to keep smooth ramps banding-free.
    float ditherMask = smoothstep(0.0, 0.15, suppression) * smoothstep(0.0005, 0.008, luma);
    if (ditherMask > 0.0) {
        vec3 dither = vec3(dot(vec2(171.0, 231.0), gl_FragCoord.xy));
        dither = fract(dither / vec3(103.0, 71.0, 97.0)) - 0.5;
        result += dither * (0.85 / 255.0) * ditherMask;
    }

    return clamp(result, 0.0, 1.0);
}

void main() {
    vec4 color = texelFetch(DiffuseSampler, ivec2(gl_FragCoord.xy), 0);
    vec3 lifted = applyEyeAdaptedBrightness(color.rgb, DarknessSuppression, ShadowHeadroom);
    vec3 corrected = applyGameplayGamma(lifted);
    vec3 finalRgb = applyDarknessVision(corrected, DarknessSuppression);
    fragColor = vec4(finalRgb, color.a);
}
