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

in float vertexDistance;
in vec4 vertexColor;
in float cloudLocalY;
in vec3 worldRelPos;

out vec4 fragColor;

void main() {
    vec4 color = vertexColor * ColorModulator;

    // Blend cloud RGB toward sky/fog color while preserving vertex alpha for smooth fade in/out
    color.rgb = mix(color.rgb, FogColor.rgb, clamp(FogBlendAmount, 0.0, 1.0));

    // Backlight clouds when the sun (golden-yellow) or moon (silver-blue) passes behind them.
    // Keep falloff powers (5.0, 18.0) and weights (0.60, 0.40) in sync with GradientCloudMath.celestialBacklightFactor.
    float sunStrength = clamp(SunHighlightStrength, 0.0, 1.0);
    float moonStrength = clamp(MoonHighlightStrength, 0.0, 1.0);
    if (sunStrength > 0.0001 || moonStrength > 0.0001) {
        float relLen = length(worldRelPos);
        if (relLen > 0.0001) {
            vec3 viewDir = worldRelPos / relLen;
            float sunAlign = dot(viewDir, SunDirection);
            float moonAlign = -sunAlign;

            float totalGlow = 0.0;
            if (sunStrength > 0.0001 && sunAlign > 0.0) {
                float m = min(sunAlign, 1.0);
                float m2 = m * m;
                float m4 = m2 * m2;
                float wide = m4 * m;
                float m8 = m4 * m4;
                float core = m8 * m8 * m2;
                float sunGlow = (wide * 0.60 + core * 0.40) * sunStrength;
                color.rgb = mix(color.rgb, SunHighlightColor, sunGlow * 0.60);
                color.rgb += SunHighlightColor * (core * sunStrength * 0.22);
                totalGlow += sunGlow;
            }

            if (moonStrength > 0.0001 && moonAlign > 0.0) {
                float m = min(moonAlign, 1.0);
                float m2 = m * m;
                float m4 = m2 * m2;
                float wide = m4 * m;
                float m8 = m4 * m4;
                float core = m8 * m8 * m2;
                float moonGlow = (wide * 0.60 + core * 0.40) * moonStrength;
                color.rgb = mix(color.rgb, MoonHighlightColor, moonGlow * 0.62);
                color.rgb += MoonHighlightColor * (core * moonStrength * 0.12);
                totalGlow += moonGlow;
            }

            if (totalGlow > 0.0005) {
                float dither = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)))) - 0.5;
                color.rgb += dither / 255.0;
            }
            color.rgb = clamp(color.rgb, 0.0, 1.0);
        }
    }

    // Smooth distance alpha fade-out toward the cloud horizon (keep in sync with GradientCloudMath.distanceFadeAlpha)
    float fadeRange = max(CloudFadeEnd - CloudFadeStart, 1.0);
    float distFactor = 1.0 - clamp((vertexDistance - CloudFadeStart) / fadeRange, 0.0, 1.0);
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

    // Intentionally do not discard so the depth pre-pass occludes background clouds behind the gradient
    fragColor = color;
}
