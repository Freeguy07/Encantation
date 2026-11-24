package com.encantation.client.render;

import com.encantation.config.EncantationConfig;
import com.encantation.weather.CloudNoiseSettings;
import com.encantation.weather.CloudNoiseType;
import com.encantation.weather.WeatherCloudCoverage;
import com.encantation.weather.WeatherType;
import net.minecraft.client.multiplayer.ClientLevel;

import javax.annotation.Nullable;

/**
 * Holds live client-side cloud noise settings for instant in-game previewing,
 * synced with {@link EncantationConfig} for persistence and disk reload,
 * as well as server-synced weather streak coverage.
 */
public final class CloudNoiseManager {
    private static volatile CloudNoiseSettings liveSettings = CloudNoiseSettings.defaultWithRandomSeed();
    private static volatile boolean liveNoiseEnabled = true;
    private static volatile boolean liveGradientEnabled = true;
    private static volatile boolean liveWeatherCoverageEnabled = true;
    private static volatile boolean initializedFromConfig;
    private static volatile long version = 1L;

    private static volatile WeatherType syncedWeather = WeatherType.CLEAR;
    private static volatile int syncedStreakDays = 1;
    private static volatile double syncedWeatherCoverage = WeatherCloudCoverage.CLEAR_BASE_COVERAGE;
    private static volatile boolean hasServerWeatherSync;

    private CloudNoiseManager() {
    }

    public static void ensureLoadedFromConfig() {
        if (!initializedFromConfig && EncantationConfig.SPEC.isLoaded()) {
            reloadFromConfig();
        }
    }

    public static void reloadFromConfig() {
        initializedFromConfig = true;
        liveNoiseEnabled = EncantationConfig.getLocalNoiseCloudsEnabled();
        liveGradientEnabled = EncantationConfig.getLocalGradientCloudsEnabled();
        liveWeatherCoverageEnabled = EncantationConfig.getLocalWeatherCloudCoverageEnabled();
        liveSettings = EncantationConfig.getLocalCloudNoiseSettings();
        bumpVersion();
    }

    public static CloudNoiseSettings getSettings() {
        ensureLoadedFromConfig();
        return liveSettings;
    }

    public static boolean isNoiseCloudsEnabled() {
        ensureLoadedFromConfig();
        return liveNoiseEnabled;
    }

    public static boolean isGradientCloudsEnabled() {
        ensureLoadedFromConfig();
        return liveGradientEnabled;
    }

    public static boolean isWeatherCoverageEnabled() {
        ensureLoadedFromConfig();
        return liveWeatherCoverageEnabled;
    }

    public static boolean hasServerWeatherSync() {
        return hasServerWeatherSync;
    }

    public static WeatherType getEffectiveWeatherType(@Nullable ClientLevel level) {
        if (hasServerWeatherSync) {
            return syncedWeather;
        }
        if (level != null) {
            return WeatherType.fromFlags(level.isRaining(), level.isThundering());
        }
        return WeatherType.CLEAR;
    }

    public static int getEffectiveStreakDays() {
        return hasServerWeatherSync ? syncedStreakDays : 1;
    }

    public static double getEffectiveCoverage(@Nullable ClientLevel level) {
        ensureLoadedFromConfig();
        if (!liveWeatherCoverageEnabled) {
            return liveSettings.coverage();
        }
        if (hasServerWeatherSync) {
            return syncedWeatherCoverage;
        }
        if (level != null) {
            WeatherType fallbackWeather = WeatherType.fromFlags(level.isRaining(), level.isThundering());
            return WeatherCloudCoverage.coverageFor(fallbackWeather, 1);
        }
        return liveSettings.coverage();
    }

    public static CloudNoiseSettings getEffectiveSettings(@Nullable ClientLevel level) {
        CloudNoiseSettings base = getSettings();
        double effectiveCoverage = getEffectiveCoverage(level);
        if (Math.abs(effectiveCoverage - base.coverage()) <= 1.0E-6D) {
            return base;
        }
        return base.withCoverage(effectiveCoverage);
    }

    public static long getVersion() {
        return version;
    }

    public static void setLiveSettings(CloudNoiseSettings settings) {
        if (settings != null && !settings.equals(liveSettings)) {
            liveSettings = settings;
            bumpVersion();
        }
    }

    public static void setLiveNoiseEnabled(boolean enabled) {
        if (liveNoiseEnabled != enabled) {
            liveNoiseEnabled = enabled;
            bumpVersion();
        }
    }

    public static void setLiveGradientEnabled(boolean enabled) {
        if (liveGradientEnabled != enabled) {
            liveGradientEnabled = enabled;
            bumpVersion();
        }
    }

    public static void setLiveWeatherCoverageEnabled(boolean enabled) {
        ensureLoadedFromConfig();
        if (liveWeatherCoverageEnabled != enabled) {
            liveWeatherCoverageEnabled = enabled;
            bumpVersion();
        }
    }

    public static void setSyncedWeather(WeatherType weather, int streakDays, double coverage) {
        WeatherType safeWeather = weather != null ? weather : WeatherType.CLEAR;
        int safeDays = Math.max(1, streakDays);
        double clampedCoverage = Math.max(CloudNoiseSettings.MIN_COVERAGE, Math.min(CloudNoiseSettings.MAX_COVERAGE, coverage));
        boolean changed = !hasServerWeatherSync
                || syncedWeather != safeWeather
                || syncedStreakDays != safeDays
                || Math.abs(syncedWeatherCoverage - clampedCoverage) > 1.0E-6D;
        syncedWeather = safeWeather;
        syncedStreakDays = safeDays;
        syncedWeatherCoverage = clampedCoverage;
        hasServerWeatherSync = true;
        if (changed && liveWeatherCoverageEnabled) {
            bumpVersion();
        }
    }

    public static void clearSyncedWeather() {
        boolean hadSync = hasServerWeatherSync;
        hasServerWeatherSync = false;
        syncedWeather = WeatherType.CLEAR;
        syncedStreakDays = 1;
        syncedWeatherCoverage = WeatherCloudCoverage.CLEAR_BASE_COVERAGE;
        if (hadSync && liveWeatherCoverageEnabled) {
            bumpVersion();
        }
    }

    public static void applyAndSave(CloudNoiseSettings settings) {
        setLiveSettings(settings);
        saveToConfig();
    }

    public static void applyPresetAndSave(CloudNoiseSettings.Preset preset) {
        setLiveWeatherCoverageEnabled(false);
        CloudNoiseSettings updated = preset.settingsPreservingSeed(getSettings().seed());
        applyAndSave(updated);
    }

    public static long randomizeSeed(boolean save) {
        long newSeed = CloudNoiseSettings.randomSeed();
        CloudNoiseSettings updated = getSettings().withSeed(newSeed);
        if (save) {
            applyAndSave(updated);
        } else {
            setLiveSettings(updated);
        }
        return newSeed;
    }

    public static void resetToDefaults(boolean save) {
        setLiveWeatherCoverageEnabled(true);
        CloudNoiseSettings defaults = CloudNoiseSettings.defaultWithRandomSeed();
        if (save) {
            applyAndSave(defaults);
        } else {
            setLiveSettings(defaults);
        }
    }

    public static void setType(CloudNoiseType type, boolean save) {
        CloudNoiseSettings updated = getSettings().withType(type);
        if (save) {
            applyAndSave(updated);
        } else {
            setLiveSettings(updated);
        }
    }

    public static void saveToConfig() {
        EncantationConfig.saveCloudNoiseConfig(
                liveNoiseEnabled,
                liveGradientEnabled,
                liveWeatherCoverageEnabled,
                liveSettings
        );
    }

    private static void bumpVersion() {
        version++;
        GradientCloudRenderer.markMeshDirty();
    }
}
