package com.encantation.client.render;

import com.encantation.config.EncantationConfig;
import com.encantation.weather.CloudNoiseSettings;
import com.encantation.weather.CloudNoiseType;
import com.encantation.weather.WeatherCloudCoverage;
import com.encantation.weather.WeatherType;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;

/**
 * Holds live client-side cloud noise settings for instant in-game previewing,
 * synced with {@link EncantationConfig} for persistence and disk reload,
 * as well as server-synced Overworld weather cloud coverage.
 */
public final class CloudNoiseManager {
    private static volatile CloudNoiseSettings liveSettings = CloudNoiseSettings.DEFAULT;
    private static volatile boolean liveNoiseEnabled = true;
    private static volatile boolean liveGradientEnabled = true;
    private static volatile boolean liveWeatherCoverageEnabled = true;
    private static volatile boolean initializedFromConfig;
    private static volatile long version = 1L;

    private static volatile WeatherType syncedWeather = WeatherType.CLEAR;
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

    static boolean shouldUseSyncedOverworldWeather(@Nullable ResourceKey<Level> dimension) {
        return hasServerWeatherSync && (dimension == null || dimension == Level.OVERWORLD);
    }

    public static WeatherType getEffectiveWeather(@Nullable ClientLevel level) {
        ResourceKey<Level> dimension = level != null ? level.dimension() : null;
        if (shouldUseSyncedOverworldWeather(dimension)) {
            return syncedWeather;
        }
        if (level != null) {
            return WeatherType.fromFlags(level.isRaining(), level.isThundering());
        }
        return WeatherType.CLEAR;
    }

    public static double getEffectiveCoverage(@Nullable ClientLevel level) {
        ensureLoadedFromConfig();
        if (!liveWeatherCoverageEnabled) {
            return liveSettings.coverage();
        }
        ResourceKey<Level> dimension = level != null ? level.dimension() : null;
        if (shouldUseSyncedOverworldWeather(dimension)) {
            return syncedWeatherCoverage;
        }
        if (level != null) {
            WeatherType fallbackWeather = WeatherType.fromFlags(level.isRaining(), level.isThundering());
            return WeatherCloudCoverage.coverageFor(fallbackWeather);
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
        ensureLoadedFromConfig();
        if (settings != null && !settings.equals(liveSettings)) {
            liveSettings = settings;
            bumpVersion();
        }
    }

    public static void setLiveNoiseEnabled(boolean enabled) {
        ensureLoadedFromConfig();
        if (liveNoiseEnabled != enabled) {
            liveNoiseEnabled = enabled;
            bumpVersion();
        }
    }

    public static void setLiveGradientEnabled(boolean enabled) {
        ensureLoadedFromConfig();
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

    public static void setSyncedWeather(WeatherType weather, double coverage) {
        WeatherType safeWeather = weather != null ? weather : WeatherType.CLEAR;
        double safeCoverage = Double.isFinite(coverage)
                ? Mth.clamp(coverage, CloudNoiseSettings.MIN_COVERAGE, CloudNoiseSettings.MAX_COVERAGE)
                : WeatherCloudCoverage.coverageFor(safeWeather);
        boolean changed = !hasServerWeatherSync
                || syncedWeather != safeWeather
                || Math.abs(syncedWeatherCoverage - safeCoverage) > 1.0E-6D;
        syncedWeather = safeWeather;
        syncedWeatherCoverage = safeCoverage;
        hasServerWeatherSync = true;
        if (changed && liveWeatherCoverageEnabled) {
            bumpVersion();
        }
    }

    public static void clearSyncedWeather() {
        boolean hadSync = hasServerWeatherSync;
        hasServerWeatherSync = false;
        syncedWeather = WeatherType.CLEAR;
        syncedWeatherCoverage = WeatherCloudCoverage.CLEAR_BASE_COVERAGE;
        if (hadSync && liveWeatherCoverageEnabled) {
            bumpVersion();
        }
    }

    public static void applyAndSave(CloudNoiseSettings settings) {
        setLiveSettings(settings);
        saveToConfig();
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
