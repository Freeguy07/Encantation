package com.encantation.fog;

/**
 * Per-frame normalized intensity snapshot ([0.0, 1.0]) for each {@link FogCondition},
 * plus optional Overworld time-of-day in ticks ({@code [0, 24000)}, or negative when unavailable).
 */
public record FogWeatherState(
        double sunny,
        double cloudy,
        double rain,
        double thunder,
        double bloodMoon,
        double timeOfDayTicks
) {
    public static final double NO_TIME_OF_DAY = -1.0D;
    public static final FogWeatherState CLEAR = new FogWeatherState(0.0D, 0.0D, 0.0D, 0.0D, 0.0D, NO_TIME_OF_DAY);

    public FogWeatherState(
            double sunny,
            double cloudy,
            double rain,
            double thunder,
            double bloodMoon
    ) {
        this(sunny, cloudy, rain, thunder, bloodMoon, NO_TIME_OF_DAY);
    }

    public FogWeatherState {
        sunny = clamp01(sunny);
        cloudy = clamp01(cloudy);
        rain = clamp01(rain);
        thunder = clamp01(thunder);
        bloodMoon = clamp01(bloodMoon);
        timeOfDayTicks = (Double.isFinite(timeOfDayTicks) && timeOfDayTicks >= 0.0D)
                ? normalizeTimeOfDay(timeOfDayTicks)
                : NO_TIME_OF_DAY;
    }

    public boolean hasTimeOfDay() {
        return this.timeOfDayTicks >= 0.0D;
    }

    public FogWeatherState withTimeOfDay(double timeOfDayTicks) {
        return new FogWeatherState(
                this.sunny,
                this.cloudy,
                this.rain,
                this.thunder,
                this.bloodMoon,
                timeOfDayTicks
        );
    }

    public double intensity(FogCondition condition) {
        if (condition == null) {
            return 0.0D;
        }
        return switch (condition) {
            case SUNNY -> this.sunny;
            case CLOUDY -> this.cloudy;
            case RAIN -> this.rain;
            case THUNDER -> this.thunder;
            case BLOOD_MOON -> this.bloodMoon;
        };
    }

    private static double normalizeTimeOfDay(double ticks) {
        double mod = ticks % 24000.0D;
        return mod < 0.0D ? mod + 24000.0D : mod;
    }

    private static double clamp01(double value) {
        if (!Double.isFinite(value)) {
            return 0.0D;
        }
        return Math.max(0.0D, Math.min(1.0D, value));
    }
}
