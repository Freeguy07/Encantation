package com.encantation.weather;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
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

    private boolean initialized;
    private long lastProcessedDay;
    private final NavigableMap<Long, WeatherType> schedule = new TreeMap<>();
    @Nullable
    private WeatherType overrideWeather;
    private long overrideUntilDayTime = Long.MIN_VALUE;

    private static final SavedData.Factory<DailyWeatherSavedData> FACTORY =
            new SavedData.Factory<>(DailyWeatherSavedData::new, DailyWeatherSavedData::load);

    public static SavedData.Factory<DailyWeatherSavedData> factory() {
        return FACTORY;
    }

    public static DailyWeatherSavedData get(ServerLevel overworld) {
        return overworld.getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    private DailyWeatherSavedData() {
    }

    public static DailyWeatherSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        DailyWeatherSavedData data = new DailyWeatherSavedData();
        data.initialized = tag.getBoolean(TAG_INITIALIZED);
        data.lastProcessedDay = tag.getLong(TAG_LAST_PROCESSED_DAY);

        ListTag list = tag.getList(TAG_SCHEDULE, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            long day = entry.getLong(TAG_DAY);
            WeatherType weather = WeatherType.byId(entry.getInt(TAG_WEATHER));
            data.schedule.put(day, weather);
        }

        if (tag.contains(TAG_OVERRIDE_WEATHER, Tag.TAG_INT) && tag.contains(TAG_OVERRIDE_UNTIL_DAY_TIME, Tag.TAG_LONG)) {
            data.overrideWeather = WeatherType.byId(tag.getInt(TAG_OVERRIDE_WEATHER));
            data.overrideUntilDayTime = tag.getLong(TAG_OVERRIDE_UNTIL_DAY_TIME);
        }

        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putBoolean(TAG_INITIALIZED, this.initialized);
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

        return tag;
    }

    public boolean isInitialized() {
        return this.initialized;
    }

    public void setInitialized(boolean initialized) {
        if (this.initialized != initialized) {
            this.initialized = initialized;
            this.setDirty();
        }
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
            this.setDirty();
        }
    }

    public void clearOverride() {
        if (this.overrideWeather != null || this.overrideUntilDayTime != Long.MIN_VALUE) {
            this.overrideWeather = null;
            this.overrideUntilDayTime = Long.MIN_VALUE;
            this.setDirty();
        }
    }
}
