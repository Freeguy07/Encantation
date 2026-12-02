package com.encantation.fog;

/**
 * Pure, allocation-free math for blending final terrain fog colors (including modded biome
 * fog colors from biome JSONs or {@code ViewportEvent.ComputeFogColor}) into the horizon sky
 * color. Free of Minecraft static initialization for direct JUnit 5 testing.
 */
public final class FogHorizonBlendMath {
    public static final double MIN_HORIZON_BLEND_PERCENT = 0.0D;
    public static final double MAX_HORIZON_BLEND_PERCENT = 100.0D;
    public static final double DEFAULT_HORIZON_BLEND_PERCENT = 50.0D;

    private FogHorizonBlendMath() {
    }

    /**
     * Sanitizes a horizon blend percentage into {@code [0.0, 100.0]}, falling back to
     * {@link #DEFAULT_HORIZON_BLEND_PERCENT} for non-finite inputs.
     */
    public static double sanitizeBlendPercent(double percent) {
        if (!Double.isFinite(percent)) {
            return DEFAULT_HORIZON_BLEND_PERCENT;
        }
        return Math.max(MIN_HORIZON_BLEND_PERCENT, Math.min(MAX_HORIZON_BLEND_PERCENT, percent));
    }

    /**
     * Converts a horizon blend percentage {@code [0, 100]} into a unit blend factor {@code [0, 1]}.
     */
    public static float blendFactorFromPercent(double percent) {
        return (float) (sanitizeBlendPercent(percent) / 100.0D);
    }

    /**
     * Computes the effective horizon sky color target from {@code ClientLevel#getSkyColor}
     * (which already includes biome {@code sky_color}, time-of-day brightness, rain/thunder
     * sky desaturation, lightning flash, Blood Moon tint, and modded sky overrides), then
     * applies the exact same post-processing stages as vanilla {@code FogRenderer.setupColor}:
     * <ol>
     *     <li>Directional sunrise/sunset horizon glow ({@code sunriseWeight = max(0, lookDot) * sunriseAlpha})</li>
     *     <li>Void darkness squaring ({@code voidScale < 1 -> max(0, voidScale)^2})</li>
     *     <li>Boss sky darkening ({@code bossColorModifier}: 0.7 / 0.6 / 0.6)</li>
     *     <li>Night Vision channel normalization ({@code min(1/r, 1/g, 1/b)})</li>
     * </ol>
     */
    public static void computeHorizonTargetInto(
            float skyR,
            float skyG,
            float skyB,
            float sunriseR,
            float sunriseG,
            float sunriseB,
            float sunriseWeight,
            float voidScale,
            float bossColorModifier,
            float nightVisionScale,
            float[] outRgb
    ) {
        float r = skyR;
        float g = skyG;
        float b = skyB;

        if (sunriseWeight > 0.0F) {
            float w = Math.min(1.0F, sunriseWeight);
            float inv = 1.0F - w;
            r = r * inv + sunriseR * w;
            g = g * inv + sunriseG * w;
            b = b * inv + sunriseB * w;
        }

        if (voidScale < 1.0F) {
            float clampedVoid = Math.max(0.0F, voidScale);
            float voidFactor = clampedVoid * clampedVoid;
            r *= voidFactor;
            g *= voidFactor;
            b *= voidFactor;
        }

        if (bossColorModifier > 0.0F) {
            float boss = Math.min(1.0F, bossColorModifier);
            float inv = 1.0F - boss;
            r = r * inv + r * 0.7F * boss;
            g = g * inv + g * 0.6F * boss;
            b = b * inv + b * 0.6F * boss;
        }

        if (nightVisionScale > 0.0F) {
            float maxChannel = Math.max(r, Math.max(g, b));
            if (maxChannel > 1.0E-6F) {
                float nv = Math.min(1.0F, nightVisionScale);
                float norm = 1.0F / maxChannel;
                float inv = 1.0F - nv;
                r = r * inv + r * norm * nv;
                g = g * inv + g * norm * nv;
                b = b * inv + b * norm * nv;
            }
        }

        outRgb[0] = Math.max(0.0F, Math.min(1.0F, r));
        outRgb[1] = Math.max(0.0F, Math.min(1.0F, g));
        outRgb[2] = Math.max(0.0F, Math.min(1.0F, b));
    }

    /**
     * Linearly blends a final fog color {@code (fogR, fogG, fogB)} toward a horizon sky target
     * {@code (horizonR, horizonG, horizonB)} by {@code blendFactor} clamped to {@code [0, 1]}.
     */
    public static void blendFogIntoHorizon(
            float fogR,
            float fogG,
            float fogB,
            float horizonR,
            float horizonG,
            float horizonB,
            float blendFactor,
            float[] outRgb
    ) {
        float t = Float.isFinite(blendFactor) ? Math.max(0.0F, Math.min(1.0F, blendFactor)) : 0.0F;
        outRgb[0] = fogR + (horizonR - fogR) * t;
        outRgb[1] = fogG + (horizonG - fogG) * t;
        outRgb[2] = fogB + (horizonB - fogB) * t;
    }
}
