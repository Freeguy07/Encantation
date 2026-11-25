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
                    WeatherCloudCoverage.coverageFor(WeatherType.RAIN),
                    CloudNoiseManager.getEffectiveCoverage(null),
                    EPS
            );

            long versionAfterRain = CloudNoiseManager.getVersion();
            CloudNoiseManager.setSyncedWeather(WeatherType.RAIN, 4, WeatherCloudCoverage.coverageFor(WeatherType.RAIN));
            assertEquals(versionAfterRain, CloudNoiseManager.getVersion());

            CloudNoiseManager.setSyncedWeather(WeatherType.THUNDER, 2, Double.POSITIVE_INFINITY);
            assertEquals(
                    WeatherCloudCoverage.coverageFor(WeatherType.THUNDER),
                    CloudNoiseManager.getEffectiveCoverage(null),
                    EPS
            );

            CloudNoiseManager.setSyncedWeather(WeatherType.SUNNY, 1, Double.NaN);
            assertEquals(0.0D, CloudNoiseManager.getEffectiveCoverage(null), EPS);

            CloudNoiseManager.setSyncedWeather(WeatherType.CLOUDY, 1, Double.NaN);
            assertEquals(0.5D, CloudNoiseManager.getEffectiveCoverage(null), EPS);

            CloudNoiseManager.setSyncedWeather(WeatherType.CLEAR, 1, 99.0D);
            assertEquals(2.0D, CloudNoiseManager.getEffectiveCoverage(null), EPS);
        } finally {
            CloudNoiseManager.clearSyncedWeather();
            CloudNoiseManager.setLiveWeatherCoverageEnabled(prevWeatherEnabled);
        }
    }
}
