#version 150

uniform sampler2D DiffuseSampler;
uniform float GammaExponent;

out vec4 fragColor;

void main() {
    vec4 color = texelFetch(DiffuseSampler, ivec2(gl_FragCoord.xy), 0);
    vec3 rgb = clamp(color.rgb, 0.0, 1.0);
    if (all(lessThanEqual(rgb, vec3(0.0)))) {
        fragColor = vec4(0.0, 0.0, 0.0, color.a);
        return;
    }
    vec3 safeRgb = max(rgb, vec3(1e-6));
    vec3 corrected = mix(vec3(0.0), pow(safeRgb, vec3(GammaExponent)), greaterThan(rgb, vec3(0.0)));
    fragColor = vec4(corrected, color.a);
}
