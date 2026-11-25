#version 150

in vec3 Position;
in vec2 UV0;
in vec4 Color;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec3 HorizonUpEq;
uniform float StarTime;
uniform float StarVisibility;

out vec4 vertexColor;

const float INV_TWO_PI = 0.15915494;

// C1-smooth sinusoidal wave in [0, 1] with period 1.0 using zero SFU trig instructions
float smoothWave(float cycles) {
    float t = abs(2.0 * fract(cycles) - 1.0);
    return t * t * (3.0 - 2.0 * t);
}

// Keep shimmer & horizon fade constants synchronized with CelestialSphereMath.starShimmerVisibility(...)
void main() {
    vec4 clipPos = ProjMat * (ModelViewMat * vec4(Position, 1.0));

    // Position sits on the radius-100 star sphere (|Position| in [100.0, 100.0012]),
    // so Position * 0.01 matches normalize(Position) within 1.2e-5 without inversesqrt.
    float altitudeSin = dot(Position * 0.01, HorizonUpEq);
    if (altitudeSin <= -0.02) {
        // Push past the far clip plane while preserving screen (x, y) so hardware trivially
        // rejects below-horizon quads without ever stretching borderline horizon triangles.
        gl_Position = vec4(clipPos.xy, 2.0 * clipPos.w, clipPos.w);
        vertexColor = vec4(0.0);
        return;
    }

    float horizonFade = smoothstep(-0.02, 0.06, altitudeSin);

    float phase = UV0.x;
    float dropout = UV0.y;

    float lowAltBoost = 1.0 - smoothstep(0.0, 0.35, max(altitudeSin, 0.0));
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

    float alpha = Color.a * StarVisibility * horizonFade * presence * shimmer;
    if (alpha <= 0.002) {
        gl_Position = vec4(clipPos.xy, 2.0 * clipPos.w, clipPos.w);
        vertexColor = vec4(0.0);
        return;
    }

    gl_Position = clipPos;
    vertexColor = vec4(Color.rgb, min(alpha, 1.0));
}
