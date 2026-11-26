package com.encantation.fog;

/**
 * Immutable configuration for additive time-of-day percentage-point terrain fog shifts.
 */
public record TimeOfDayFogSettings(
        boolean enabled,
        double nightStartOffsetPercent,
        double nightEndOffsetPercent,
        double morningExtraStartOffsetPercent
) {
    public static final TimeOfDayFogSettings DEFAULT = new TimeOfDayFogSettings(
            FogControlSettings.DEFAULT_TIME_OF_DAY_FOG_ENABLED,
            FogControlSettings.DEFAULT_NIGHT_START_OFFSET_PERCENT,
            FogControlSettings.DEFAULT_NIGHT_END_OFFSET_PERCENT,
            FogControlSettings.DEFAULT_MORNING_EXTRA_START_OFFSET_PERCENT
    );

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
        morningExtraStartOffsetPercent = clamp(
                morningExtraStartOffsetPercent,
                FogControlSettings.MIN_TIME_OFFSET_PERCENT,
                FogControlSettings.MAX_TIME_OFFSET_PERCENT,
                FogControlSettings.DEFAULT_MORNING_EXTRA_START_OFFSET_PERCENT
        );
    }

    public TimeOfDayFogSettings withEnabled(boolean value) {
        return new TimeOfDayFogSettings(
                value,
                this.nightStartOffsetPercent,
                this.nightEndOffsetPercent,
                this.morningExtraStartOffsetPercent
        );
    }

    public TimeOfDayFogSettings withNightStartOffsetPercent(double value) {
        return new TimeOfDayFogSettings(
                this.enabled,
                value,
                this.nightEndOffsetPercent,
                this.morningExtraStartOffsetPercent
        );
    }

    public TimeOfDayFogSettings withNightEndOffsetPercent(double value) {
        return new TimeOfDayFogSettings(
                this.enabled,
                this.nightStartOffsetPercent,
                value,
                this.morningExtraStartOffsetPercent
        );
    }

    public TimeOfDayFogSettings withMorningExtraStartOffsetPercent(double value) {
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
