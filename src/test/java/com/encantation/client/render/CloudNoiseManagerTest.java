package com.encantation.client.render;

import com.encantation.weather.WeatherCloudCoverage;
import com.encantation.weather.WeatherType;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CloudNoiseManagerTest {
    private static final double EPS = 1.0E-9D;

    @Test
    void setSyncedWeatherSanitizesNonFiniteCoverageUsingWeatherFallback() {
        boolean prevWeatherEnabled = CloudNoiseManager.isWeatherCoverageEnabled();
        try {
            CloudNoiseManager.setLiveWeatherCoverageEnabled(true);

            CloudNoiseManager.setSyncedWeather(WeatherType.RAIN, Double.NaN);
            assertEquals(
                    WeatherCloudCoverage.coverageFor(WeatherType.RAIN),
                    CloudNoiseManager.getEffectiveCoverage(null),
                    EPS
            );

            long versionAfterRain = CloudNoiseManager.getVersion();
            CloudNoiseManager.setSyncedWeather(WeatherType.RAIN, WeatherCloudCoverage.coverageFor(WeatherType.RAIN));
            assertEquals(versionAfterRain, CloudNoiseManager.getVersion());

            CloudNoiseManager.setSyncedWeather(WeatherType.THUNDER, Double.POSITIVE_INFINITY);
            assertEquals(
                    WeatherCloudCoverage.coverageFor(WeatherType.THUNDER),
                    CloudNoiseManager.getEffectiveCoverage(null),
                    EPS
            );

            CloudNoiseManager.setSyncedWeather(WeatherType.SUNNY, Double.NaN);
            assertEquals(0.0D, CloudNoiseManager.getEffectiveCoverage(null), EPS);

            CloudNoiseManager.setSyncedWeather(WeatherType.CLOUDY, Double.NaN);
            assertEquals(0.5D, CloudNoiseManager.getEffectiveCoverage(null), EPS);

            CloudNoiseManager.setSyncedWeather(WeatherType.CLEAR, 99.0D);
            assertEquals(2.0D, CloudNoiseManager.getEffectiveCoverage(null), EPS);
        } finally {
            CloudNoiseManager.clearSyncedWeather();
            CloudNoiseManager.setLiveWeatherCoverageEnabled(prevWeatherEnabled);
        }
    }

    @Test
    void syncedOverworldWeatherAppliesOnlyToOverworldOrNullLevel() {
        ResourceKey<Level> customDimension = ResourceKey.create(
                Registries.DIMENSION,
                ResourceLocation.fromNamespaceAndPath("testmod", "sky_realm")
        );
        try {
            assertFalse(CloudNoiseManager.shouldUseSyncedOverworldWeather(Level.OVERWORLD));
            CloudNoiseManager.setSyncedWeather(WeatherType.SUNNY, 0.0D);

            assertTrue(CloudNoiseManager.shouldUseSyncedOverworldWeather(null));
            assertTrue(CloudNoiseManager.shouldUseSyncedOverworldWeather(Level.OVERWORLD));
            assertFalse(CloudNoiseManager.shouldUseSyncedOverworldWeather(Level.NETHER));
            assertFalse(CloudNoiseManager.shouldUseSyncedOverworldWeather(Level.END));
            assertFalse(CloudNoiseManager.shouldUseSyncedOverworldWeather(customDimension));
        } finally {
            CloudNoiseManager.clearSyncedWeather();
        }
    }
}
