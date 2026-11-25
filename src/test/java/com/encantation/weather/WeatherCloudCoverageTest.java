package com.encantation.weather;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.NavigableMap;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WeatherCloudCoverageTest {
    private static final double EPS = 1.0E-9D;

    @Test
    void sunnyDaysHaveZeroCloudCoverageAcrossConsecutiveDays() {
        assertEquals(0.0D, WeatherCloudCoverage.coverageFor(WeatherType.SUNNY), EPS);
        assertEquals(0.0D, WeatherCloudCoverage.coverageFor(WeatherType.SUNNY, 1), EPS);
        assertEquals(0.0D, WeatherCloudCoverage.coverageFor(WeatherType.SUNNY, 5), EPS);
        assertEquals(0.0D, WeatherCloudCoverage.coverageFor(WeatherType.SUNNY, 100), EPS);
    }

    @Test
    void clearDaysKeepConstantBaseCoverageAcrossConsecutiveDays() {
        assertEquals(0.25D, WeatherCloudCoverage.coverageFor(WeatherType.CLEAR), EPS);
        assertEquals(0.25D, WeatherCloudCoverage.coverageFor(WeatherType.CLEAR, 1), EPS);
        assertEquals(0.25D, WeatherCloudCoverage.coverageFor(WeatherType.CLEAR, 2), EPS);
        assertEquals(0.25D, WeatherCloudCoverage.coverageFor(WeatherType.CLEAR, 3), EPS);
        assertEquals(0.25D, WeatherCloudCoverage.coverageFor(WeatherType.CLEAR, 5), EPS);
        assertEquals(0.25D, WeatherCloudCoverage.coverageFor(WeatherType.CLEAR, 100), EPS);
    }

    @Test
    void cloudyDaysMatchRainCloudCoverageWithoutRain() {
        assertEquals(0.5D, WeatherCloudCoverage.coverageFor(WeatherType.CLOUDY), EPS);
        assertEquals(WeatherCloudCoverage.coverageFor(WeatherType.RAIN), WeatherCloudCoverage.coverageFor(WeatherType.CLOUDY), EPS);
        assertEquals(0.5D, WeatherCloudCoverage.coverageFor(WeatherType.CLOUDY, 1), EPS);
        assertEquals(0.5D, WeatherCloudCoverage.coverageFor(WeatherType.CLOUDY, 4), EPS);
        assertFalse(WeatherType.CLOUDY.isRaining());
        assertFalse(WeatherType.CLOUDY.isThundering());
        assertFalse(WeatherType.SUNNY.isRaining());
        assertFalse(WeatherType.SUNNY.isThundering());
    }

    @Test
    void rainyDaysKeepConstantBaseCoverageAcrossConsecutiveDays() {
        assertEquals(0.5D, WeatherCloudCoverage.coverageFor(WeatherType.RAIN), EPS);
        assertEquals(0.5D, WeatherCloudCoverage.coverageFor(WeatherType.RAIN, 1), EPS);
        assertEquals(0.5D, WeatherCloudCoverage.coverageFor(WeatherType.RAIN, 2), EPS);
        assertEquals(0.5D, WeatherCloudCoverage.coverageFor(WeatherType.RAIN, 3), EPS);
        assertEquals(0.5D, WeatherCloudCoverage.coverageFor(WeatherType.RAIN, 5), EPS);
        assertEquals(0.5D, WeatherCloudCoverage.coverageFor(WeatherType.RAIN, 50), EPS);
    }

    @Test
    void thunderyDaysKeepConstantBaseCoverageAcrossConsecutiveDays() {
        assertEquals(1.0D, WeatherCloudCoverage.coverageFor(WeatherType.THUNDER), EPS);
        assertEquals(1.0D, WeatherCloudCoverage.coverageFor(WeatherType.THUNDER, 1), EPS);
        assertEquals(1.0D, WeatherCloudCoverage.coverageFor(WeatherType.THUNDER, 2), EPS);
        assertEquals(1.0D, WeatherCloudCoverage.coverageFor(WeatherType.THUNDER, 3), EPS);
        assertEquals(1.0D, WeatherCloudCoverage.coverageFor(WeatherType.THUNDER, 20), EPS);
    }

    @Test
    void extremeStreakValuesReturnConstantPerWeatherCoverageWithoutOverflow() {
        assertEquals(0.0D, WeatherCloudCoverage.coverageFor(WeatherType.SUNNY, 0), EPS);
        assertEquals(0.25D, WeatherCloudCoverage.coverageFor(WeatherType.CLEAR, 0), EPS);
        assertEquals(0.5D, WeatherCloudCoverage.coverageFor(WeatherType.CLOUDY, -3), EPS);
        assertEquals(0.5D, WeatherCloudCoverage.coverageFor(WeatherType.RAIN, -5), EPS);
        assertEquals(1.0D, WeatherCloudCoverage.coverageFor(WeatherType.THUNDER, Integer.MIN_VALUE), EPS);
        assertEquals(0.0D, WeatherCloudCoverage.coverageFor(WeatherType.SUNNY, Integer.MAX_VALUE), EPS);
        assertEquals(0.25D, WeatherCloudCoverage.coverageFor(WeatherType.CLEAR, Integer.MAX_VALUE), EPS);
        assertEquals(0.5D, WeatherCloudCoverage.coverageFor(WeatherType.CLOUDY, Integer.MAX_VALUE), EPS);
        assertEquals(0.5D, WeatherCloudCoverage.coverageFor(WeatherType.RAIN, Integer.MAX_VALUE), EPS);
        assertEquals(1.0D, WeatherCloudCoverage.coverageFor(WeatherType.THUNDER, Integer.MAX_VALUE), EPS);
        assertEquals(0.25D, WeatherCloudCoverage.coverageFor(null), EPS);
    }

    @Test
    void cloudBroadcastDoesNotRepeatWhenSameWeatherContinuesAcrossDays() {
        DailyWeatherSavedData data = new DailyWeatherSavedData();
        assertTrue(data.needsCloudBroadcast(WeatherType.RAIN, 1));
        data.markCloudBroadcast(WeatherType.RAIN, 1);

        assertFalse(data.needsCloudBroadcast(WeatherType.RAIN, 2));
        assertFalse(data.needsCloudBroadcast(WeatherType.RAIN, 5));
        assertTrue(data.needsCloudBroadcast(WeatherType.CLEAR, 1));
    }

    @Test
    void streakUpdatesAcrossConsecutiveDaysAndMidDayOverrides() {
        DailyWeatherSavedData data = new DailyWeatherSavedData();

        // Day 0: initial Clear -> streak 1
        DailyWeatherManager.updateWeatherStreak(data, 0L, 1000L, WeatherType.CLEAR, null);
        assertEquals(WeatherType.CLEAR, data.getStreakWeather());
        assertEquals(1, data.getStreakDays());
        assertEquals(0L, data.getLastStreakDay());

        // Same day, same weather -> unchanged
        DailyWeatherManager.updateWeatherStreak(data, 0L, 12000L, WeatherType.CLEAR, null);
        assertEquals(1, data.getStreakDays());

        // Day 1: consecutive Clear -> streak 2 (coverage stays 0.25)
        DailyWeatherManager.updateWeatherStreak(data, 1L, 25000L, WeatherType.CLEAR, null);
        assertEquals(WeatherType.CLEAR, data.getStreakWeather());
        assertEquals(2, data.getStreakDays());
        assertEquals(0.25D, WeatherCloudCoverage.coverageFor(data.getStreakWeather(), data.getStreakDays()), EPS);

        // Day 1 mid-day switch to Rain (e.g., /weather rain) -> streak resets to 1 (0.5)
        DailyWeatherManager.updateWeatherStreak(data, 1L, 26000L, WeatherType.RAIN, null);
        assertEquals(WeatherType.RAIN, data.getStreakWeather());
        assertEquals(1, data.getStreakDays());

        // Day 2: consecutive Rain -> streak 2 (coverage stays 0.5)
        DailyWeatherManager.updateWeatherStreak(data, 2L, 48000L, WeatherType.RAIN, null);
        assertEquals(WeatherType.RAIN, data.getStreakWeather());
        assertEquals(2, data.getStreakDays());
        assertEquals(0.5D, WeatherCloudCoverage.coverageFor(data.getStreakWeather(), data.getStreakDays()), EPS);

        // Day 3: Thunder -> streak resets to 1 (1.0)
        DailyWeatherManager.updateWeatherStreak(data, 3L, 72000L, WeatherType.THUNDER, null);
        assertEquals(WeatherType.THUNDER, data.getStreakWeather());
        assertEquals(1, data.getStreakDays());

        // Day 4: consecutive Thunder -> streak 2 (coverage stays 1.0)
        DailyWeatherManager.updateWeatherStreak(data, 4L, 96000L, WeatherType.THUNDER, null);
        assertEquals(WeatherType.THUNDER, data.getStreakWeather());
        assertEquals(2, data.getStreakDays());
        assertEquals(1.0D, WeatherCloudCoverage.coverageFor(data.getStreakWeather(), data.getStreakDays()), EPS);

        // Backward time jump (/time set 0) -> resets to streak 1
        DailyWeatherManager.updateWeatherStreak(data, 0L, 0L, WeatherType.CLEAR, null);
        assertEquals(WeatherType.CLEAR, data.getStreakWeather());
        assertEquals(1, data.getStreakDays());
        assertEquals(0L, data.getLastStreakDay());
    }

    @Test
    void multiDaySkipWalksPrePruneScheduleAccurately() {
        DailyWeatherSavedData data = new DailyWeatherSavedData();
        DailyWeatherManager.updateWeatherStreak(data, 0L, 0L, WeatherType.CLEAR, null);

        NavigableMap<Long, WeatherType> schedule = new TreeMap<>();
        schedule.put(0L, WeatherType.CLEAR);
        schedule.put(1L, WeatherType.RAIN);
        schedule.put(2L, WeatherType.RAIN);
        schedule.put(3L, WeatherType.RAIN);

        // Jump straight from Day 0 to Day 3
        DailyWeatherManager.updateWeatherStreak(data, 3L, 72000L, WeatherType.RAIN, schedule);
        assertEquals(WeatherType.RAIN, data.getStreakWeather());
        assertEquals(3, data.getStreakDays());
        assertEquals(3L, data.getLastStreakDay());
        assertEquals(0.5D, WeatherCloudCoverage.coverageFor(data.getStreakWeather(), data.getStreakDays()), EPS);
    }

    @Test
    void savedDataPersistsStreakAcrossNbtRoundTrip() {
        DailyWeatherSavedData original = new DailyWeatherSavedData();
        original.putScheduledWeather(5L, WeatherType.THUNDER);
        original.setLastProcessedDay(5L);
        original.setStreakState(WeatherType.THUNDER, 2, 5L);

        CompoundTag saved = original.save(new CompoundTag(), null);
        DailyWeatherSavedData loaded = DailyWeatherSavedData.load(saved, null);

        assertEquals(WeatherType.THUNDER, loaded.getStreakWeather());
        assertEquals(2, loaded.getStreakDays());
        assertEquals(5L, loaded.getLastStreakDay());
    }

    @Test
    void multiDaySkipPastExpiredOverrideIncludesOverrideDaysInStreak() {
        DailyWeatherSavedData data = new DailyWeatherSavedData();
        DailyWeatherManager.updateWeatherStreak(data, 0L, 1000L, WeatherType.RAIN, null);

        // Schedule was CLEAR on days 1..3, but a RAIN override was active through day 2 (until tick 72000)
        // and has just expired right before day 3 starts.
        NavigableMap<Long, WeatherType> schedule = new TreeMap<>();
        schedule.put(0L, WeatherType.CLEAR);
        schedule.put(1L, WeatherType.CLEAR);
        schedule.put(2L, WeatherType.CLEAR);
        schedule.put(3L, WeatherType.RAIN);

        // Clear override on savedData (simulating tickWeather clearing an expired override)
        // while passing the pre-clear override state into updateWeatherStreak.
        DailyWeatherManager.updateWeatherStreak(
                data,
                3L,
                72000L,
                WeatherType.RAIN,
                schedule,
                WeatherType.RAIN,
                72000L
        );

        assertEquals(WeatherType.RAIN, data.getStreakWeather());
        // Day 0 (RAIN) + Day 1 (override RAIN) + Day 2 (override RAIN) + Day 3 (RAIN) = 4 consecutive rain days
        assertEquals(4, data.getStreakDays());
        assertEquals(3L, data.getLastStreakDay());
    }
}
