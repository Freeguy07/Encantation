package com.encantation.fog;

/**
 * Pure, stateless math for gradually desaturating and darkening underwater fog
 * based on the effective light level at the camera position.
 */
public final class WaterLightFogMath {
    public static final double MIN_LIGHT_LEVEL = 0.0D;
    public static final double MAX_LIGHT_LEVEL = 15.0D;

    public static final double MIN_BRIGHT_LIGHT_LEVEL = 1.0D;
    public static final double MAX_BRIGHT_LIGHT_LEVEL = MAX_LIGHT_LEVEL;
    public static final double MIN_DARK_LIGHT_LEVEL = MIN_LIGHT_LEVEL;
    public static final double MAX_DARK_LIGHT_LEVEL = 14.0D;
    public static final double MIN_LIGHT_SPAN = 0.5D;

    public static final boolean DEFAULT_ENABLED = true;
    /**
     * In Minecraft, water attenuates sky light by 1 per block, so the sunlit surface water block
     * has sky light 14 (dropping to 0 at 14 blocks deep). Defaulting bright threshold to 14 keeps
     * sunlit surface water fully vibrant while diving, caves, storms, and night smoothly darken it.
     */
    public static final double DEFAULT_BRIGHT_LIGHT_LEVEL = 14.0D;
    public static final double DEFAULT_DARK_LIGHT_LEVEL = 0.0D;
    public static final double DEFAULT_MAX_DESATURATION = 0.80D;
    public static final double DEFAULT_MIN_BRIGHTNESS = 0.12D;
    public static final double MIN_DISTANCE_SCALE = 0.10D;
    public static final double MAX_DISTANCE_SCALE = 1.0D;
    public static final double DEFAULT_MIN_DISTANCE_SCALE = 0.40D;

    private WaterLightFogMath() {
    }

    public record Rgb(float r, float g, float b) {
    }

    /**
     * Combines raw sky light ({@code 0..15}), continuous sky brightness multiplier ({@code 0..1},
     * factoring in time of day, weather, and moon phase), block light ({@code 0..15}), and optional
     * Night Vision scale ({@code 0..1}) into a single effective light level in {@code [0.0, 15.0]}.
     */
    public static double combineLightLevel(
            double rawSkyLight,
            double skyBrightness,
            double rawBlockLight,
            double nightVisionScale
    ) {
        double safeSky = clampLight(rawSkyLight);
        double safeSkyBright = clamp01(skyBrightness);
        double safeBlock = clampLight(rawBlockLight);
        double effective = Math.max(safeSky * safeSkyBright, safeBlock);
        double nv = clamp01(nightVisionScale);
        if (nv > 0.0D) {
            effective = lerp(nv, effective, MAX_LIGHT_LEVEL);
        }
        return clampLight(effective);
    }

    /**
     * Computes a smooth normalized darkness progression in {@code [0.0, 1.0]} as {@code lightLevel}
     * falls from {@code brightLightLevel} (0.0 = unchanged vibrant color) down to {@code darkLightLevel}
     * (1.0 = maximum desaturation, minimum brightness, and closest fog distance).
     */
    public static double darknessFactor(double lightLevel, double brightLightLevel, double darkLightLevel) {
        if (!Double.isFinite(lightLevel) || lightLevel >= brightLightLevel) {
            return 0.0D;
        }
        double span = Math.max(0.001D, brightLightLevel - darkLightLevel);
        double linear = clamp01((brightLightLevel - lightLevel) / span);
        double smooth = linear * linear * (3.0D - 2.0D * linear);
        return clamp01(0.5D * linear + 0.5D * smooth);
    }

    /**
     * Computes the underwater fog distance scale in {@code [minDistanceScale, 1.0]} as light drops
     * from {@code brightLightLevel} ({@code 1.0}) down to {@code darkLightLevel} ({@code minDistanceScale}).
     */
    public static double distanceScale(
            double lightLevel,
            double brightLightLevel,
            double darkLightLevel,
            double minDistanceScale
    ) {
        double t = darknessFactor(lightLevel, brightLightLevel, darkLightLevel);
        if (t <= 0.0D) {
            return 1.0D;
        }
        double safeMin = Double.isFinite(minDistanceScale)
                ? Math.max(MIN_DISTANCE_SCALE, Math.min(MAX_DISTANCE_SCALE, minDistanceScale))
                : DEFAULT_MIN_DISTANCE_SCALE;
        return lerp(t, 1.0D, safeMin);
    }

    public static double distanceScale(double lightLevel, WaterLightFogSettings settings) {
        if (settings == null || !settings.enabled()) {
            return 1.0D;
        }
        return distanceScale(
                lightLevel,
                settings.brightLightLevel(),
                settings.darkLightLevel(),
                settings.minDistanceScale()
        );
    }

    /**
     * Applies light-level-based desaturation (toward Rec. 601 luminance) and darkening to an RGB fog color.
     */
    public static Rgb applyLightTint(
            float r,
            float g,
            float b,
            double lightLevel,
            double brightLightLevel,
            double darkLightLevel,
            double maxDesaturation,
            double minBrightness
    ) {
        double t = darknessFactor(lightLevel, brightLightLevel, darkLightLevel);
        if (t <= 0.0D) {
            return new Rgb(clamp01f(r), clamp01f(g), clamp01f(b));
        }

        double desat = clamp01(t * clamp01(maxDesaturation));
        double brightness = lerp(t, 1.0D, clamp01(minBrightness));

        double cr = clamp01(r);
        double cg = clamp01(g);
        double cb = clamp01(b);
        double luma = 0.299D * cr + 0.587D * cg + 0.114D * cb;

        double outR = lerp(desat, cr, luma) * brightness;
        double outG = lerp(desat, cg, luma) * brightness;
        double outB = lerp(desat, cb, luma) * brightness;
        return new Rgb(clamp01f(outR), clamp01f(outG), clamp01f(outB));
    }

    public static Rgb applyLightTint(float r, float g, float b, double lightLevel, WaterLightFogSettings settings) {
        if (settings == null || !settings.enabled()) {
            return new Rgb(clamp01f(r), clamp01f(g), clamp01f(b));
        }
        return applyLightTint(
                r, g, b,
                lightLevel,
                settings.brightLightLevel(),
                settings.darkLightLevel(),
                settings.maxDesaturation(),
                settings.minBrightness()
        );
    }

    /**
     * Zero-allocation variant of {@link #applyLightTint} for hot render-frame hooks.
     * Writes the resulting RGB channels into {@code outRgb[0..2]}.
     */
    public static void applyLightTintInto(
            float r,
            float g,
            float b,
            double lightLevel,
            WaterLightFogSettings settings,
            float[] outRgb
    ) {
        if (settings == null || !settings.enabled()) {
            outRgb[0] = clamp01f(r);
            outRgb[1] = clamp01f(g);
            outRgb[2] = clamp01f(b);
            return;
        }
        double t = darknessFactor(lightLevel, settings.brightLightLevel(), settings.darkLightLevel());
        if (t <= 0.0D) {
            outRgb[0] = clamp01f(r);
            outRgb[1] = clamp01f(g);
            outRgb[2] = clamp01f(b);
            return;
        }
        double desat = clamp01(t * clamp01(settings.maxDesaturation()));
        double brightness = lerp(t, 1.0D, clamp01(settings.minBrightness()));

        double cr = clamp01(r);
        double cg = clamp01(g);
        double cb = clamp01(b);
        double luma = 0.299D * cr + 0.587D * cg + 0.114D * cb;

        outRgb[0] = clamp01f(lerp(desat, cr, luma) * brightness);
        outRgb[1] = clamp01f(lerp(desat, cg, luma) * brightness);
        outRgb[2] = clamp01f(lerp(desat, cb, luma) * brightness);
    }

    private static double lerp(double delta, double a, double b) {
        return a + delta * (b - a);
    }

    private static double clampLight(double value) {
        if (!Double.isFinite(value)) {
            return 0.0D;
        }
        return Math.max(MIN_LIGHT_LEVEL, Math.min(MAX_LIGHT_LEVEL, value));
    }

    private static double clamp01(double value) {
        if (!Double.isFinite(value)) {
            return 0.0D;
        }
        return Math.max(0.0D, Math.min(1.0D, value));
    }

    private static float clamp01f(double value) {
        return (float) clamp01(value);
    }
}
