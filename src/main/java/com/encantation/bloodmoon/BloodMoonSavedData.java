package com.encantation.bloodmoon;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;

public final class BloodMoonSavedData extends SavedData {
    public static final String DATA_NAME = "encantation_blood_moon";

    private static final String TAG_EVALUATED_DAY = "EvaluatedDay";
    private static final String TAG_IS_BLOOD_MOON_DAY = "IsBloodMoonDay";
    private static final String TAG_ANNOUNCED_DAY = "AnnouncedDay";

    private static final SavedData.Factory<BloodMoonSavedData> FACTORY =
            new SavedData.Factory<>(BloodMoonSavedData::new, BloodMoonSavedData::load);

    private long evaluatedDay = Long.MIN_VALUE;
    private boolean bloodMoonDay;
    private long announcedDay = Long.MIN_VALUE;

    // Transient per-session broadcast tracking (not persisted).
    private boolean hasBroadcast;
    private long lastBroadcastDay = Long.MIN_VALUE;
    private boolean lastBroadcastBloodMoonDay;

    BloodMoonSavedData() {
    }

    public static BloodMoonSavedData get(ServerLevel overworld) {
        if (overworld.dimension() != Level.OVERWORLD) {
            throw new IllegalArgumentException(
                    "BloodMoonSavedData is only valid for the Overworld, got: " + overworld.dimension().location()
            );
        }
        return overworld.getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    public static BloodMoonSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        BloodMoonSavedData data = new BloodMoonSavedData();
        if (tag.contains(TAG_EVALUATED_DAY, Tag.TAG_LONG)) {
            data.evaluatedDay = tag.getLong(TAG_EVALUATED_DAY);
        }
        data.bloodMoonDay = tag.getBoolean(TAG_IS_BLOOD_MOON_DAY);
        if (tag.contains(TAG_ANNOUNCED_DAY, Tag.TAG_LONG)) {
            data.announcedDay = tag.getLong(TAG_ANNOUNCED_DAY);
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        if (this.evaluatedDay != Long.MIN_VALUE) {
            tag.putLong(TAG_EVALUATED_DAY, this.evaluatedDay);
        }
        tag.putBoolean(TAG_IS_BLOOD_MOON_DAY, this.bloodMoonDay);
        if (this.announcedDay != Long.MIN_VALUE) {
            tag.putLong(TAG_ANNOUNCED_DAY, this.announcedDay);
        }
        return tag;
    }

    public long getEvaluatedDay() {
        return this.evaluatedDay;
    }

    public boolean isBloodMoonDay() {
        return this.bloodMoonDay;
    }

    public void setState(long day, boolean isBloodMoon) {
        if (this.evaluatedDay != day || this.bloodMoonDay != isBloodMoon) {
            this.evaluatedDay = day;
            this.bloodMoonDay = isBloodMoon;
            this.setDirty();
        }
    }

    public long getAnnouncedDay() {
        return this.announcedDay;
    }

    public void setAnnouncedDay(long day) {
        if (this.announcedDay != day) {
            this.announcedDay = day;
            this.setDirty();
        }
    }

    public boolean needsBroadcast(long syncDay, boolean syncBloodMoon) {
        return !this.hasBroadcast
                || this.lastBroadcastDay != syncDay
                || this.lastBroadcastBloodMoonDay != syncBloodMoon;
    }

    public void markBroadcast(long syncDay, boolean syncBloodMoon) {
        this.hasBroadcast = true;
        this.lastBroadcastDay = syncDay;
        this.lastBroadcastBloodMoonDay = syncBloodMoon;
    }
}
