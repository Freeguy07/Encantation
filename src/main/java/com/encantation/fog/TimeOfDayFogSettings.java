package com.encantation.fog;

/**
 * Immutable configuration for additive time-of-day percentage-point terrain fog shifts
 * and early-morning mist color diffusion.
 */
public record TimeOfDayFogSettings(
        boolean enabled,
        double nightStartOffsetPercent,
        double nightEndOffsetPercent,
        double morningMistSoftness
) {
    public static final double MIN_MORNING_MIST_SOFTNESS = 0.0D;
    public static final double MAX_MORNING_MIST_SOFTNESS = 1.0D;
    public static final double DEFAULT_MORNING_MIST_SOFTNESS = 0.65D;

    public static final TimeOfDayFogSettings DEFAULT = new TimeOfDayFogSettings(
            FogControlSettings.DEFAULT_TIME_OF_DAY_FOG_ENABLED,
            FogControlSettings.DEFAULT_NIGHT_START_OFFSET_PERCENT,
            FogControlSettings.DEFAULT_NIGHT_END_OFFSET_PERCENT,
            DEFAULT_MORNING_MIST_SOFTNESS
    );

    public TimeOfDayFogSettings(
            boolean enabled,
            double nightStartOffsetPercent,
            double nightEndOffsetPercent
    ) {
        this(enabled, nightStartOffsetPercent, nightEndOffsetPercent, DEFAULT_MORNING_MIST_SOFTNESS);
    }

    public TimeOfDayFogSettings {
        nightStartOffsetPercent = clamp(
                nightStartOffsetPercent,
                FogControlSettings.MIN_TIME_OFFSET_PERCENT,
                FogControlSettings.MAX_TIME_OFFSET_PERCENT,
                FogControlSettings.DEFAULT_NIGHT_START_OFFSET_PERCENT
        );
        nightEndOffsetPercent = clamp(
                nightEndOffsetPercent,
                FogControlSettings.MIN_TIME_OFFSET_PERCENT,
                FogControlSettings.MAX_TIME_OFFSET_PERCENT,
                FogControlSettings.DEFAULT_NIGHT_END_OFFSET_PERCENT
        );
        morningMistSoftness = clamp(
                morningMistSoftness,
                MIN_MORNING_MIST_SOFTNESS,
                MAX_MORNING_MIST_SOFTNESS,
                DEFAULT_MORNING_MIST_SOFTNESS
        );
    }

    public TimeOfDayFogSettings withEnabled(boolean value) {
        return new TimeOfDayFogSettings(
                value,
                this.nightStartOffsetPercent,
                this.nightEndOffsetPercent,
                this.morningMistSoftness
        );
    }

    public TimeOfDayFogSettings withNightStartOffsetPercent(double value) {
        return new TimeOfDayFogSettings(
                this.enabled,
                value,
                this.nightEndOffsetPercent,
                this.morningMistSoftness
        );
    }

    public TimeOfDayFogSettings withNightEndOffsetPercent(double value) {
        return new TimeOfDayFogSettings(
                this.enabled,
                this.nightStartOffsetPercent,
                value,
                this.morningMistSoftness
        );
    }

    public TimeOfDayFogSettings withMorningMistSoftness(double value) {
        return new TimeOfDayFogSettings(
                this.enabled,
                this.nightStartOffsetPercent,
                this.nightEndOffsetPercent,
                value
        );
    }

    private static double clamp(double value, double min, double max, double fallback) {
        if (!Double.isFinite(value)) {
            return fallback;
        }
        return Math.max(min, Math.min(max, value));
    }
}
