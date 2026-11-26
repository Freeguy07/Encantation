package com.encantation.weather;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WeatherCloudCoverageTest {
    private static final double EPS = 1.0E-9D;

    @Test
    void eachWeatherTypeMapsToExpectedCloudCoverage() {
        assertEquals(0.0D, WeatherCloudCoverage.coverageFor(WeatherType.SUNNY), EPS);
        assertEquals(0.25D, WeatherCloudCoverage.coverageFor(WeatherType.CLEAR), EPS);
        assertEquals(0.5D, WeatherCloudCoverage.coverageFor(WeatherType.CLOUDY), EPS);
        assertEquals(0.5D, WeatherCloudCoverage.coverageFor(WeatherType.RAIN), EPS);
        assertEquals(1.0D, WeatherCloudCoverage.coverageFor(WeatherType.THUNDER), EPS);
        assertEquals(0.25D, WeatherCloudCoverage.coverageFor(null), EPS);

        assertEquals(WeatherCloudCoverage.coverageFor(WeatherType.RAIN), WeatherCloudCoverage.coverageFor(WeatherType.CLOUDY), EPS);
        assertFalse(WeatherType.CLOUDY.isRaining());
        assertFalse(WeatherType.CLOUDY.isThundering());
        assertFalse(WeatherType.SUNNY.isRaining());
        assertFalse(WeatherType.SUNNY.isThundering());
    }

    @Test
    void cloudBroadcastTriggersOnlyWhenWeatherChanges() {
        DailyWeatherSavedData data = new DailyWeatherSavedData();
        assertTrue(data.needsCloudBroadcast(WeatherType.RAIN));
        data.markCloudBroadcast(WeatherType.RAIN);

        assertFalse(data.needsCloudBroadcast(WeatherType.RAIN));
        assertTrue(data.needsCloudBroadcast(WeatherType.CLEAR));
        assertTrue(data.needsCloudBroadcast(WeatherType.SUNNY));
        assertTrue(data.needsCloudBroadcast(WeatherType.CLOUDY));
    }

    @Test
    void savedDataPersistsActiveWeatherAndMigratesLegacyStreakWeatherTag() {
        DailyWeatherSavedData original = new DailyWeatherSavedData();
        original.putScheduledWeather(5L, WeatherType.THUNDER);
        original.setLastProcessedDay(5L);
        original.setActiveWeather(WeatherType.THUNDER);

        CompoundTag saved = original.save(new CompoundTag(), null);
        DailyWeatherSavedData loaded = DailyWeatherSavedData.load(saved, null);
        assertEquals(WeatherType.THUNDER, loaded.getActiveWeather());

        // Legacy NBT worlds saved with StreakWeather migrate seamlessly
        CompoundTag legacyTag = new CompoundTag();
        legacyTag.putInt("StreakWeather", WeatherType.CLOUDY.id());
        legacyTag.putInt("StreakDays", 4);
        legacyTag.putLong("LastStreakDay", 12L);
        DailyWeatherSavedData migrated = DailyWeatherSavedData.load(legacyTag, null);
        assertEquals(WeatherType.CLOUDY, migrated.getActiveWeather());
    }
}
