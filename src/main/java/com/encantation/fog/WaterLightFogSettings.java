package com.encantation.fog;

/**
 * Immutable configuration for light-level-based underwater fog desaturation and darkening.
 */
public record WaterLightFogSettings(
        boolean enabled,
        double brightLightLevel,
        double darkLightLevel,
        double maxDesaturation,
        double minBrightness
) {
    public static final WaterLightFogSettings DEFAULT = new WaterLightFogSettings(
            WaterLightFogMath.DEFAULT_ENABLED,
            WaterLightFogMath.DEFAULT_BRIGHT_LIGHT_LEVEL,
            WaterLightFogMath.DEFAULT_DARK_LIGHT_LEVEL,
            WaterLightFogMath.DEFAULT_MAX_DESATURATION,
            WaterLightFogMath.DEFAULT_MIN_BRIGHTNESS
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
    }

    public WaterLightFogSettings withEnabled(boolean value) {
        return new WaterLightFogSettings(value, brightLightLevel, darkLightLevel, maxDesaturation, minBrightness);
    }

    public WaterLightFogSettings withBrightLightLevel(double value) {
        return new WaterLightFogSettings(enabled, value, darkLightLevel, maxDesaturation, minBrightness);
    }

    public WaterLightFogSettings withDarkLightLevel(double value) {
        return new WaterLightFogSettings(enabled, brightLightLevel, value, maxDesaturation, minBrightness);
    }

    public WaterLightFogSettings withMaxDesaturation(double value) {
        return new WaterLightFogSettings(enabled, brightLightLevel, darkLightLevel, value, minBrightness);
    }

    public WaterLightFogSettings withMinBrightness(double value) {
        return new WaterLightFogSettings(enabled, brightLightLevel, darkLightLevel, maxDesaturation, value);
    }

    private static double clamp(double value, double min, double max, double fallback) {
        if (!Double.isFinite(value)) {
            return fallback;
        }
        return Math.max(min, Math.min(max, value));
    }
}
