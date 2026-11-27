#version 150

uniform sampler2D DiffuseSampler;
uniform vec2 InvScreenSize;
uniform float BlurRadiusPx;
// (aspect^2, 1 / (aspect^2 + 1), strength, 1 / (1 + strength))
uniform vec4 FisheyeParams;
uniform float GammaExponent;

in vec2 texCoord;

out vec4 fragColor;

vec2 applyFisheye(vec2 uv) {
    float strength = FisheyeParams.z;
    if (strength <= 0.0001) {
        return uv;
    }
    vec2 p = uv * 2.0 - 1.0;
    float r2Norm = (p.x * p.x * FisheyeParams.x + p.y * p.y) * FisheyeParams.y;
    float scale = (1.0 + strength * r2Norm) * FisheyeParams.w;
    return (p * scale) * 0.5 + 0.5;
}

vec3 applyGameplayGamma(vec3 colorRgb) {
    if (abs(GammaExponent - 1.0) <= 0.0001) {
        return colorRgb;
    }
    vec3 rgb = clamp(colorRgb, 0.0, 1.0);
    if (all(lessThanEqual(rgb, vec3(0.0)))) {
        return vec3(0.0);
    }
    vec3 safeRgb = max(rgb, vec3(1e-6));
    return mix(vec3(0.0), pow(safeRgb, vec3(GammaExponent)), greaterThan(rgb, vec3(0.0)));
}

void main() {
    // Scratch color texture is configured with GL_CLAMP_TO_EDGE so the TMU clamps UVs in hardware.
    vec2 uv = applyFisheye(texCoord);
    vec4 center = texture(DiffuseSampler, uv);
    if (BlurRadiusPx <= 0.001) {
        fragColor = vec4(applyGameplayGamma(center.rgb), center.a);
        return;
    }

    vec2 outer = BlurRadiusPx * InvScreenSize;
    // Inner diagonals at ~0.55 * radius (0.55 / sqrt(2) = 0.38890873)
    vec2 innerDiag = outer * 0.38890873;

    // 9-tap radial Gaussian kernel (center 0.24 + 4 inner diagonals 0.44 + 4 outer axials 0.32 = 1.00)
    vec3 accum = center.rgb * 0.24;

    accum += texture(DiffuseSampler, uv + vec2( innerDiag.x,  innerDiag.y)).rgb * 0.11;
    accum += texture(DiffuseSampler, uv + vec2(-innerDiag.x,  innerDiag.y)).rgb * 0.11;
    accum += texture(DiffuseSampler, uv + vec2( innerDiag.x, -innerDiag.y)).rgb * 0.11;
    accum += texture(DiffuseSampler, uv + vec2(-innerDiag.x, -innerDiag.y)).rgb * 0.11;

    accum += texture(DiffuseSampler, uv + vec2( outer.x,  0.0    )).rgb * 0.08;
    accum += texture(DiffuseSampler, uv + vec2(-outer.x,  0.0    )).rgb * 0.08;
    accum += texture(DiffuseSampler, uv + vec2( 0.0,      outer.y)).rgb * 0.08;
    accum += texture(DiffuseSampler, uv + vec2( 0.0,     -outer.y)).rgb * 0.08;

    fragColor = vec4(applyGameplayGamma(accum), center.a);
}
