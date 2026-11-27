package com.encantation.fog;

/**
 * Immutable configuration for light-level-based underwater fog desaturation, darkening,
 * and distance contraction.
 */
public record WaterLightFogSettings(
        boolean enabled,
        double brightLightLevel,
        double darkLightLevel,
        double maxDesaturation,
        double minBrightness,
        double minDistanceScale
) {
    public static final WaterLightFogSettings DEFAULT = new WaterLightFogSettings(
            WaterLightFogMath.DEFAULT_ENABLED,
            WaterLightFogMath.DEFAULT_BRIGHT_LIGHT_LEVEL,
            WaterLightFogMath.DEFAULT_DARK_LIGHT_LEVEL,
            WaterLightFogMath.DEFAULT_MAX_DESATURATION,
            WaterLightFogMath.DEFAULT_MIN_BRIGHTNESS,
            WaterLightFogMath.DEFAULT_MIN_DISTANCE_SCALE
    );

    public WaterLightFogSettings {
        brightLightLevel = clamp(
                brightLightLevel,
                WaterLightFogMath.MIN_BRIGHT_LIGHT_LEVEL,
                WaterLightFogMath.MAX_BRIGHT_LIGHT_LEVEL,
                WaterLightFogMath.DEFAULT_BRIGHT_LIGHT_LEVEL
        );
        darkLightLevel = clamp(
                darkLightLevel,
                WaterLightFogMath.MIN_DARK_LIGHT_LEVEL,
                WaterLightFogMath.MAX_DARK_LIGHT_LEVEL,
                WaterLightFogMath.DEFAULT_DARK_LIGHT_LEVEL
        );
        if (darkLightLevel > brightLightLevel - WaterLightFogMath.MIN_LIGHT_SPAN) {
            darkLightLevel = Math.max(WaterLightFogMath.MIN_DARK_LIGHT_LEVEL, brightLightLevel - WaterLightFogMath.MIN_LIGHT_SPAN);
        }
        maxDesaturation = clamp(maxDesaturation, 0.0D, 1.0D, WaterLightFogMath.DEFAULT_MAX_DESATURATION);
        minBrightness = clamp(minBrightness, 0.0D, 1.0D, WaterLightFogMath.DEFAULT_MIN_BRIGHTNESS);
        minDistanceScale = clamp(
                minDistanceScale,
                WaterLightFogMath.MIN_DISTANCE_SCALE,
                WaterLightFogMath.MAX_DISTANCE_SCALE,
                WaterLightFogMath.DEFAULT_MIN_DISTANCE_SCALE
        );
    }

    public WaterLightFogSettings withEnabled(boolean value) {
        return new WaterLightFogSettings(value, brightLightLevel, darkLightLevel, maxDesaturation, minBrightness, minDistanceScale);
    }

    public WaterLightFogSettings withBrightLightLevel(double value) {
        return new WaterLightFogSettings(enabled, value, darkLightLevel, maxDesaturation, minBrightness, minDistanceScale);
    }

    public WaterLightFogSettings withDarkLightLevel(double value) {
        return new WaterLightFogSettings(enabled, brightLightLevel, value, maxDesaturation, minBrightness, minDistanceScale);
    }

    public WaterLightFogSettings withMaxDesaturation(double value) {
        return new WaterLightFogSettings(enabled, brightLightLevel, darkLightLevel, value, minBrightness, minDistanceScale);
    }

    public WaterLightFogSettings withMinBrightness(double value) {
        return new WaterLightFogSettings(enabled, brightLightLevel, darkLightLevel, maxDesaturation, value, minDistanceScale);
    }

    public WaterLightFogSettings withMinDistanceScale(double value) {
        return new WaterLightFogSettings(enabled, brightLightLevel, darkLightLevel, maxDesaturation, minBrightness, value);
    }

    private static double clamp(double value, double min, double max, double fallback) {
        if (!Double.isFinite(value)) {
            return fallback;
        }
        return Math.max(min, Math.min(max, value));
    }
}
