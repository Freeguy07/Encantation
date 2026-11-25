package com.encantation.weather;

/**
 * Computes procedural cloud coverage from the current weather type.
 *
 * <ul>
 *     <li>Sunny: {@code 0.0} (no clouds)</li>
 *     <li>Clear: {@code 0.25}</li>
 *     <li>Cloudy: {@code 0.5} (same cloud amount as rain, without rain)</li>
 *     <li>Rain: {@code 0.5}</li>
 *     <li>Thunder: {@code 1.0}</li>
 * </ul>
 */
public final class WeatherCloudCoverage {
    public static final double SUNNY_BASE_COVERAGE = 0.0D;
    public static final double CLEAR_BASE_COVERAGE = 0.25D;
    public static final double CLOUDY_BASE_COVERAGE = 0.5D;
    public static final double RAIN_BASE_COVERAGE = 0.5D;
    public static final double THUNDER_BASE_COVERAGE = 1.0D;

    private WeatherCloudCoverage() {
    }

    /**
     * Returns exact cloud coverage for the given weather type.
     */
    public static double coverageFor(WeatherType weather) {
        if (weather == null || weather == WeatherType.CLEAR) {
            return CLEAR_BASE_COVERAGE;
        }
        return switch (weather) {
            case SUNNY -> SUNNY_BASE_COVERAGE;
            case CLEAR -> CLEAR_BASE_COVERAGE;
            case CLOUDY -> CLOUDY_BASE_COVERAGE;
            case RAIN -> RAIN_BASE_COVERAGE;
            case THUNDER -> THUNDER_BASE_COVERAGE;
        };
    }

    /**
     * Returns exact cloud coverage for the given weather type (consecutive days do not alter coverage).
     */
    public static double coverageFor(WeatherType weather, int consecutiveDays) {
        return coverageFor(weather);
    }
}
