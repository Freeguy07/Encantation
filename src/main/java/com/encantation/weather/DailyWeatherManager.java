package com.encantation.weather;

import com.encantation.config.EncantationConfig;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.level.storage.ServerLevelData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class DailyWeatherManager {
    public static final long TICKS_PER_DAY = 24000L;
    private static final long MAX_WARMUP_STEPS = 16L;

    private DailyWeatherManager() {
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

    public static void tickWeather(ServerLevel overworld, ServerLevelData levelData) {
        long dayTime = overworld.getDayTime();
        long currentDay = getDayIndex(dayTime);
        DailyWeatherSavedData data = DailyWeatherSavedData.get(overworld);

        ensureSchedule(overworld, data, currentDay, EncantationConfig.getLocalWeatherForecastDays());

        WeatherType activeWeather;
        int remainingTicks;

        WeatherType override = data.getOverrideWeather();
        long overrideUntil = data.getOverrideUntilDayTime();
        if (override != null && dayTime < overrideUntil) {
            activeWeather = override;
            remainingTicks = (int) Math.min(Integer.MAX_VALUE, Math.max(1L, overrideUntil - dayTime));
        } else {
            if (override != null) {
                data.clearOverride();
            }
            WeatherType scheduled = data.getScheduledWeather(currentDay);
            activeWeather = scheduled != null ? scheduled : WeatherType.CLEAR;
            remainingTicks = getRemainingDayTicks(dayTime);
        }

        applyWeather(levelData, activeWeather, remainingTicks);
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

        ensureSchedule(overworld, data, currentDay, EncantationConfig.getLocalWeatherForecastDays());

        WeatherType weather = WeatherType.fromFlags(isRaining, isThundering);
        int rawDuration = weather == WeatherType.CLEAR ? clearTime : weatherTime;
        int duration = rawDuration > 0 ? rawDuration : getRemainingDayTicks(dayTime);
        long untilDayTime = dayTime + duration;
        data.setOverride(weather, untilDayTime);
    }

    public static ForecastSnapshot getForecast(ServerLevel overworld) {
        long dayTime = overworld.getDayTime();
        long currentDay = getDayIndex(dayTime);
        int forecastDays = EncantationConfig.getLocalWeatherForecastDays();
        boolean weatherCycleEnabled = overworld.getGameRules().getBoolean(GameRules.RULE_WEATHER_CYCLE);
        DailyWeatherSavedData data = DailyWeatherSavedData.get(overworld);

        ensureSchedule(overworld, data, currentDay, forecastDays);

        WeatherType scheduledToday = data.getScheduledWeather(currentDay);
        if (scheduledToday == null) {
            scheduledToday = WeatherType.CLEAR;
        }

        WeatherType override = data.getOverrideWeather();
        long overrideUntil = data.getOverrideUntilDayTime();
        WeatherType activeOverride = (override != null && dayTime < overrideUntil) ? override : null;

        WeatherType actualToday;
        boolean todayOverridden;
        if (!weatherCycleEnabled) {
            actualToday = getCurrentLevelWeather(overworld);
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
            WeatherType scheduled = data.getScheduledWeather(targetDay);
            WeatherType resolvedScheduled = scheduled != null ? scheduled : WeatherType.CLEAR;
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

    public static WeatherType rollNextWeather(WeatherType previousDay, RandomSource random) {
        double clearWeight = Math.max(0, EncantationConfig.getLocalWeatherClearWeight());
        double rainWeight = Math.max(0, EncantationConfig.getLocalWeatherRainWeight());
        double thunderWeight = Math.max(0, EncantationConfig.getLocalWeatherThunderWeight());

        if (previousDay == WeatherType.THUNDER) {
            thunderWeight = 0.0D;
        } else if (previousDay == WeatherType.RAIN) {
            double multiplier = Math.max(0.0D, EncantationConfig.getLocalThunderAfterRainWeightMultiplier());
            thunderWeight *= multiplier;
        }

        double totalWeight = clearWeight + rainWeight + thunderWeight;
        if (totalWeight <= 0.0D || !Double.isFinite(totalWeight)) {
            return WeatherType.CLEAR;
        }

        double roll = random.nextDouble() * totalWeight;
        if (roll < clearWeight) {
            return WeatherType.CLEAR;
        }
        if (roll < clearWeight + rainWeight || thunderWeight <= 0.0D) {
            return rainWeight > 0.0D ? WeatherType.RAIN : WeatherType.CLEAR;
        }
        return WeatherType.THUNDER;
    }

    private static void ensureSchedule(
            ServerLevel overworld,
            DailyWeatherSavedData data,
            long currentDay,
            int forecastDays
    ) {
        RandomSource random = overworld.getRandom();
        WeatherType currentLevelWeather = getCurrentLevelWeather(overworld);

        if (!data.isInitialized() || data.isScheduleEmpty()) {
            data.clearSchedule();
            data.clearOverride();
            data.putScheduledWeather(currentDay, currentLevelWeather);
            data.setLastProcessedDay(currentDay);
            data.setInitialized(true);
            extendSchedule(data, currentDay + forecastDays, random);
            return;
        }

        if (currentDay < data.getLastProcessedDay()) {
            data.clearSchedule();
            data.clearOverride();
            data.putScheduledWeather(currentDay, currentLevelWeather);
            data.setLastProcessedDay(currentDay);
            extendSchedule(data, currentDay + forecastDays, random);
            return;
        }

        if (currentDay > data.getLastProcessedDay()) {
            Map.Entry<Long, WeatherType> lastEntry = data.getLastScheduledEntry();
            if (lastEntry == null) {
                data.putScheduledWeather(currentDay, currentLevelWeather);
            } else if (currentDay > lastEntry.getKey()) {
                long gap = currentDay - lastEntry.getKey();
                long warmupSteps = Math.min(gap, MAX_WARMUP_STEPS);
                WeatherType rolled = lastEntry.getValue();
                for (long step = 0; step < warmupSteps; step++) {
                    rolled = rollNextWeather(rolled, random);
                }
                data.clearSchedule();
                data.putScheduledWeather(currentDay, rolled);
            } else {
                data.pruneBefore(currentDay);
                if (data.getScheduledWeather(currentDay) == null) {
                    data.putScheduledWeather(currentDay, currentLevelWeather);
                }
            }
            data.setLastProcessedDay(currentDay);
        } else {
            data.pruneBefore(currentDay);
            if (data.getScheduledWeather(currentDay) == null) {
                data.putScheduledWeather(currentDay, currentLevelWeather);
            }
        }

        extendSchedule(data, currentDay + forecastDays, random);
    }

    private static void extendSchedule(DailyWeatherSavedData data, long targetLastDay, RandomSource random) {
        Map.Entry<Long, WeatherType> lastEntry = data.getLastScheduledEntry();
        if (lastEntry == null) {
            return;
        }
        long day = lastEntry.getKey();
        WeatherType previous = lastEntry.getValue();
        while (day < targetLastDay) {
            day++;
            previous = rollNextWeather(previous, random);
            data.putScheduledWeather(day, previous);
        }
    }

    private static void applyWeather(ServerLevelData levelData, WeatherType weather, int remainingTicks) {
        int ticks = Math.max(1, remainingTicks);
        if (weather == WeatherType.CLEAR) {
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
