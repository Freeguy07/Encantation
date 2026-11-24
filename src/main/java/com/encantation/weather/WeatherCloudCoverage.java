package com.encantation.weather;

/**
 * Computes procedural cloud coverage from the current weather type and consecutive-day streak.
 *
 * <ul>
 *     <li>Clear: starts at {@code 0.25}, decreases by {@code 0.1} per consecutive clear day down to {@code 0.1}.</li>
 *     <li>Rain: starts at {@code 0.5}, increases by {@code 0.1} per consecutive rainy day up to {@code 0.9}.</li>
 *     <li>Thunder: starts at {@code 1.0}, increases by {@code 0.5} per consecutive thundery day up to {@code 2.0}.</li>
 * </ul>
 */
public final class WeatherCloudCoverage {
    public static final double CLEAR_BASE_COVERAGE = 0.25D;
    public static final double CLEAR_MIN_COVERAGE = 0.1D;
    public static final double RAIN_BASE_COVERAGE = 0.5D;
    public static final double RAIN_MAX_COVERAGE = 0.9D;
    public static final double THUNDER_BASE_COVERAGE = 1.0D;
    public static final double THUNDER_MAX_COVERAGE = 2.0D;

    private WeatherCloudCoverage() {
    }

    /**
     * Returns exact cloud coverage in {@code [0.1, 2.0]} for the given weather and 1-based consecutive day streak.
     */
    public static double coverageFor(WeatherType weather, int consecutiveDays) {
        int extraDays = consecutiveDays <= 1 ? 0 : Math.min(10, consecutiveDays - 1);
        if (weather == null || weather == WeatherType.CLEAR) {
            int hundredths = Math.max(10, 25 - extraDays * 10);
            return hundredths * 0.01D;
        }
        if (weather == WeatherType.RAIN) {
            int tenths = Math.min(9, 5 + extraDays);
            return tenths * 0.1D;
        }
        int tenths = Math.min(20, 10 + extraDays * 5);
        return tenths * 0.1D;
    }
}
