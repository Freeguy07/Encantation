#version 150

in vec3 Position;
in vec2 UV0;
in vec4 Color;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec3 HorizonUpEq;
uniform float StarTime;
uniform float StarVisibility;
uniform float HorizonFadeEnabled;
uniform float BloodMoonIntensity;
uniform vec3 SunDirEq;
uniform float TwilightGlowSuppression;
uniform float DeadStarCount;
uniform mat4 DeadStars0;
uniform mat4 DeadStars1;
uniform mat4 DeadStars2;
uniform mat4 DeadStars3;

out vec4 vertexColor;

const float INV_TWO_PI = 0.15915494;
// Squared chord radius on the unit sphere (0.0055 rad ~ 0.315 deg, safely larger than Sirius corner 0.00481)
const float DEAD_STAR_DIST_SQ = 0.00003025;

// C1-smooth sinusoidal wave in [0, 1] with period 1.0 using zero SFU trig instructions
float smoothWave(float cycles) {
    float t = abs(2.0 * fract(cycles) - 1.0);
    return t * t * (3.0 - 2.0 * t);
}

float applyDeadStarBlock(vec3 dir, mat4 block, int remaining, float alpha) {
    if (remaining > 0) {
        vec3 d0 = dir - block[0].xyz;
        if (dot(d0, d0) < DEAD_STAR_DIST_SQ) {
            alpha *= block[0].w;
        }
    }
    if (remaining > 1) {
        vec3 d1 = dir - block[1].xyz;
        if (dot(d1, d1) < DEAD_STAR_DIST_SQ) {
            alpha *= block[1].w;
        }
    }
    if (remaining > 2) {
        vec3 d2 = dir - block[2].xyz;
        if (dot(d2, d2) < DEAD_STAR_DIST_SQ) {
            alpha *= block[2].w;
        }
    }
    if (remaining > 3) {
        vec3 d3 = dir - block[3].xyz;
        if (dot(d3, d3) < DEAD_STAR_DIST_SQ) {
            alpha *= block[3].w;
        }
    }
    return alpha;
}

// Keep shimmer & horizon fade constants synchronized with CelestialSphereMath.starShimmerVisibility(...)
// Keep Blood Moon dimming & red tint constants synchronized with BloodMoonHelper.starVisibilityScale / applyStarColorTint
void main() {
    vec4 clipPos = ProjMat * (ModelViewMat * vec4(Position, 1.0));

    // Position sits on the radius-100 star sphere (|Position| in [100.0, 100.0012]),
    // so Position * 0.01 matches normalize(Position) within 1.2e-5 without inversesqrt.
    vec3 unitDir = Position * 0.01;
    float horizonFade = 1.0;
    float lowAltBoost = 0.0;
    float twilightWashout = 1.0;
    if (HorizonFadeEnabled > 0.5) {
        float altitudeSin = dot(unitDir, HorizonUpEq);
        if (altitudeSin <= -0.02) {
            // Push past the far clip plane while preserving screen (x, y) so hardware trivially
            // rejects below-horizon quads without ever stretching borderline horizon triangles.
            gl_Position = vec4(clipPos.xy, 2.0 * clipPos.w, clipPos.w);
            vertexColor = vec4(0.0);
            return;
        }
        horizonFade = smoothstep(-0.02, 0.06, altitudeSin);
        lowAltBoost = 1.0 - smoothstep(0.0, 0.35, max(altitudeSin, 0.0));
        if (TwilightGlowSuppression > 0.001) {
            float sunAlign = max(dot(unitDir, SunDirEq), 0.0);
            float solarBand = 1.0 - smoothstep(0.02, 0.56, max(altitudeSin, 0.0));
            float wash = TwilightGlowSuppression * solarBand * (0.28 + 0.72 * sunAlign * sunAlign);
            twilightWashout = 1.0 - clamp(wash, 0.0, 0.90);
        }
    }

    float phase = UV0.x;
    float dropout = UV0.y;

    float freqFast = (0.85 + fract(phase * 13.37) * 1.45) * INV_TWO_PI;
    float freqSlow = (0.08 + fract(phase * 29.71) * 0.16) * INV_TWO_PI;
    float freqDrift = (0.05 + fract(phase * 7.19) * 0.11) * INV_TWO_PI;

    float fastWave = smoothWave(StarTime * freqFast + phase);
    float fastWave2 = smoothWave(StarTime * (freqFast * 1.618) + phase * 3.0892);
    float twinkle = 0.65 * fastWave + 0.35 * fastWave2;

    float waveA = smoothWave(StarTime * freqSlow + phase * 1.8669 + 0.1432);
    float waveB = smoothWave(StarTime * freqDrift + phase * 0.8451 + 0.25);
    float dipFactor = (1.0 - waveA) * (1.0 - waveB);

    float twinkleDepth = clamp((0.16 + 0.26 * dropout) * (1.0 + 0.45 * lowAltBoost), 0.10, 0.62);
    float shimmer = mix(1.0 - twinkleDepth, 1.0 + 0.14 * twinkleDepth, twinkle);

    float fadeStrength = clamp((dropout - 0.45) / 0.55 + lowAltBoost * 0.15 * dropout, 0.0, 1.0);
    float dipStart = mix(0.74, 0.44, fadeStrength);
    float dipEnd = mix(0.95, 0.74, fadeStrength);
    float presence = fadeStrength <= 0.0001
            ? 1.0
            : 1.0 - smoothstep(dipStart, dipEnd, dipFactor);

    float alpha = Color.a * StarVisibility * horizonFade * twilightWashout * presence * shimmer;
    vec3 starRgb = Color.rgb;

    if (BloodMoonIntensity > 0.001) {
        float blood = clamp(BloodMoonIntensity, 0.0, 1.0);
        // Heavily dim faint/medium stars while leaving the brightest landmark stars gleaming crimson
        float keep = smoothstep(0.20, 0.42, Color.a);
        float bloodDim = mix(0.04, 0.88, keep);
        alpha *= mix(1.0, bloodDim, blood);

        vec3 bloodStarColor = vec3(
                min(1.0, starRgb.r * 0.45 + 0.55),
                starRgb.g * 0.22,
                starRgb.b * 0.16
        );
        starRgb = mix(starRgb, bloodStarColor, blood);
    }

    if (DeadStarCount > 0.5) {
        int remaining = int(DeadStarCount + 0.5);
        alpha = applyDeadStarBlock(unitDir, DeadStars0, remaining, alpha);
        if (remaining > 4) {
            alpha = applyDeadStarBlock(unitDir, DeadStars1, remaining - 4, alpha);
        }
        if (remaining > 8) {
            alpha = applyDeadStarBlock(unitDir, DeadStars2, remaining - 8, alpha);
        }
        if (remaining > 12) {
            alpha = applyDeadStarBlock(unitDir, DeadStars3, remaining - 12, alpha);
        }
    }

    if (alpha <= 0.002) {
        gl_Position = vec4(clipPos.xy, 2.0 * clipPos.w, clipPos.w);
        vertexColor = vec4(0.0);
        return;
    }

    gl_Position = clipPos;
    vertexColor = vec4(starRgb, min(alpha, 1.0));
}
