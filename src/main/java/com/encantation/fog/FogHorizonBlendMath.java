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
     * Computes the effective directional twilight horizon fog target from an azimuth-evaluated
     * sky horizon RGB {@code (dirHorizonR, dirHorizonG, dirHorizonB)} by applying the same
     * post-processing stages as vanilla {@code FogRenderer.setupColor}: void darkening,
     * boss darkening, and Night Vision normalization.
     */
    public static void computeDirectionalHorizonTargetInto(
            float dirHorizonR,
            float dirHorizonG,
            float dirHorizonB,
            float voidScale,
            float bossColorModifier,
            float nightVisionScale,
            float[] outRgb
    ) {
        computeHorizonTargetInto(
                dirHorizonR,
                dirHorizonG,
                dirHorizonB,
                0.0F,
                0.0F,
                0.0F,
                0.0F,
                voidScale,
                bossColorModifier,
                nightVisionScale,
                outRgb
        );
    }

    /**
     * Smoothly blends terrain fog RGB toward the azimuth-matched directional twilight horizon target
     * so distant terrain silhouettes dissolve cleanly into the twilight sky dome (warm amber/rose
     * toward the rising/setting sun, cooler twilight blue-violet away from it).
     */
    public static void applyDirectionalTwilightFogInto(
            float fogR,
            float fogG,
            float fogB,
            float dirHorizonTargetR,
            float dirHorizonTargetG,
            float dirHorizonTargetB,
            float twilightEnvelope,
            int renderDistanceChunks,
            float[] outRgb
    ) {
        if (renderDistanceChunks < 4 || !Float.isFinite(twilightEnvelope) || twilightEnvelope <= 0.0F) {
            outRgb[0] = fogR;
            outRgb[1] = fogG;
            outRgb[2] = fogB;
            return;
        }
        float env = Math.min(1.0F, twilightEnvelope);
        float distRamp = Math.max(0.0F, Math.min(1.0F, (renderDistanceChunks - 3.0F) / 5.0F));
        float blend = env * distRamp * 0.78F;
        blendFogIntoHorizon(fogR, fogG, fogB, dirHorizonTargetR, dirHorizonTargetG, dirHorizonTargetB, blend, outRgb);
    }

    /**
     * Computes an effective horizon blend factor in {@code [0, 1]} that gently harmonizes clear-air
     * night and clear-air day horizon base colors closer to the live zenith sky hue while strictly
     * preserving {@code 0.0} (custom modded biome fog untouched) and relaxing back to
     * {@code baseBlendFactor} under overcast clouds, rain, thunder, or morning mist.
     */
    public static float computeClearAirHorizonBlendFactor(
            float baseBlendFactor,
            float sunDirY,
            float overcastDamping,
            float morningMistDiffusion,
            float rainLevel,
            float thunderLevel
    ) {
        float base = clamp01(baseBlendFactor);
        if (base <= 0.0F || base >= 1.0F) {
            return base;
        }
        float weather = Math.max(clamp01(overcastDamping), Math.max(clamp01(rainLevel), clamp01(thunderLevel)));
        float mist = clamp01(morningMistDiffusion);
        float clearAir = (1.0F - weather) * (1.0F - mist);
        if (clearAir <= 1.0E-5F) {
            return base;
        }
        float sy = Float.isFinite(sunDirY) ? Math.max(-1.0F, Math.min(1.0F, sunDirY)) : 0.0F;
        float nightWeight = smoothstep(0.05F, -0.22F, sy);
        float dayWeight = smoothstep(0.08F, 0.40F, sy);
        float cohesionBoost = (nightWeight * 0.26F + dayWeight * 0.16F) * clearAir;
        return clamp01(base + (1.0F - base) * cohesionBoost);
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
        float t = clamp01(blendFactor);
        outRgb[0] = fogR + (horizonR - fogR) * t;
        outRgb[1] = fogG + (horizonG - fogG) * t;
        outRgb[2] = fogB + (horizonB - fogB) * t;
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        float denom = edge1 - edge0;
        if (Math.abs(denom) < 1.0E-6F) {
            return x >= edge1 ? 1.0F : 0.0F;
        }
        float t = clamp01((x - edge0) / denom);
        return t * t * (3.0F - 2.0F * t);
    }

    private static float clamp01(float value) {
        if (!Float.isFinite(value) || value <= 0.0F) {
            return 0.0F;
        }
        return Math.min(1.0F, value);
    }
}
