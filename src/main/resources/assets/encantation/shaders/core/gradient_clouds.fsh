#version 150

uniform vec4 ColorModulator;
uniform vec4 FogColor;
uniform float CloudThickness;
uniform float CloudFadeStart;
uniform float CloudFadeEnd;
uniform float VerticalGradientEnabled;
uniform float FogBlendAmount;

in float vertexDistance;
in vec4 vertexColor;
in float cloudLocalY;
in float playerRelY;

out vec4 fragColor;

void main() {
    vec4 color = vertexColor * ColorModulator;

    // Blend cloud RGB toward sky/fog color while preserving vertex alpha for smooth fade in/out
    color.rgb = mix(color.rgb, FogColor.rgb, clamp(FogBlendAmount, 0.0, 1.0));

    // Smooth distance alpha fade-out toward the cloud horizon while keeping nearby clouds crisp
    float fadeRange = max(CloudFadeEnd - CloudFadeStart, 1.0);
    float distFactor = 1.0 - clamp((vertexDistance - CloudFadeStart) / fadeRange, 0.0, 1.0);
    color.a *= distFactor;

    // Camera-relative vertical gradient fade for Fancy volumetric clouds
    if (VerticalGradientEnabled > 0.5) {
        float fadeDirection = clamp((playerRelY + 5.0) / 10.0, 0.0, 1.0);
        float fadeIntensity = clamp(abs(playerRelY / 40.0), 0.0, 1.0);

        float topFadeHeight = clamp(cloudLocalY / max(CloudThickness, 0.001), 0.0, 1.0);
        float bottomFadeHeight = 1.0 - topFadeHeight;
        float fadeHeight = mix(topFadeHeight, bottomFadeHeight, fadeDirection);
        float fadeFinal = mix(1.0, fadeHeight, fadeIntensity);

        color.a *= fadeFinal;
    }

    // Intentionally do not discard so the depth pre-pass occludes background clouds behind the gradient
    fragColor = color;
}
