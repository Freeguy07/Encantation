package com.encantation.weather;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DailyWeatherManagerTest {
    private static final WeatherScheduler.Weights DEFAULT_WEIGHTS =
            new WeatherScheduler.Weights(65, 0.0D, 0.0D, 25, 10, 0.7D, 3.0D);

    @Test
    void ensureScheduleInitializesAndExtendsForecastWindow() {
        DailyWeatherSavedData data = new DailyWeatherSavedData();
        RandomSource random = RandomSource.create(123L);

        DailyWeatherManager.ensureSchedule(data, 5L, 7, () -> WeatherType.RAIN, random, DEFAULT_WEIGHTS);

        assertEquals(5L, data.getLastProcessedDay());
        assertEquals(WeatherType.RAIN, data.getScheduledWeather(5L));
        for (long day = 5L; day <= 12L; day++) {
            assertNotNull(data.getScheduledWeather(day), "Expected weather for day " + day);
        }
        assertNull(data.getScheduledWeather(13L));
    }

    @Test
    void ensureScheduleDoesNotInvokeLevelWeatherSupplierWhenTodayExists() {
        DailyWeatherSavedData data = new DailyWeatherSavedData();
        RandomSource random = RandomSource.create(456L);
        DailyWeatherManager.ensureSchedule(data, 10L, 5, () -> WeatherType.CLEAR, random, DEFAULT_WEIGHTS);

        AtomicBoolean supplierCalled = new AtomicBoolean(false);
        DailyWeatherManager.ensureSchedule(
                data,
                10L,
                5,
                () -> {
                    supplierCalled.set(true);
                    return WeatherType.THUNDER;
                },
                random,
                DEFAULT_WEIGHTS
        );

        assertFalse(supplierCalled.get(), "Current level weather should not be queried when today is already scheduled");
        assertEquals(WeatherType.CLEAR, data.getScheduledWeather(10L));
    }

    @Test
    void ensureSchedulePrunesPastDaysOnAdvance() {
        DailyWeatherSavedData data = new DailyWeatherSavedData();
        RandomSource random = RandomSource.create(789L);
        DailyWeatherManager.ensureSchedule(data, 0L, 4, () -> WeatherType.CLEAR, random, DEFAULT_WEIGHTS);
        WeatherType day2Weather = data.getScheduledWeather(2L);

        DailyWeatherManager.ensureSchedule(data, 2L, 4, () -> WeatherType.THUNDER, random, DEFAULT_WEIGHTS);

        assertNull(data.getScheduledWeather(0L));
        assertNull(data.getScheduledWeather(1L));
        assertEquals(day2Weather, data.getScheduledWeather(2L));
        assertNotNull(data.getScheduledWeather(6L));
        assertEquals(2L, data.getLastProcessedDay());
    }

    @Test
    void ensureScheduleFastForwardsAcrossLargeDayGap() {
        DailyWeatherSavedData data = new DailyWeatherSavedData();
        RandomSource random = RandomSource.create(321L);
        DailyWeatherManager.ensureSchedule(data, 0L, 3, () -> WeatherType.CLEAR, random, DEFAULT_WEIGHTS);

        DailyWeatherManager.ensureSchedule(data, 10_000L, 5, () -> WeatherType.RAIN, random, DEFAULT_WEIGHTS);

        assertNull(data.getScheduledWeather(0L));
        assertEquals(10_000L, data.getLastProcessedDay());
        for (long day = 10_000L; day <= 10_005L; day++) {
            assertNotNull(data.getScheduledWeather(day));
        }
    }

    @Test
    void ensureScheduleResetsScheduleAndOverrideWhenTimeMovesBackwards() {
        DailyWeatherSavedData data = new DailyWeatherSavedData();
        RandomSource random = RandomSource.create(654L);
        DailyWeatherManager.ensureSchedule(data, 10L, 3, () -> WeatherType.CLEAR, random, DEFAULT_WEIGHTS);
        data.setOverride(WeatherType.THUNDER, 12L * DailyWeatherManager.TICKS_PER_DAY);

        DailyWeatherManager.ensureSchedule(data, 4L, 3, () -> WeatherType.RAIN, random, DEFAULT_WEIGHTS);

        assertNull(data.getOverrideWeather());
        assertEquals(4L, data.getLastProcessedDay());
        assertEquals(WeatherType.RAIN, data.getScheduledWeather(4L));
        assertNull(data.getScheduledWeather(10L));
    }

    @Test
    void readOnlyForecastNeverMutatesOrMarksSavedDataDirty() {
        DailyWeatherSavedData emptyData = new DailyWeatherSavedData();
        assertFalse(emptyData.isDirty());

        DailyWeatherManager.ForecastSnapshot first = DailyWeatherManager.buildReadOnlyForecast(
                emptyData,
                2L * DailyWeatherManager.TICKS_PER_DAY + 500L,
                7,
                false,
                WeatherType.RAIN,
                DEFAULT_WEIGHTS,
                98765L
        );
        DailyWeatherManager.ForecastSnapshot second = DailyWeatherManager.buildReadOnlyForecast(
                emptyData,
                2L * DailyWeatherManager.TICKS_PER_DAY + 500L,
                7,
                false,
                WeatherType.RAIN,
                DEFAULT_WEIGHTS,
                98765L
        );

        assertTrue(emptyData.isScheduleEmpty(), "Read-only forecast must not populate saved data");
        assertFalse(emptyData.isDirty(), "Read-only forecast must not mark saved data dirty");
        assertEquals(first, second, "Repeated read-only previews should be deterministic");
        assertEquals(2L, first.currentDay());
        assertEquals(WeatherType.RAIN, first.actualToday());
        assertEquals(7, first.upcomingDays().size());
    }

    @Test
    void readOnlyForecastReflectsActiveOverridesWithoutMutatingData() {
        DailyWeatherSavedData data = new DailyWeatherSavedData();
        RandomSource random = RandomSource.create(111L);
        DailyWeatherManager.ensureSchedule(data, 1L, 3, () -> WeatherType.CLEAR, random, DEFAULT_WEIGHTS);
        long overrideUntil = 3L * DailyWeatherManager.TICKS_PER_DAY;
        data.setOverride(WeatherType.THUNDER, overrideUntil);
        data.setDirty(false);

        DailyWeatherManager.ForecastSnapshot snapshot = DailyWeatherManager.buildReadOnlyForecast(
                data,
                DailyWeatherManager.TICKS_PER_DAY + 100L,
                3,
                true,
                WeatherType.THUNDER,
                DEFAULT_WEIGHTS,
                555L
        );

        assertFalse(data.isDirty());
        assertEquals(WeatherType.THUNDER, snapshot.actualToday());
        assertEquals(WeatherType.CLEAR, snapshot.scheduledToday());
        assertTrue(snapshot.todayOverridden());
        // Day 2 starts at 2 * 24000 < 3 * 24000 -> overridden; Day 3 starts at 3 * 24000 -> not overridden
        assertEquals(WeatherType.THUNDER, snapshot.upcomingDays().get(0).overrideWeather());
        assertNull(snapshot.upcomingDays().get(1).overrideWeather());
    }

    @Test
    void savedDataRoundTripsNbtWithLegacyCompatibility() {
        DailyWeatherSavedData original = new DailyWeatherSavedData();
        original.setLastProcessedDay(7L);
        original.putScheduledWeather(7L, WeatherType.CLEAR);
        original.putScheduledWeather(8L, WeatherType.SUNNY);
        original.putScheduledWeather(9L, WeatherType.CLOUDY);
        original.putScheduledWeather(10L, WeatherType.RAIN);
        original.putScheduledWeather(11L, WeatherType.THUNDER);
        original.setOverride(WeatherType.CLOUDY, 200_000L);

        CompoundTag tag = original.save(new CompoundTag(), null);
        assertTrue(tag.getBoolean("Initialized"));

        DailyWeatherSavedData loaded = DailyWeatherSavedData.load(tag, null);
        assertEquals(7L, loaded.getLastProcessedDay());
        assertEquals(WeatherType.CLEAR, loaded.getScheduledWeather(7L));
        assertEquals(WeatherType.SUNNY, loaded.getScheduledWeather(8L));
        assertEquals(WeatherType.CLOUDY, loaded.getScheduledWeather(9L));
        assertEquals(WeatherType.RAIN, loaded.getScheduledWeather(10L));
        assertEquals(WeatherType.THUNDER, loaded.getScheduledWeather(11L));
        assertEquals(WeatherType.CLOUDY, loaded.getOverrideWeather());
        assertEquals(200_000L, loaded.getOverrideUntilDayTime());

        // Legacy uninitialized tag with stray schedule entries loads as empty
        tag.putBoolean("Initialized", false);
        DailyWeatherSavedData uninitialized = DailyWeatherSavedData.load(tag, null);
        assertTrue(uninitialized.isScheduleEmpty());
    }

    @Test
    void savedDataTickCachesTriggerOnlyOnChange() {
        DailyWeatherSavedData data = new DailyWeatherSavedData();
        assertTrue(data.needsScheduleSync(0L, 7));

        data.putScheduledWeather(0L, WeatherType.CLEAR);
        data.markScheduleSynced(0L, 7);
        assertFalse(data.needsScheduleSync(0L, 7));
        assertTrue(data.needsScheduleSync(1L, 7));
        assertTrue(data.needsScheduleSync(0L, 10));

        assertTrue(data.needsWeatherApply(WeatherType.CLEAR, 24000L, false, false));
        data.markWeatherApplied(WeatherType.CLEAR, 24000L);
        assertFalse(data.needsWeatherApply(WeatherType.CLEAR, 24000L, false, false));
        assertTrue(data.needsWeatherApply(WeatherType.RAIN, 24000L, true, false));
        assertTrue(data.needsWeatherApply(WeatherType.CLEAR, 48000L, false, false));
        assertTrue(data.needsWeatherApply(WeatherType.CLEAR, 24000L, true, false));

        // Dry weather variants (SUNNY, CLOUDY) match (false, false) and do not re-apply every tick
        data.markWeatherApplied(WeatherType.SUNNY, 24000L);
        assertFalse(data.needsWeatherApply(WeatherType.SUNNY, 24000L, false, false));
        assertTrue(data.needsWeatherApply(WeatherType.SUNNY, 24000L, true, false));

        data.markWeatherApplied(WeatherType.CLOUDY, 24000L);
        assertFalse(data.needsWeatherApply(WeatherType.CLOUDY, 24000L, false, false));
        assertTrue(data.needsWeatherApply(WeatherType.CLOUDY, 24000L, true, true));

        data.setOverride(WeatherType.RAIN, 30000L);
        assertTrue(data.needsWeatherApply(WeatherType.CLEAR, 24000L, false, false));
    }

    @Test
    void pausedWeatherCyclePreservesSunnyAndCloudyDryVariants() {
        assertEquals(WeatherType.SUNNY, DailyWeatherManager.resolveDryVariant(WeatherType.CLEAR, WeatherType.SUNNY));
        assertEquals(WeatherType.CLOUDY, DailyWeatherManager.resolveDryVariant(WeatherType.CLEAR, WeatherType.CLOUDY));
        assertEquals(WeatherType.CLEAR, DailyWeatherManager.resolveDryVariant(WeatherType.CLEAR, WeatherType.RAIN));
        assertEquals(WeatherType.RAIN, DailyWeatherManager.resolveDryVariant(WeatherType.RAIN, WeatherType.SUNNY));

        DailyWeatherSavedData data = new DailyWeatherSavedData();
        data.putScheduledWeather(1L, WeatherType.SUNNY);
        data.setLastProcessedDay(1L);
        data.setActiveWeather(WeatherType.SUNNY);
        data.setDirty(false);

        DailyWeatherManager.ForecastSnapshot snapshot = DailyWeatherManager.buildReadOnlyForecast(
                data,
                DailyWeatherManager.TICKS_PER_DAY + 200L,
                3,
                false,
                WeatherType.CLEAR,
                DEFAULT_WEIGHTS,
                777L
        );

        assertEquals(WeatherType.SUNNY, snapshot.actualToday());
        assertFalse(data.isDirty());
    }

    @Test
    void syncedCloudWeatherRespectsAndExpiresCustomDryOverrides() {
        // Case A: daily weather cycle disabled -> /weather sunny expires back to CLEAR
        DailyWeatherSavedData disabledCycleData = new DailyWeatherSavedData();
        disabledCycleData.setOverride(WeatherType.SUNNY, 2000L);

        assertEquals(
                WeatherType.SUNNY,
                DailyWeatherManager.resolveSyncedCloudWeather(disabledCycleData, 1500L, 0L, WeatherType.CLEAR, false)
        );
        assertEquals(
                WeatherType.CLEAR,
                DailyWeatherManager.resolveSyncedCloudWeather(disabledCycleData, 2000L, 0L, WeatherType.CLEAR, false)
        );
        assertNull(disabledCycleData.getOverrideWeather());

        // Case B: daily weather cycle enabled (doWeatherCycle=false) -> /weather cloudy expires back to scheduled SUNNY
        DailyWeatherSavedData pausedCycleData = new DailyWeatherSavedData();
        pausedCycleData.putScheduledWeather(1L, WeatherType.SUNNY);
        pausedCycleData.setOverride(WeatherType.CLOUDY, DailyWeatherManager.TICKS_PER_DAY + 1000L);

        assertEquals(
                WeatherType.CLOUDY,
                DailyWeatherManager.resolveSyncedCloudWeather(pausedCycleData, DailyWeatherManager.TICKS_PER_DAY + 500L, 1L, WeatherType.CLEAR, true)
        );
        assertEquals(
                WeatherType.SUNNY,
                DailyWeatherManager.resolveSyncedCloudWeather(pausedCycleData, DailyWeatherManager.TICKS_PER_DAY + 1000L, 1L, WeatherType.CLEAR, true)
        );
        assertNull(pausedCycleData.getOverrideWeather());

        // Case C: rain immediately overrides and clears stale dry override
        DailyWeatherSavedData rainData = new DailyWeatherSavedData();
        rainData.setOverride(WeatherType.SUNNY, 5000L);
        assertEquals(
                WeatherType.RAIN,
                DailyWeatherManager.resolveSyncedCloudWeather(rainData, 1000L, 0L, WeatherType.RAIN, false)
        );
        assertNull(rainData.getOverrideWeather());
    }

    @Test
    void externalWeatherHookSuppressionIsReentrant() {
        assertFalse(DailyWeatherManager.isSuppressingExternalWeatherHook());
        DailyWeatherManager.pushExternalWeatherHookSuppression();
        assertTrue(DailyWeatherManager.isSuppressingExternalWeatherHook());
        DailyWeatherManager.pushExternalWeatherHookSuppression();
        assertTrue(DailyWeatherManager.isSuppressingExternalWeatherHook());
        DailyWeatherManager.popExternalWeatherHookSuppression();
        assertTrue(DailyWeatherManager.isSuppressingExternalWeatherHook());
        DailyWeatherManager.popExternalWeatherHookSuppression();
        assertFalse(DailyWeatherManager.isSuppressingExternalWeatherHook());
    }

    @Test
    void weatherTypeByIdAndFlagMatchingCoverAllFiveTypes() {
        assertEquals(WeatherType.CLEAR, WeatherType.byId(0));
        assertEquals(WeatherType.RAIN, WeatherType.byId(1));
        assertEquals(WeatherType.THUNDER, WeatherType.byId(2));
        assertEquals(WeatherType.SUNNY, WeatherType.byId(3));
        assertEquals(WeatherType.CLOUDY, WeatherType.byId(4));
        assertEquals(WeatherType.CLEAR, WeatherType.byId(99));
        assertEquals(WeatherType.CLEAR, WeatherType.byId(-1));

        assertTrue(WeatherType.SUNNY.matchesLevelFlags(false, false));
        assertFalse(WeatherType.SUNNY.matchesLevelFlags(true, false));
        assertTrue(WeatherType.CLOUDY.matchesLevelFlags(false, false));
        assertFalse(WeatherType.CLOUDY.matchesLevelFlags(true, false));
        assertTrue(WeatherType.RAIN.matchesLevelFlags(true, false));
        assertTrue(WeatherType.THUNDER.matchesLevelFlags(true, true));
    }
}
