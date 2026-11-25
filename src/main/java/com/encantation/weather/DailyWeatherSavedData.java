package com.encantation.weather;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;

public final class DailyWeatherSavedData extends SavedData {
    public static final String DATA_NAME = "encantation_daily_weather";

    private static final String TAG_INITIALIZED = "Initialized";
    private static final String TAG_LAST_PROCESSED_DAY = "LastProcessedDay";
    private static final String TAG_SCHEDULE = "Schedule";
    private static final String TAG_DAY = "Day";
    private static final String TAG_WEATHER = "Weather";
    private static final String TAG_OVERRIDE_WEATHER = "OverrideWeather";
    private static final String TAG_OVERRIDE_UNTIL_DAY_TIME = "OverrideUntilDayTime";
    private static final String TAG_STREAK_WEATHER = "StreakWeather";
    private static final String TAG_STREAK_DAYS = "StreakDays";
    private static final String TAG_LAST_STREAK_DAY = "LastStreakDay";

    private static final SavedData.Factory<DailyWeatherSavedData> FACTORY =
            new SavedData.Factory<>(DailyWeatherSavedData::new, DailyWeatherSavedData::load);

    private long lastProcessedDay;
    private final NavigableMap<Long, WeatherType> schedule = new TreeMap<>();
    @Nullable
    private WeatherType overrideWeather;
    private long overrideUntilDayTime = Long.MIN_VALUE;
    @Nullable
    private WeatherType streakWeather;
    private int streakDays;
    private long lastStreakDay = Long.MIN_VALUE;

    // Transient per-session tick cache (not persisted to NBT)
    private long lastEnsuredDay = Long.MIN_VALUE;
    private int lastEnsuredForecastDays = -1;
    @Nullable
    private WeatherType lastAppliedWeather;
    private long lastAppliedUntilDayTime = Long.MIN_VALUE;
    @Nullable
    private WeatherType lastBroadcastWeather;
    private int lastBroadcastStreakDays = -1;

    DailyWeatherSavedData() {
    }

    public static SavedData.Factory<DailyWeatherSavedData> factory() {
        return FACTORY;
    }

    public static DailyWeatherSavedData get(ServerLevel overworld) {
        if (overworld.dimension() != Level.OVERWORLD) {
            throw new IllegalArgumentException(
                    "DailyWeatherSavedData is only valid for the Overworld, got: " + overworld.dimension().location()
            );
        }
        return overworld.getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    public static DailyWeatherSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        DailyWeatherSavedData data = new DailyWeatherSavedData();
        data.lastProcessedDay = tag.getLong(TAG_LAST_PROCESSED_DAY);

        boolean initialized = !tag.contains(TAG_INITIALIZED, Tag.TAG_BYTE) || tag.getBoolean(TAG_INITIALIZED);
        if (initialized) {
            ListTag list = tag.getList(TAG_SCHEDULE, Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag entry = list.getCompound(i);
                long day = entry.getLong(TAG_DAY);
                WeatherType weather = WeatherType.byId(entry.getInt(TAG_WEATHER));
                data.schedule.put(day, weather);
            }
        }

        if (tag.contains(TAG_OVERRIDE_WEATHER, Tag.TAG_INT) && tag.contains(TAG_OVERRIDE_UNTIL_DAY_TIME, Tag.TAG_LONG)) {
            data.overrideWeather = WeatherType.byId(tag.getInt(TAG_OVERRIDE_WEATHER));
            data.overrideUntilDayTime = tag.getLong(TAG_OVERRIDE_UNTIL_DAY_TIME);
        }

        if (tag.contains(TAG_STREAK_WEATHER, Tag.TAG_INT)
                && tag.contains(TAG_STREAK_DAYS, Tag.TAG_INT)
                && tag.contains(TAG_LAST_STREAK_DAY, Tag.TAG_LONG)) {
            data.streakWeather = WeatherType.byId(tag.getInt(TAG_STREAK_WEATHER));
            data.streakDays = Math.max(1, tag.getInt(TAG_STREAK_DAYS));
            data.lastStreakDay = tag.getLong(TAG_LAST_STREAK_DAY);
        }

        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putBoolean(TAG_INITIALIZED, !this.schedule.isEmpty());
        tag.putLong(TAG_LAST_PROCESSED_DAY, this.lastProcessedDay);

        ListTag list = new ListTag();
        for (Map.Entry<Long, WeatherType> entry : this.schedule.entrySet()) {
            CompoundTag entryTag = new CompoundTag();
            entryTag.putLong(TAG_DAY, entry.getKey());
            entryTag.putInt(TAG_WEATHER, entry.getValue().id());
            list.add(entryTag);
        }
        tag.put(TAG_SCHEDULE, list);

        if (this.overrideWeather != null) {
            tag.putInt(TAG_OVERRIDE_WEATHER, this.overrideWeather.id());
            tag.putLong(TAG_OVERRIDE_UNTIL_DAY_TIME, this.overrideUntilDayTime);
        }

        if (this.streakWeather != null && this.streakDays > 0 && this.lastStreakDay != Long.MIN_VALUE) {
            tag.putInt(TAG_STREAK_WEATHER, this.streakWeather.id());
            tag.putInt(TAG_STREAK_DAYS, this.streakDays);
            tag.putLong(TAG_LAST_STREAK_DAY, this.lastStreakDay);
        }

        return tag;
    }

    public long getLastProcessedDay() {
        return this.lastProcessedDay;
    }

    public void setLastProcessedDay(long lastProcessedDay) {
        if (this.lastProcessedDay != lastProcessedDay) {
            this.lastProcessedDay = lastProcessedDay;
            this.setDirty();
        }
    }

    @Nullable
    public WeatherType getScheduledWeather(long day) {
        return this.schedule.get(day);
    }

    public void putScheduledWeather(long day, WeatherType weather) {
        WeatherType previous = this.schedule.put(day, weather);
        if (previous != weather) {
            this.setDirty();
        }
    }

    public boolean isScheduleEmpty() {
        return this.schedule.isEmpty();
    }

    public NavigableMap<Long, WeatherType> copySchedule() {
        return new TreeMap<>(this.schedule);
    }

    @Nullable
    public Map.Entry<Long, WeatherType> getLastScheduledEntry() {
        return this.schedule.lastEntry();
    }

    public void clearSchedule() {
        if (!this.schedule.isEmpty()) {
            this.schedule.clear();
            this.setDirty();
        }
    }

    public void pruneBefore(long minDay) {
        if (this.schedule.isEmpty()) {
            return;
        }
        NavigableMap<Long, WeatherType> head = this.schedule.headMap(minDay, false);
        if (!head.isEmpty()) {
            head.clear();
            this.setDirty();
        }
    }

    @Nullable
    public WeatherType getOverrideWeather() {
        return this.overrideWeather;
    }

    public long getOverrideUntilDayTime() {
        return this.overrideUntilDayTime;
    }

    public void setOverride(WeatherType weather, long untilDayTime) {
        if (this.overrideWeather != weather || this.overrideUntilDayTime != untilDayTime) {
            this.overrideWeather = weather;
            this.overrideUntilDayTime = untilDayTime;
            this.lastAppliedWeather = null;
            this.lastAppliedUntilDayTime = Long.MIN_VALUE;
            this.setDirty();
        }
    }

    public void clearOverride() {
        if (this.overrideWeather != null || this.overrideUntilDayTime != Long.MIN_VALUE) {
            this.overrideWeather = null;
            this.overrideUntilDayTime = Long.MIN_VALUE;
            this.lastAppliedWeather = null;
            this.lastAppliedUntilDayTime = Long.MIN_VALUE;
            this.setDirty();
        }
    }

    public boolean needsScheduleSync(long currentDay, int forecastDays) {
        return this.schedule.isEmpty()
                || this.lastEnsuredDay != currentDay
                || this.lastEnsuredForecastDays != forecastDays;
    }

    public void markScheduleSynced(long currentDay, int forecastDays) {
        this.lastEnsuredDay = currentDay;
        this.lastEnsuredForecastDays = forecastDays;
    }

    public boolean needsWeatherApply(
            WeatherType activeWeather,
            long activeUntilDayTime,
            boolean levelIsRaining,
            boolean levelIsThundering
    ) {
        return this.lastAppliedWeather != activeWeather
                || this.lastAppliedUntilDayTime != activeUntilDayTime
                || !activeWeather.matchesLevelFlags(levelIsRaining, levelIsThundering);
    }

    public void markWeatherApplied(WeatherType activeWeather, long activeUntilDayTime) {
        this.lastAppliedWeather = activeWeather;
        this.lastAppliedUntilDayTime = activeUntilDayTime;
    }

    @Nullable
    public WeatherType getStreakWeather() {
        return this.streakWeather;
    }

    public int getStreakDays() {
        return this.streakDays;
    }

    public long getLastStreakDay() {
        return this.lastStreakDay;
    }

    public void setStreakState(WeatherType weather, int days, long dayIndex) {
        int clampedDays = Math.max(1, days);
        if (this.streakWeather != weather || this.streakDays != clampedDays || this.lastStreakDay != dayIndex) {
            this.streakWeather = weather;
            this.streakDays = clampedDays;
            this.lastStreakDay = dayIndex;
            this.setDirty();
        }
    }

    public boolean needsCloudBroadcast(WeatherType weather, int streakDays) {
        return this.lastBroadcastWeather != weather;
    }

    public void markCloudBroadcast(WeatherType weather, int streakDays) {
        this.lastBroadcastWeather = weather;
        this.lastBroadcastStreakDays = streakDays;
    }
}
