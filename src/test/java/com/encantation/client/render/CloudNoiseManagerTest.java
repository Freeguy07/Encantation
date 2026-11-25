package com.encantation.client.render;

import com.encantation.weather.WeatherCloudCoverage;
import com.encantation.weather.WeatherType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CloudNoiseManagerTest {
    private static final double EPS = 1.0E-9D;

    @Test
    void setSyncedWeatherSanitizesNonFiniteCoverageUsingWeatherStreakFallback() {
        boolean prevWeatherEnabled = CloudNoiseManager.isWeatherCoverageEnabled();
        try {
            CloudNoiseManager.setLiveWeatherCoverageEnabled(true);

            CloudNoiseManager.setSyncedWeather(WeatherType.RAIN, 3, Double.NaN);
            assertEquals(
                    WeatherCloudCoverage.coverageFor(WeatherType.RAIN, 3),
                    CloudNoiseManager.getEffectiveCoverage(null),
                    EPS
            );

            CloudNoiseManager.setSyncedWeather(WeatherType.THUNDER, 2, Double.POSITIVE_INFINITY);
            assertEquals(
                    WeatherCloudCoverage.coverageFor(WeatherType.THUNDER, 2),
                    CloudNoiseManager.getEffectiveCoverage(null),
                    EPS
            );

            CloudNoiseManager.setSyncedWeather(WeatherType.CLEAR, 1, 99.0D);
            assertEquals(2.0D, CloudNoiseManager.getEffectiveCoverage(null), EPS);
        } finally {
            CloudNoiseManager.clearSyncedWeather();
            CloudNoiseManager.setLiveWeatherCoverageEnabled(prevWeatherEnabled);
        }
    }
}
