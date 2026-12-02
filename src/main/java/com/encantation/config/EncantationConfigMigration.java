package com.encantation.config;

import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import com.encantation.Encantation;
import com.encantation.weather.CloudNoiseSettings;
import com.encantation.weather.CloudNoiseType;
import net.neoforged.fml.loading.FMLPaths;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * One-time pre-load migrator that moves legacy top-level TOML keys in {@code encantation-common.toml}
 * into the reorganized {@code atmosphere}, {@code gameplay}, and {@code compatibility} categories,
 * and upgrades removed {@code cloud_noise.type} enum values to {@link CloudNoiseSettings#DEFAULT_TYPE}.
 */
public final class EncantationConfigMigration {
    private static final String COMMON_CONFIG_FILE = Encantation.MODID + "-common.toml";
    private static final List<String> CLOUD_NOISE_TYPE_PATH = List.of("atmosphere", "clouds", "cloud_noise", "type");

    private record KeyMapping(List<String> oldPath, List<String> newPath) {
    }

    private static final List<KeyMapping> KEY_MAPPINGS = List.of(
            // Weather cycle, precipitation, and forecast
            map(List.of("weather", "enable_daily_weather_cycle"), List.of("atmosphere", "weather", "enable_daily_weather_cycle")),
            map(List.of("weather", "snow_above_clouds"), List.of("atmosphere", "weather", "snow_above_clouds")),
            map(List.of("weather", "biome_colored_rain"), List.of("atmosphere", "weather", "biome_colored_rain")),
            map(List.of("weather", "forecast_days"), List.of("atmosphere", "weather", "forecast_days")),
            map(List.of("weather", "forecast_permission_level"), List.of("atmosphere", "weather", "forecast_permission_level")),

            // Weather weights and multipliers
            map(List.of("weather", "clear_weight"), List.of("atmosphere", "weather", "weights", "clear_weight")),
            map(List.of("weather", "sunny_weight"), List.of("atmosphere", "weather", "weights", "sunny_weight")),
            map(List.of("weather", "cloudy_weight"), List.of("atmosphere", "weather", "weights", "cloudy_weight")),
            map(List.of("weather", "rain_weight"), List.of("atmosphere", "weather", "weights", "rain_weight")),
            map(List.of("weather", "thunder_weight"), List.of("atmosphere", "weather", "weights", "thunder_weight")),
            map(List.of("weather", "rain_after_rain_weight_multiplier"), List.of("atmosphere", "weather", "weights", "rain_after_rain_weight_multiplier")),
            map(List.of("weather", "thunder_after_rain_weight_multiplier"), List.of("atmosphere", "weather", "weights", "thunder_after_rain_weight_multiplier")),

            // Clouds and procedural cloud noise
            map(List.of("weather", "gradient_clouds"), List.of("atmosphere", "clouds", "gradient_clouds")),
            map(List.of("weather", "noise_clouds"), List.of("atmosphere", "clouds", "noise_clouds")),
            map(List.of("weather", "weather_cloud_coverage"), List.of("atmosphere", "clouds", "weather_cloud_coverage")),
            map(List.of("weather", "cloud_noise", "type"), List.of("atmosphere", "clouds", "cloud_noise", "type")),
            map(List.of("weather", "cloud_noise", "scale"), List.of("atmosphere", "clouds", "cloud_noise", "scale")),
            map(List.of("weather", "cloud_noise", "coverage"), List.of("atmosphere", "clouds", "cloud_noise", "coverage")),
            map(List.of("weather", "cloud_noise", "octaves"), List.of("atmosphere", "clouds", "cloud_noise", "octaves")),
            map(List.of("weather", "cloud_noise", "persistence"), List.of("atmosphere", "clouds", "cloud_noise", "persistence")),
            map(List.of("weather", "cloud_noise", "lacunarity"), List.of("atmosphere", "clouds", "cloud_noise", "lacunarity")),
            map(List.of("weather", "cloud_noise", "stretch_x"), List.of("atmosphere", "clouds", "cloud_noise", "stretch_x")),
            map(List.of("weather", "cloud_noise", "stretch_z"), List.of("atmosphere", "clouds", "cloud_noise", "stretch_z")),
            map(List.of("weather", "cloud_noise", "warp"), List.of("atmosphere", "clouds", "cloud_noise", "warp")),
            map(List.of("weather", "cloud_noise", "morph_speed"), List.of("atmosphere", "clouds", "cloud_noise", "morph_speed")),
            map(List.of("weather", "cloud_noise", "seed"), List.of("atmosphere", "clouds", "cloud_noise", "seed")),

            // Sky, celestial sphere, moon phase brightness, and blood moon
            map(List.of("sky", "real_celestial_stars"), List.of("atmosphere", "sky", "real_celestial_stars")),
            map(List.of("sky", "observer_latitude"), List.of("atmosphere", "sky", "observer_latitude")),
            map(List.of("sky", "observer_longitude"), List.of("atmosphere", "sky", "observer_longitude")),
            map(List.of("sky", "moon_phase_night_brightness"), List.of("atmosphere", "sky", "moon_phase_night_brightness")),
            map(List.of("blood_moon", "enable_blood_moon"), List.of("atmosphere", "sky", "enable_blood_moon")),

            // Gameplay: combat, sleep & respawn, signs
            map(List.of("combat", "remove_shield_block_delay"), List.of("gameplay", "combat", "remove_shield_block_delay")),
            map(List.of("respawn", "prevent_beds_from_setting_respawn_point"), List.of("gameplay", "sleep", "prevent_beds_from_setting_respawn_point")),
            map(List.of("sleep", "enable_sleep_nightmares"), List.of("gameplay", "sleep", "enable_sleep_nightmares")),
            map(List.of("signs", "require_coal_to_edit_signs"), List.of("gameplay", "signs", "require_coal_to_edit_signs")),
            map(List.of("signs", "consume_coal_on_sign_edit"), List.of("gameplay", "signs", "consume_coal_on_sign_edit"))
    );

    // Pruned bottom-up so nested empty tables are removed before their parent tables.
    private static final List<List<String>> LEGACY_TABLES = List.of(
            List.of("weather", "cloud_noise"),
            List.of("weather"),
            List.of("sky"),
            List.of("blood_moon"),
            List.of("combat"),
            List.of("respawn"),
            List.of("sleep"),
            List.of("signs")
    );

    private EncantationConfigMigration() {
    }

    public static void migrateDefaultCommonConfig() {
        try {
            Path configDir = FMLPaths.CONFIGDIR.get();
            if (configDir == null) {
                return;
            }
            Path configPath = configDir.resolve(COMMON_CONFIG_FILE);
            if (migrate(configPath)) {
                Encantation.LOGGER.info("Migrated legacy Encantation config categories in {}", configPath);
            }
        } catch (Throwable ex) {
            Encantation.LOGGER.warn("Failed to migrate legacy Encantation config categories; continuing with defaults.", ex);
        }
    }

    public static boolean migrate(Path configPath) {
        if (configPath == null || !Files.isRegularFile(configPath)) {
            return false;
        }
        try (CommentedFileConfig config = CommentedFileConfig.builder(configPath)
                .sync()
                .preserveInsertionOrder()
                .build()) {
            config.load();
            boolean changed = false;

            for (KeyMapping mapping : KEY_MAPPINGS) {
                if (!config.contains(mapping.oldPath())) {
                    continue;
                }
                Object legacyValue = config.getRaw(mapping.oldPath());
                if (legacyValue != null && !config.contains(mapping.newPath())) {
                    config.set(mapping.newPath(), legacyValue);
                }
                config.remove(mapping.oldPath());
                changed = true;
            }

            if (config.contains(CLOUD_NOISE_TYPE_PATH)) {
                Object rawType = config.getRaw(CLOUD_NOISE_TYPE_PATH);
                if (rawType instanceof String typeName && !isValidCloudNoiseType(typeName)) {
                    config.set(CLOUD_NOISE_TYPE_PATH, CloudNoiseSettings.DEFAULT_TYPE.name());
                    changed = true;
                }
            }

            for (List<String> legacyTable : LEGACY_TABLES) {
                if (!config.contains(legacyTable)) {
                    continue;
                }
                Object raw = config.getRaw(legacyTable);
                if (raw instanceof UnmodifiableConfig sub && sub.isEmpty()) {
                    config.remove(legacyTable);
                    changed = true;
                }
            }

            if (changed) {
                config.save();
            }
            return changed;
        }
    }

    private static boolean isValidCloudNoiseType(String raw) {
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        for (CloudNoiseType type : CloudNoiseType.values()) {
            if (type.name().equals(normalized)) {
                return true;
            }
        }
        return false;
    }

    private static KeyMapping map(List<String> oldPath, List<String> newPath) {
        return new KeyMapping(oldPath, newPath);
    }
}
