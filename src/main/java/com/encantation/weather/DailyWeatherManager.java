package com.encantation.weather;

import com.encantation.config.EncantationConfig;
import com.encantation.network.EncantationNetwork;
import com.encantation.network.SyncWeatherCloudPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.level.storage.ServerLevelData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.function.Supplier;

/**
 * Manages the Overworld day-by-day weather schedule, explicit overrides, and cloud-coverage sync.
 *
 * <p>The schedule is keyed by Overworld {@code dayTime} ({@code Math.floorDiv(dayTime, 24000L)}):
 * <ul>
 *     <li>When {@code doDaylightCycle} is disabled, {@code dayTime} does not advance, so the day index
 *     and scheduled weather remain frozen on the current day.</li>
 *     <li>Moving {@code dayTime} backward to an earlier day (for example via {@code /time set})
 *     clears any active override and resets the schedule starting from the current level weather.</li>
 * </ul>
 */
public final class DailyWeatherManager {
    public static final long TICKS_PER_DAY = 24000L;
    private static final long MAX_WARMUP_STEPS = 16L;
    private static final ThreadLocal<Integer> EXTERNAL_WEATHER_HOOK_SUPPRESSION_DEPTH = new ThreadLocal<>();

    private DailyWeatherManager() {
    }

    public static boolean isSuppressingExternalWeatherHook() {
        Integer depth = EXTERNAL_WEATHER_HOOK_SUPPRESSION_DEPTH.get();
        return depth != null && depth > 0;
    }

    static void pushExternalWeatherHookSuppression() {
        Integer depth = EXTERNAL_WEATHER_HOOK_SUPPRESSION_DEPTH.get();
        EXTERNAL_WEATHER_HOOK_SUPPRESSION_DEPTH.set(depth == null ? 1 : depth + 1);
    }

    static void popExternalWeatherHookSuppression() {
        Integer depth = EXTERNAL_WEATHER_HOOK_SUPPRESSION_DEPTH.get();
        if (depth == null || depth <= 1) {
            EXTERNAL_WEATHER_HOOK_SUPPRESSION_DEPTH.remove();
        } else {
            EXTERNAL_WEATHER_HOOK_SUPPRESSION_DEPTH.set(depth - 1);
        }
    }

    public static boolean isActiveFor(ServerLevel level) {
        return EncantationConfig.getLocalDailyWeatherCycleEnabled()
                && level.dimension() == Level.OVERWORLD;
    }

    public static long getDayIndex(long dayTime) {
        return Math.floorDiv(dayTime, TICKS_PER_DAY);
    }

    public static int getRemainingDayTicks(long dayTime) {
        long timeOfDay = Math.floorMod(dayTime, TICKS_PER_DAY);
        return (int) (TICKS_PER_DAY - timeOfDay);
    }

    public static WeatherType getCurrentLevelWeather(ServerLevel overworld) {
        LevelData levelData = overworld.getLevelData();
        return WeatherType.fromFlags(levelData.isRaining(), levelData.isThundering());
    }

    public static WeatherScheduler.Weights currentWeights() {
        return new WeatherScheduler.Weights(
                EncantationConfig.getLocalWeatherClearWeight(),
                EncantationConfig.getLocalWeatherSunnyWeight(),
                EncantationConfig.getLocalWeatherCloudyWeight(),
                EncantationConfig.getLocalWeatherRainWeight(),
                EncantationConfig.getLocalWeatherThunderWeight(),
                EncantationConfig.getLocalRainAfterRainWeightMultiplier(),
                EncantationConfig.getLocalThunderAfterRainWeightMultiplier()
        );
    }

    public static WeatherType rollNextWeather(WeatherType previousDay, RandomSource random) {
        return WeatherScheduler.roll(previousDay, currentWeights(), random);
    }

    public static void tickWeather(ServerLevel overworld, ServerLevelData levelData) {
        long dayTime = overworld.getDayTime();
        long currentDay = getDayIndex(dayTime);
        DailyWeatherSavedData data = DailyWeatherSavedData.get(overworld);

        syncScheduleIfNeeded(overworld, data, currentDay);

        WeatherType activeWeather;
        long activeUntilDayTime;
        WeatherType activeOverride = getActiveOverride(data, dayTime);
        if (activeOverride != null) {
            activeWeather = activeOverride;
            activeUntilDayTime = data.getOverrideUntilDayTime();
        } else {
            if (data.getOverrideWeather() != null) {
                data.clearOverride();
            }
            WeatherType scheduled = data.getScheduledWeather(currentDay);
            activeWeather = scheduled != null ? scheduled : WeatherType.CLEAR;
            activeUntilDayTime = dayTime + getRemainingDayTicks(dayTime);
        }

        if (data.needsWeatherApply(activeWeather, activeUntilDayTime, levelData.isRaining(), levelData.isThundering())) {
            int remainingTicks = (int) Math.min(Integer.MAX_VALUE, Math.max(1L, activeUntilDayTime - dayTime));
            applyWeather(levelData, activeWeather, remainingTicks);
            data.markWeatherApplied(activeWeather, activeUntilDayTime);
        }

        data.setActiveWeather(activeWeather);
        broadcastWeatherCloudIfChanged(overworld, data);
    }

    public static void onExternalWeatherChange(
            ServerLevel overworld,
            int clearTime,
            int weatherTime,
            boolean isRaining,
            boolean isThundering
    ) {
        long dayTime = overworld.getDayTime();
        long currentDay = getDayIndex(dayTime);
        DailyWeatherSavedData data = DailyWeatherSavedData.get(overworld);

        syncScheduleIfNeeded(overworld, data, currentDay);

        WeatherType weather = WeatherType.fromFlags(isRaining, isThundering);
        int rawDuration = !weather.isRaining() ? clearTime : weatherTime;
        int duration = rawDuration > 0 ? rawDuration : getRemainingDayTicks(dayTime);
        long untilDayTime = dayTime + duration;
        data.setOverride(weather, untilDayTime);

        data.setActiveWeather(weather);
        broadcastWeatherCloudIfChanged(overworld, data);
    }

    /**
     * Applies an explicit custom weather type (such as {@link WeatherType#SUNNY} or {@link WeatherType#CLOUDY})
     * from {@code /weather sunny|cloudy}, syncing both vanilla rain/thunder flags and the daily override/cloud state.
     */
    public static void setCustomWeatherOverride(ServerLevel overworld, WeatherType weather, int durationTicks) {
        if (overworld.dimension() != Level.OVERWORLD) {
            return;
        }
        long dayTime = overworld.getDayTime();
        int duration = durationTicks > 0 ? durationTicks : getRemainingDayTicks(dayTime);
        pushExternalWeatherHookSuppression();
        try {
            if (!weather.isRaining()) {
                overworld.setWeatherParameters(duration, 0, false, false);
            } else {
                overworld.setWeatherParameters(0, duration, true, weather.isThundering());
            }
        } finally {
            popExternalWeatherHookSuppression();
        }

        long currentDay = getDayIndex(dayTime);
        long untilDayTime = dayTime + duration;
        DailyWeatherSavedData data = DailyWeatherSavedData.get(overworld);
        if (isActiveFor(overworld)) {
            syncScheduleIfNeeded(overworld, data, currentDay);
            data.setOverride(weather, untilDayTime);
            data.markWeatherApplied(weather, untilDayTime);
        } else {
            data.setOverride(weather, untilDayTime);
        }
        data.setActiveWeather(weather);
        broadcastWeatherCloudIfChanged(overworld, data);
    }

    /**
     * Updates active weather and broadcasts cloud coverage when the daily weather cycle is disabled
     * or {@code doWeatherCycle} is paused.
     */
    public static void syncCloudCoverageState(ServerLevel overworld) {
        if (overworld.dimension() != Level.OVERWORLD) {
            return;
        }
        long dayTime = overworld.getDayTime();
        long currentDay = getDayIndex(dayTime);
        DailyWeatherSavedData data = DailyWeatherSavedData.get(overworld);
        WeatherType levelWeather = getCurrentLevelWeather(overworld);
        boolean dailyCycleEnabled = EncantationConfig.getLocalDailyWeatherCycleEnabled();
        WeatherType activeWeather = resolveSyncedCloudWeather(data, dayTime, currentDay, levelWeather, dailyCycleEnabled);
        data.setActiveWeather(activeWeather);
        broadcastWeatherCloudIfChanged(overworld, data);
    }

    /**
     * Clears any active custom dry override when vanilla {@code resetWeatherCycle()} runs (e.g. after sleeping
     * while the daily weather cycle is disabled).
     */
    public static void onVanillaWeatherReset(ServerLevel overworld) {
        if (overworld.dimension() != Level.OVERWORLD) {
            return;
        }
        DailyWeatherSavedData data = DailyWeatherSavedData.get(overworld);
        data.clearOverride();
        data.setActiveWeather(WeatherType.CLEAR);
        broadcastWeatherCloudIfChanged(overworld, data);
    }

    /**
     * Updates active weather and broadcasts immediately when {@code setWeatherParameters} is called while the
     * daily weather cycle is disabled.
     */
    public static void onExternalWeatherStreakUpdate(ServerLevel overworld, boolean isRaining, boolean isThundering) {
        if (overworld.dimension() != Level.OVERWORLD) {
            return;
        }
        DailyWeatherSavedData data = DailyWeatherSavedData.get(overworld);
        WeatherType weather = WeatherType.fromFlags(isRaining, isThundering);
        data.clearOverride();
        data.setActiveWeather(weather);
        broadcastWeatherCloudIfChanged(overworld, data);
    }

    public static SyncWeatherCloudPayload getWeatherCloudSnapshot(ServerLevel overworld) {
        DailyWeatherSavedData data = DailyWeatherSavedData.get(overworld);
        WeatherType levelWeather = getCurrentLevelWeather(overworld);
        WeatherType active = data.getActiveWeather();
        if (active == null) {
            active = levelWeather;
            data.setActiveWeather(active);
        }
        return SyncWeatherCloudPayload.of(active);
    }

    static WeatherType resolveSyncedCloudWeather(
            DailyWeatherSavedData data,
            long dayTime,
            long currentDay,
            WeatherType levelWeather,
            boolean dailyCycleEnabled
    ) {
        if (levelWeather.isRaining()) {
            WeatherType override = data.getOverrideWeather();
            if (override != null && (!override.isRaining() || dayTime >= data.getOverrideUntilDayTime())) {
                data.clearOverride();
            }
            return levelWeather;
        }

        WeatherType activeOverride = getActiveOverride(data, dayTime);
        if (activeOverride != null && !activeOverride.isRaining()) {
            return activeOverride;
        }
        if (data.getOverrideWeather() != null) {
            data.clearOverride();
        }
        if (dailyCycleEnabled) {
            WeatherType scheduled = data.getScheduledWeather(currentDay);
            WeatherType fallbackDry = scheduled != null ? scheduled : data.getActiveWeather();
            return resolveDryVariant(levelWeather, fallbackDry);
        }
        return WeatherType.CLEAR;
    }

    static WeatherType resolveDryVariant(WeatherType levelWeather, @Nullable WeatherType storedWeather) {
        if (levelWeather == WeatherType.CLEAR && storedWeather != null && !storedWeather.isRaining()) {
            return storedWeather;
        }
        return levelWeather;
    }

    private static void syncScheduleIfNeeded(ServerLevel overworld, DailyWeatherSavedData data, long currentDay) {
        int forecastDays = EncantationConfig.getLocalWeatherForecastDays();
        if (data.needsScheduleSync(currentDay, forecastDays)) {
            ensureSchedule(
                    data,
                    currentDay,
                    forecastDays,
                    () -> getCurrentLevelWeather(overworld),
                    overworld.getRandom(),
                    currentWeights()
            );
            data.markScheduleSynced(currentDay, forecastDays);
        }
    }

    private static void broadcastWeatherCloudIfChanged(ServerLevel overworld, DailyWeatherSavedData data) {
        WeatherType weather = data.getActiveWeather();
        if (weather == null) {
            return;
        }
        if (data.needsCloudBroadcast(weather)) {
            data.markCloudBroadcast(weather);
            EncantationNetwork.broadcastWeatherCloud(overworld.getServer(), weather);
        }
    }

    /**
     * Returns a forecast snapshot without mutating {@link DailyWeatherSavedData} or consuming the level RNG.
     * If the persisted schedule is empty or stale (for example while {@code doWeatherCycle} is disabled),
     * missing days are extended deterministically in memory only.
     */
    public static ForecastSnapshot peekForecast(ServerLevel overworld) {
        long dayTime = overworld.getDayTime();
        int forecastDays = EncantationConfig.getLocalWeatherForecastDays();
        boolean weatherCycleEnabled = overworld.getGameRules().getBoolean(GameRules.RULE_WEATHER_CYCLE);
        DailyWeatherSavedData data = DailyWeatherSavedData.get(overworld);
        long previewSeed = overworld.getSeed() ^ (getDayIndex(dayTime) * 341873128712L + 132897987541L);

        return buildReadOnlyForecast(
                data,
                dayTime,
                forecastDays,
                weatherCycleEnabled,
                getCurrentLevelWeather(overworld),
                currentWeights(),
                previewSeed
        );
    }

    static ForecastSnapshot buildReadOnlyForecast(
            DailyWeatherSavedData data,
            long dayTime,
            int forecastDays,
            boolean weatherCycleEnabled,
            WeatherType currentLevelWeather,
            WeatherScheduler.Weights weights,
            long previewSeed
    ) {
        long currentDay = getDayIndex(dayTime);
        boolean needsReset = data.isScheduleEmpty() || currentDay < data.getLastProcessedDay();
        NavigableMap<Long, WeatherType> view = buildReadOnlyScheduleView(
                data,
                currentDay,
                forecastDays,
                needsReset,
                currentLevelWeather,
                weights,
                previewSeed
        );

        WeatherType scheduledToday = view.getOrDefault(currentDay, WeatherType.CLEAR);
        WeatherType activeOverride = needsReset ? null : getActiveOverride(data, dayTime);
        long overrideUntil = data.getOverrideUntilDayTime();

        WeatherType actualToday;
        boolean todayOverridden;
        if (!weatherCycleEnabled) {
            WeatherType dryCandidate = activeOverride != null ? activeOverride : data.getActiveWeather();
            actualToday = resolveDryVariant(currentLevelWeather, dryCandidate);
            todayOverridden = activeOverride != null && activeOverride != scheduledToday;
        } else if (activeOverride != null) {
            actualToday = activeOverride;
            todayOverridden = activeOverride != scheduledToday;
        } else {
            actualToday = scheduledToday;
            todayOverridden = false;
        }

        List<ForecastDay> upcoming = new ArrayList<>(forecastDays);
        for (int offset = 1; offset <= forecastDays; offset++) {
            long targetDay = currentDay + offset;
            long targetDayStart = targetDay * TICKS_PER_DAY;
            WeatherType resolvedScheduled = view.getOrDefault(targetDay, WeatherType.CLEAR);
            WeatherType dayOverride = (activeOverride != null && targetDayStart < overrideUntil)
                    ? activeOverride
                    : null;
            upcoming.add(new ForecastDay(targetDay, offset, resolvedScheduled, dayOverride));
        }

        return new ForecastSnapshot(
                currentDay,
                actualToday,
                scheduledToday,
                todayOverridden,
                weatherCycleEnabled,
                upcoming
        );
    }

    @Nullable
    static WeatherType getActiveOverride(DailyWeatherSavedData data, long dayTime) {
        WeatherType override = data.getOverrideWeather();
        return (override != null && dayTime < data.getOverrideUntilDayTime()) ? override : null;
    }

    static void ensureSchedule(
            DailyWeatherSavedData data,
            long currentDay,
            int forecastDays,
            Supplier<WeatherType> currentLevelWeather,
            RandomSource random,
            WeatherScheduler.Weights weights
    ) {
        if (data.isScheduleEmpty() || currentDay < data.getLastProcessedDay()) {
            resetSchedule(data, currentDay, currentLevelWeather.get(), forecastDays, random, weights);
            return;
        }

        if (currentDay > data.getLastProcessedDay()) {
            advanceScheduleToDay(data, currentDay, currentLevelWeather, random, weights);
            data.setLastProcessedDay(currentDay);
        } else {
            data.pruneBefore(currentDay);
            ensureToday(data, currentDay, currentLevelWeather);
        }

        extendSchedule(data, currentDay + forecastDays, random, weights);
    }

    private static void resetSchedule(
            DailyWeatherSavedData data,
            long currentDay,
            WeatherType currentWeather,
            int forecastDays,
            RandomSource random,
            WeatherScheduler.Weights weights
    ) {
        data.clearSchedule();
        data.clearOverride();
        data.putScheduledWeather(currentDay, currentWeather);
        data.setLastProcessedDay(currentDay);
        extendSchedule(data, currentDay + forecastDays, random, weights);
    }

    private static void advanceScheduleToDay(
            DailyWeatherSavedData data,
            long currentDay,
            Supplier<WeatherType> currentLevelWeather,
            RandomSource random,
            WeatherScheduler.Weights weights
    ) {
        Map.Entry<Long, WeatherType> lastEntry = data.getLastScheduledEntry();
        if (lastEntry == null) {
            ensureToday(data, currentDay, currentLevelWeather);
        } else if (currentDay > lastEntry.getKey()) {
            fastForward(data, lastEntry, currentDay, random, weights);
        } else {
            data.pruneBefore(currentDay);
            ensureToday(data, currentDay, currentLevelWeather);
        }
    }

    private static void fastForward(
            DailyWeatherSavedData data,
            Map.Entry<Long, WeatherType> lastEntry,
            long currentDay,
            RandomSource random,
            WeatherScheduler.Weights weights
    ) {
        WeatherType rolled = rollForward(lastEntry.getValue(), currentDay - lastEntry.getKey(), weights, random);
        data.clearSchedule();
        data.putScheduledWeather(currentDay, rolled);
    }

    private static void ensureToday(
            DailyWeatherSavedData data,
            long currentDay,
            Supplier<WeatherType> currentLevelWeather
    ) {
        if (data.getScheduledWeather(currentDay) == null) {
            data.putScheduledWeather(currentDay, currentLevelWeather.get());
        }
    }

    private static void extendSchedule(
            DailyWeatherSavedData data,
            long targetLastDay,
            RandomSource random,
            WeatherScheduler.Weights weights
    ) {
        Map.Entry<Long, WeatherType> lastEntry = data.getLastScheduledEntry();
        if (lastEntry == null) {
            return;
        }
        long day = lastEntry.getKey();
        WeatherType previous = lastEntry.getValue();
        while (day < targetLastDay) {
            day++;
            previous = WeatherScheduler.roll(previous, weights, random);
            data.putScheduledWeather(day, previous);
        }
    }

    private static NavigableMap<Long, WeatherType> buildReadOnlyScheduleView(
            DailyWeatherSavedData data,
            long currentDay,
            int forecastDays,
            boolean needsReset,
            WeatherType currentLevelWeather,
            WeatherScheduler.Weights weights,
            long previewSeed
    ) {
        NavigableMap<Long, WeatherType> view;
        RandomSource previewRandom = null;

        if (needsReset) {
            view = new TreeMap<>();
            view.put(currentDay, currentLevelWeather);
        } else {
            view = data.copySchedule();
            Map.Entry<Long, WeatherType> lastEntry = view.lastEntry();
            if (lastEntry == null) {
                view.put(currentDay, currentLevelWeather);
            } else if (currentDay > lastEntry.getKey()) {
                previewRandom = RandomSource.create(previewSeed);
                WeatherType rolled = rollForward(lastEntry.getValue(), currentDay - lastEntry.getKey(), weights, previewRandom);
                view.clear();
                view.put(currentDay, rolled);
            } else {
                view.headMap(currentDay, false).clear();
                view.putIfAbsent(currentDay, currentLevelWeather);
            }
        }

        long targetLastDay = currentDay + forecastDays;
        Map.Entry<Long, WeatherType> lastEntry = view.lastEntry();
        if (lastEntry != null && lastEntry.getKey() < targetLastDay) {
            if (previewRandom == null) {
                previewRandom = RandomSource.create(previewSeed);
            }
            long day = lastEntry.getKey();
            WeatherType previous = lastEntry.getValue();
            while (day < targetLastDay) {
                day++;
                previous = WeatherScheduler.roll(previous, weights, previewRandom);
                view.put(day, previous);
            }
        }

        return view;
    }

    private static WeatherType rollForward(
            WeatherType startWeather,
            long gapDays,
            WeatherScheduler.Weights weights,
            RandomSource random
    ) {
        long warmupSteps = Math.min(gapDays, MAX_WARMUP_STEPS);
        WeatherType rolled = startWeather;
        for (long step = 0; step < warmupSteps; step++) {
            rolled = WeatherScheduler.roll(rolled, weights, random);
        }
        return rolled;
    }

    private static void applyWeather(ServerLevelData levelData, WeatherType weather, int remainingTicks) {
        int ticks = Math.max(1, remainingTicks);
        if (!weather.isRaining()) {
            levelData.setClearWeatherTime(ticks);
            levelData.setRainTime(0);
            levelData.setThunderTime(0);
        } else {
            levelData.setClearWeatherTime(0);
            levelData.setRainTime(ticks);
            levelData.setThunderTime(ticks);
        }
        levelData.setRaining(weather.isRaining());
        levelData.setThundering(weather.isThundering());
    }

    public record ForecastDay(
            long day,
            int offset,
            WeatherType scheduledWeather,
            @Nullable WeatherType overrideWeather
    ) {
    }

    public record ForecastSnapshot(
            long currentDay,
            WeatherType actualToday,
            WeatherType scheduledToday,
            boolean todayOverridden,
            boolean weatherCycleEnabled,
            List<ForecastDay> upcomingDays
    ) {
    }
}
