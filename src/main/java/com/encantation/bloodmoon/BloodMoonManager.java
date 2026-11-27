package com.encantation.bloodmoon;

import com.encantation.config.EncantationConfig;
import com.encantation.network.EncantationNetwork;
import com.encantation.network.SyncBloodMoonPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;

public final class BloodMoonManager {
    public enum SummonResult {
        DISABLED,
        STARTED_IMMEDIATELY,
        SCHEDULED_TONIGHT
    }

    private static final long MAX_FAST_DAY = Long.MAX_VALUE / BloodMoonHelper.TICKS_PER_DAY;
    private static final long MIN_FAST_DAY = Long.MIN_VALUE / BloodMoonHelper.TICKS_PER_DAY;

    private record ClientSyncState(long day, long dayStartTick, boolean fastOffset, boolean bloodMoonDay) {
        static final ClientSyncState INACTIVE = new ClientSyncState(Long.MIN_VALUE, 0L, false, false);

        static ClientSyncState of(long day, boolean bloodMoonDay) {
            if (!bloodMoonDay) {
                return INACTIVE;
            }
            boolean canFastOffset = day >= MIN_FAST_DAY && day <= MAX_FAST_DAY;
            long startTick = canFastOffset ? day * BloodMoonHelper.TICKS_PER_DAY : 0L;
            return new ClientSyncState(day, startTick, canFastOffset, true);
        }
    }

    // Event-cached config value (avoids ModConfigSpec lookup every tick/chunk).
    private static volatile boolean configLoaded;
    private static volatile boolean cachedConfigEnabled = true;

    // Server-side O(1) cache (main server thread).
    @Nullable
    private static ServerLevel cachedOverworld;
    private static long cachedDay = Long.MIN_VALUE;
    private static long cachedDayStartTick;
    private static boolean cachedDayFastOffset;
    private static boolean cachedEnabled;
    private static boolean cachedBloodMoonDay;
    private static boolean cachedAnnouncedCurrentDay;

    // Scoped flag active only while NaturalSpawner.spawnForChunk runs on a Blood Moon Overworld.
    private static boolean spawningUnderBloodMoon;

    // Client-side synced state (single immutable snapshot prevents torn reads).
    private static volatile ClientSyncState clientSyncState = ClientSyncState.INACTIVE;
    private static volatile float clientWaterTintFactor;
    private static int lastClientWaterTintStep;

    private BloodMoonManager() {
    }

    public static void reloadConfig() {
        cachedConfigEnabled = EncantationConfig.getLocalEnableBloodMoon();
        configLoaded = true;
    }

    private static boolean isConfigEnabled() {
        if (!configLoaded && EncantationConfig.SPEC.isLoaded()) {
            reloadConfig();
        }
        return cachedConfigEnabled;
    }

    public static void tickOverworld(ServerLevel overworld) {
        if (overworld.dimension() != Level.OVERWORLD) {
            return;
        }
        long dayTime = overworld.getDayTime();
        boolean enabled = isConfigEnabled();

        long tod;
        if (cachedOverworld == overworld && cachedEnabled == enabled && cachedDayFastOffset) {
            long delta = dayTime - cachedDayStartTick;
            if (delta >= 0L && delta < BloodMoonHelper.TICKS_PER_DAY) {
                tod = delta;
            } else {
                long day = BloodMoonHelper.dayIndex(dayTime);
                syncServerDayState(overworld, day, enabled);
                tod = BloodMoonHelper.timeOfDay(dayTime);
            }
        } else {
            long day = BloodMoonHelper.dayIndex(dayTime);
            if (cachedOverworld != overworld || cachedDay != day || cachedEnabled != enabled) {
                syncServerDayState(overworld, day, enabled);
            }
            tod = BloodMoonHelper.timeOfDay(dayTime);
        }

        if (cachedBloodMoonDay
                && !cachedAnnouncedCurrentDay
                && tod >= BloodMoonHelper.ACTIVE_START_TICK
                && tod < BloodMoonHelper.ACTIVE_END_TICK) {
            BloodMoonSavedData data = BloodMoonSavedData.get(overworld);
            data.setAnnouncedDay(cachedDay);
            cachedAnnouncedCurrentDay = true;
            announceBloodMoonRising(overworld);
        }
    }

    public static boolean isBloodMoonActive(ServerLevel level) {
        if (level.dimension() != Level.OVERWORLD || !isConfigEnabled()) {
            return false;
        }
        long dayTime = level.getDayTime();
        if (cachedOverworld == level && cachedEnabled && cachedDayFastOffset) {
            long tod = dayTime - cachedDayStartTick;
            if (tod >= 0L && tod < BloodMoonHelper.TICKS_PER_DAY) {
                return cachedBloodMoonDay
                        && tod >= BloodMoonHelper.ACTIVE_START_TICK
                        && tod < BloodMoonHelper.ACTIVE_END_TICK;
            }
        }
        if (!BloodMoonHelper.isNightActiveWindow(dayTime)) {
            return false;
        }
        long day = BloodMoonHelper.dayIndex(dayTime);
        if (cachedOverworld != level || cachedDay != day || !cachedEnabled) {
            syncServerDayState(level, day, true);
        }
        return cachedBloodMoonDay;
    }

    public static SummonResult summonBloodMoon(ServerLevel overworld) {
        if (!isConfigEnabled()) {
            return SummonResult.DISABLED;
        }

        long dayTime = overworld.getDayTime();
        long day = BloodMoonHelper.dayIndex(dayTime);
        BloodMoonSavedData data = BloodMoonSavedData.get(overworld);
        data.setState(day, true);

        EncantationNetwork.broadcastBloodMoon(overworld.getServer(), day, true);
        data.markBroadcast(day, true);

        updateServerCache(overworld, day, true, true, data.getAnnouncedDay() == day);

        if (BloodMoonHelper.isNightActiveWindow(dayTime)) {
            wakeSleepingPlayers(overworld);
            if (!cachedAnnouncedCurrentDay) {
                data.setAnnouncedDay(day);
                cachedAnnouncedCurrentDay = true;
                announceBloodMoonRising(overworld);
            }
            return SummonResult.STARTED_IMMEDIATELY;
        }

        return SummonResult.SCHEDULED_TONIGHT;
    }

    public static SyncBloodMoonPayload getSyncSnapshot(ServerLevel overworld) {
        long day = BloodMoonHelper.dayIndex(overworld.getDayTime());
        boolean enabled = isConfigEnabled();
        if (cachedOverworld != overworld || cachedDay != day || cachedEnabled != enabled) {
            syncServerDayState(overworld, day, enabled);
        }
        return new SyncBloodMoonPayload(day, cachedBloodMoonDay);
    }

    public static void clearServerCache() {
        cachedOverworld = null;
        cachedDay = Long.MIN_VALUE;
        cachedDayStartTick = 0L;
        cachedDayFastOffset = false;
        cachedEnabled = false;
        cachedBloodMoonDay = false;
        cachedAnnouncedCurrentDay = false;
        spawningUnderBloodMoon = false;
    }

    public static boolean enterBloodMoonSpawnScope(boolean active) {
        boolean previous = spawningUnderBloodMoon;
        spawningUnderBloodMoon = active;
        return previous;
    }

    public static void exitBloodMoonSpawnScope(boolean previous) {
        spawningUnderBloodMoon = previous;
    }

    public static int scaleMobCap(MobCategory category, int baseCap) {
        if (spawningUnderBloodMoon && !category.isFriendly()) {
            return baseCap * BloodMoonHelper.BLOOD_MOON_SPAWN_MULTIPLIER;
        }
        return baseCap;
    }

    public static void setClientSyncedState(long day, boolean bloodMoonDay) {
        clientSyncState = ClientSyncState.of(day, bloodMoonDay);
    }

    public static void clearClientSyncedState() {
        clientSyncState = ClientSyncState.INACTIVE;
        clientWaterTintFactor = 0.0F;
        lastClientWaterTintStep = 0;
    }

    /**
     * Updates the quantized water-tint factor on the client tick thread.
     *
     * @return {@code true} if the Overworld water tint step changed and water-containing sections should be re-meshed.
     */
    public static boolean updateClientWaterTint(@Nullable Level level) {
        if (level == null || level.dimension() != Level.OVERWORLD) {
            // Never trigger chunk/cache invalidations in non-Overworld dimensions.
            lastClientWaterTintStep = 0;
            clientWaterTintFactor = 0.0F;
            return false;
        }
        int step = BloodMoonHelper.quantizeWaterTintStep(getClientIntensity(level, 0.0F));
        if (step == lastClientWaterTintStep) {
            return false;
        }
        lastClientWaterTintStep = step;
        clientWaterTintFactor = BloodMoonHelper.waterTintFactorForStep(step);
        return true;
    }

    public static float getClientWaterTintFactor(@Nullable Level level) {
        float factor = clientWaterTintFactor;
        if (factor <= 0.0F || level == null || level.dimension() != Level.OVERWORLD) {
            return 0.0F;
        }
        return factor;
    }

    public static float getClientIntensity(@Nullable Level level, float partialTick) {
        ClientSyncState state = clientSyncState;
        if (!state.bloodMoonDay() || level == null || level.dimension() != Level.OVERWORLD) {
            return 0.0F;
        }
        return computeClientIntensityForDayTime(state, level.getDayTime(), partialTick);
    }

    static float computeClientIntensityForDayTime(long dayTime, float partialTick) {
        ClientSyncState state = clientSyncState;
        if (!state.bloodMoonDay()) {
            return 0.0F;
        }
        return computeClientIntensityForDayTime(state, dayTime, partialTick);
    }

    private static float computeClientIntensityForDayTime(ClientSyncState state, long dayTime, float partialTick) {
        if (state.fastOffset()) {
            long tod = dayTime - state.dayStartTick();
            if (tod < 0L || tod >= BloodMoonHelper.TICKS_PER_DAY) {
                return 0.0F;
            }
            return BloodMoonHelper.nightIntensityForTimeOfDay(tod, partialTick);
        }
        if (BloodMoonHelper.dayIndex(dayTime) != state.day()) {
            return 0.0F;
        }
        return BloodMoonHelper.nightIntensity(dayTime, partialTick);
    }

    private static void syncServerDayState(ServerLevel overworld, long day, boolean enabled) {
        BloodMoonSavedData data = BloodMoonSavedData.get(overworld);
        if (data.getEvaluatedDay() != day) {
            boolean rolled = BloodMoonHelper.shouldStartBloodMoon(day, overworld.getRandom().nextDouble());
            data.setState(day, rolled);
        }

        boolean effectiveBloodMoonDay = enabled && data.isBloodMoonDay();
        if (data.needsBroadcast(day, effectiveBloodMoonDay)) {
            EncantationNetwork.broadcastBloodMoon(overworld.getServer(), day, effectiveBloodMoonDay);
            data.markBroadcast(day, effectiveBloodMoonDay);
        }

        updateServerCache(overworld, day, enabled, effectiveBloodMoonDay, data.getAnnouncedDay() == day);
    }

    private static void updateServerCache(
            ServerLevel overworld,
            long day,
            boolean enabled,
            boolean bloodMoonDay,
            boolean announcedCurrentDay
    ) {
        cachedOverworld = overworld;
        cachedDay = day;
        cachedDayFastOffset = day >= MIN_FAST_DAY && day <= MAX_FAST_DAY;
        cachedDayStartTick = cachedDayFastOffset ? day * BloodMoonHelper.TICKS_PER_DAY : 0L;
        cachedEnabled = enabled;
        cachedBloodMoonDay = bloodMoonDay;
        cachedAnnouncedCurrentDay = announcedCurrentDay;
    }

    private static void announceBloodMoonRising(ServerLevel overworld) {
        Component message = Component.translatable("encantation.blood_moon.rising")
                .withStyle(ChatFormatting.DARK_RED);
        for (ServerPlayer player : overworld.players()) {
            player.displayClientMessage(message, true);
        }
    }

    private static void wakeSleepingPlayers(ServerLevel overworld) {
        Component message = Component.translatable("encantation.blood_moon.sleep_blocked");
        for (ServerPlayer player : overworld.players()) {
            if (player.isSleeping()) {
                player.stopSleepInBed(true, true);
                player.displayClientMessage(message, true);
            }
        }
    }
}
