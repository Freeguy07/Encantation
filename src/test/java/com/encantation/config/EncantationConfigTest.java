package com.encantation.config;

import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EncantationConfigTest {
    @Test
    void specExposesOnlyAtmosphereGameplayAndCompatibilityTopLevelCategories() {
        Set<String> topLevelKeys = EncantationConfig.SPEC.getSpec().valueMap().keySet();
        assertEquals(Set.of("atmosphere", "gameplay", "compatibility"), topLevelKeys);
    }

    @Test
    void allConfigValuesResideAtExpectedCategoryPaths() {
        assertEquals(List.of("atmosphere", "weather", "enable_daily_weather_cycle"), EncantationConfig.ENABLE_DAILY_WEATHER_CYCLE.getPath());
        assertEquals(List.of("atmosphere", "weather", "snow_above_clouds"), EncantationConfig.SNOW_ABOVE_CLOUDS.getPath());
        assertEquals(List.of("atmosphere", "weather", "biome_colored_rain"), EncantationConfig.BIOME_COLORED_RAIN.getPath());
        assertEquals(List.of("atmosphere", "weather", "forecast_days"), EncantationConfig.WEATHER_FORECAST_DAYS.getPath());
        assertEquals(List.of("atmosphere", "weather", "forecast_permission_level"), EncantationConfig.WEATHER_FORECAST_PERMISSION_LEVEL.getPath());
        assertEquals(2, EncantationConfig.WEATHER_FORECAST_PERMISSION_LEVEL.getDefault());

        assertEquals(List.of("atmosphere", "weather", "weights", "clear_weight"), EncantationConfig.WEATHER_CLEAR_WEIGHT.getPath());
        assertEquals(List.of("atmosphere", "weather", "weights", "sunny_weight"), EncantationConfig.WEATHER_SUNNY_WEIGHT.getPath());
        assertEquals(List.of("atmosphere", "weather", "weights", "cloudy_weight"), EncantationConfig.WEATHER_CLOUDY_WEIGHT.getPath());
        assertEquals(List.of("atmosphere", "weather", "weights", "rain_weight"), EncantationConfig.WEATHER_RAIN_WEIGHT.getPath());
        assertEquals(List.of("atmosphere", "weather", "weights", "thunder_weight"), EncantationConfig.WEATHER_THUNDER_WEIGHT.getPath());
        assertEquals(List.of("atmosphere", "weather", "weights", "rain_after_rain_weight_multiplier"), EncantationConfig.RAIN_AFTER_RAIN_WEIGHT_MULTIPLIER.getPath());
        assertEquals(0.5D, EncantationConfig.RAIN_AFTER_RAIN_WEIGHT_MULTIPLIER.getDefault(), 1.0E-9D);
        assertEquals(List.of("atmosphere", "weather", "weights", "thunder_after_rain_weight_multiplier"), EncantationConfig.THUNDER_AFTER_RAIN_WEIGHT_MULTIPLIER.getPath());

        assertEquals(List.of("atmosphere", "clouds", "gradient_clouds"), EncantationConfig.GRADIENT_CLOUDS.getPath());
        assertEquals(List.of("atmosphere", "clouds", "noise_clouds"), EncantationConfig.NOISE_CLOUDS.getPath());
        assertEquals(List.of("atmosphere", "clouds", "weather_cloud_coverage"), EncantationConfig.WEATHER_CLOUD_COVERAGE.getPath());
        assertEquals(List.of("atmosphere", "clouds", "cloud_noise", "type"), EncantationConfig.CLOUD_NOISE_TYPE.getPath());
        assertEquals(List.of("atmosphere", "clouds", "cloud_noise", "scale"), EncantationConfig.CLOUD_NOISE_SCALE.getPath());
        assertEquals(11.0D, EncantationConfig.CLOUD_NOISE_SCALE.getDefault(), 1.0E-9D);
        assertEquals(List.of("atmosphere", "clouds", "cloud_noise", "coverage"), EncantationConfig.CLOUD_NOISE_COVERAGE.getPath());
        assertEquals(List.of("atmosphere", "clouds", "cloud_noise", "octaves"), EncantationConfig.CLOUD_NOISE_OCTAVES.getPath());
        assertEquals(3, EncantationConfig.CLOUD_NOISE_OCTAVES.getDefault());
        assertEquals(List.of("atmosphere", "clouds", "cloud_noise", "persistence"), EncantationConfig.CLOUD_NOISE_PERSISTENCE.getPath());
        assertEquals(0.60D, EncantationConfig.CLOUD_NOISE_PERSISTENCE.getDefault(), 1.0E-9D);
        assertEquals(List.of("atmosphere", "clouds", "cloud_noise", "lacunarity"), EncantationConfig.CLOUD_NOISE_LACUNARITY.getPath());
        assertEquals(2.00D, EncantationConfig.CLOUD_NOISE_LACUNARITY.getDefault(), 1.0E-9D);
        assertEquals(List.of("atmosphere", "clouds", "cloud_noise", "stretch_x"), EncantationConfig.CLOUD_NOISE_STRETCH_X.getPath());
        assertEquals(List.of("atmosphere", "clouds", "cloud_noise", "stretch_z"), EncantationConfig.CLOUD_NOISE_STRETCH_Z.getPath());
        assertEquals(List.of("atmosphere", "clouds", "cloud_noise", "warp"), EncantationConfig.CLOUD_NOISE_WARP.getPath());
        assertEquals(List.of("atmosphere", "clouds", "cloud_noise", "morph_speed"), EncantationConfig.CLOUD_NOISE_MORPH_SPEED.getPath());
        assertEquals(List.of("atmosphere", "clouds", "cloud_noise", "seed"), EncantationConfig.CLOUD_NOISE_SEED.getPath());

        assertEquals(List.of("atmosphere", "fog", "enable_fog_control"), EncantationConfig.FOG_CONTROL_ENABLED.getPath());
        assertEquals(List.of("atmosphere", "fog", "terrain_enabled"), EncantationConfig.FOG_TERRAIN_ENABLED.getPath());
        assertEquals(List.of("atmosphere", "fog", "terrain_start_percent"), EncantationConfig.FOG_TERRAIN_START_PERCENT.getPath());
        assertEquals(List.of("atmosphere", "fog", "terrain_end_percent"), EncantationConfig.FOG_TERRAIN_END_PERCENT.getPath());
        assertEquals(List.of("atmosphere", "fog", "terrain_shape"), EncantationConfig.FOG_TERRAIN_SHAPE.getPath());
        assertEquals(List.of("atmosphere", "fog", "terrain_horizon_blend_percent"), EncantationConfig.FOG_TERRAIN_HORIZON_BLEND_PERCENT.getPath());
        assertEquals(50.0D, EncantationConfig.FOG_TERRAIN_HORIZON_BLEND_PERCENT.getDefault(), 1.0E-9D);
        assertEquals(List.of("atmosphere", "fog", "screen_space_horizon_fog"), EncantationConfig.FOG_SCREEN_SPACE_HORIZON_ENABLED.getPath());
        assertEquals(true, EncantationConfig.FOG_SCREEN_SPACE_HORIZON_ENABLED.getDefault());
        assertEquals(List.of("atmosphere", "fog", "weather_multipliers", "enabled"), EncantationConfig.FOG_WEATHER_MULTIPLIERS_ENABLED.getPath());
        for (com.encantation.fog.FogCondition condition : com.encantation.fog.FogCondition.values()) {
            assertEquals(
                    List.of("atmosphere", "fog", "weather_multipliers", condition.startConfigKey()),
                    EncantationConfig.FOG_CONDITION_START_MULTIPLIERS.get(condition).getPath()
            );
            assertEquals(
                    List.of("atmosphere", "fog", "weather_multipliers", condition.endConfigKey()),
                    EncantationConfig.FOG_CONDITION_END_MULTIPLIERS.get(condition).getPath()
            );
        }
        assertEquals(List.of("atmosphere", "fog", "time_of_day", "enabled"), EncantationConfig.FOG_TIME_OF_DAY_ENABLED.getPath());
        assertEquals(List.of("atmosphere", "fog", "time_of_day", "night_start_offset_percent"), EncantationConfig.FOG_NIGHT_START_OFFSET_PERCENT.getPath());
        assertEquals(-50.0D, EncantationConfig.FOG_NIGHT_START_OFFSET_PERCENT.getDefault(), 1.0E-9D);
        assertEquals(List.of("atmosphere", "fog", "time_of_day", "night_end_offset_percent"), EncantationConfig.FOG_NIGHT_END_OFFSET_PERCENT.getPath());
        assertEquals(0.0D, EncantationConfig.FOG_NIGHT_END_OFFSET_PERCENT.getDefault(), 1.0E-9D);
        assertEquals(List.of("atmosphere", "fog", "time_of_day", "morning_mist_softness"), EncantationConfig.FOG_MORNING_MIST_SOFTNESS.getPath());
        assertEquals(0.65D, EncantationConfig.FOG_MORNING_MIST_SOFTNESS.getDefault(), 1.0E-9D);
        assertEquals(List.of("atmosphere", "fog", "water", "enabled"), EncantationConfig.FOG_WATER_ENABLED.getPath());
        assertEquals(List.of("atmosphere", "fog", "water", "start_blocks"), EncantationConfig.FOG_WATER_START_BLOCKS.getPath());
        assertEquals(List.of("atmosphere", "fog", "water", "end_blocks"), EncantationConfig.FOG_WATER_END_BLOCKS.getPath());
        assertEquals(50.0D, EncantationConfig.FOG_WATER_END_BLOCKS.getDefault(), 1.0E-9D);
        assertEquals(List.of("atmosphere", "fog", "water", "closer_biome_end_blocks"), EncantationConfig.FOG_WATER_CLOSER_BIOME_END_BLOCKS.getPath());
        assertEquals(30.0D, EncantationConfig.FOG_WATER_CLOSER_BIOME_END_BLOCKS.getDefault(), 1.0E-9D);
        assertEquals(List.of("atmosphere", "fog", "water", "shape"), EncantationConfig.FOG_WATER_SHAPE.getPath());
        assertEquals(List.of("atmosphere", "fog", "water", "light_fog_enabled"), EncantationConfig.FOG_WATER_LIGHT_ENABLED.getPath());
        assertEquals(List.of("atmosphere", "fog", "water", "light_bright_level"), EncantationConfig.FOG_WATER_LIGHT_BRIGHT_LEVEL.getPath());
        assertEquals(List.of("atmosphere", "fog", "water", "light_dark_level"), EncantationConfig.FOG_WATER_LIGHT_DARK_LEVEL.getPath());
        assertEquals(List.of("atmosphere", "fog", "water", "light_max_desaturation"), EncantationConfig.FOG_WATER_LIGHT_MAX_DESATURATION.getPath());
        assertEquals(List.of("atmosphere", "fog", "water", "light_min_brightness"), EncantationConfig.FOG_WATER_LIGHT_MIN_BRIGHTNESS.getPath());
        assertEquals(List.of("atmosphere", "fog", "water", "light_min_distance_scale"), EncantationConfig.FOG_WATER_LIGHT_MIN_DISTANCE_SCALE.getPath());
        assertEquals(List.of("atmosphere", "fog", "nether", "enabled"), EncantationConfig.FOG_NETHER_ENABLED.getPath());
        assertEquals(List.of("atmosphere", "fog", "nether", "start_percent"), EncantationConfig.FOG_NETHER_START_PERCENT.getPath());
        assertEquals(List.of("atmosphere", "fog", "nether", "end_percent"), EncantationConfig.FOG_NETHER_END_PERCENT.getPath());
        assertEquals(80.0D, EncantationConfig.FOG_NETHER_END_PERCENT.getDefault(), 1.0E-9D);
        assertEquals(List.of("atmosphere", "fog", "nether", "shape"), EncantationConfig.FOG_NETHER_SHAPE.getPath());
        assertEquals(List.of("atmosphere", "fog", "end", "enabled"), EncantationConfig.FOG_END_ENABLED.getPath());
        assertEquals(List.of("atmosphere", "fog", "end", "start_percent"), EncantationConfig.FOG_END_START_PERCENT.getPath());
        assertEquals(35.0D, EncantationConfig.FOG_END_START_PERCENT.getDefault(), 1.0E-9D);
        assertEquals(List.of("atmosphere", "fog", "end", "end_percent"), EncantationConfig.FOG_END_END_PERCENT.getPath());
        assertEquals(List.of("atmosphere", "fog", "end", "shape"), EncantationConfig.FOG_END_SHAPE.getPath());
        assertEquals(List.of("atmosphere", "fog", "end", "remove_boss_fog"), EncantationConfig.FOG_END_REMOVE_BOSS_FOG.getPath());
        assertTrue(EncantationConfig.getLocalFogEndRemoveBossFog());

        assertEquals(List.of("atmosphere", "sky", "real_celestial_stars"), EncantationConfig.REAL_CELESTIAL_STARS.getPath());
        assertEquals(List.of("atmosphere", "sky", "end_celestial_sky"), EncantationConfig.END_CELESTIAL_SKY.getPath());
        assertTrue(EncantationConfig.getLocalEndCelestialSkyEnabled());
        assertEquals(List.of("atmosphere", "sky", "observer_latitude"), EncantationConfig.OBSERVER_LATITUDE.getPath());
        assertEquals(List.of("atmosphere", "sky", "observer_longitude"), EncantationConfig.OBSERVER_LONGITUDE.getPath());
        assertEquals(List.of("atmosphere", "sky", "moon_phase_night_brightness"), EncantationConfig.MOON_PHASE_NIGHT_BRIGHTNESS.getPath());
        assertEquals(List.of("atmosphere", "sky", "enable_blood_moon"), EncantationConfig.ENABLE_BLOOD_MOON.getPath());
        assertEquals(List.of("atmosphere", "sky", "twilight", "twilight_horizon_enabled"), EncantationConfig.TWILIGHT_HORIZON_ENABLED.getPath());
        assertTrue(EncantationConfig.getLocalTwilightHorizonEnabled());
        assertEquals(List.of("atmosphere", "sky", "twilight", "twilight_intensity"), EncantationConfig.TWILIGHT_INTENSITY.getPath());
        assertEquals(1.0D, EncantationConfig.getLocalTwilightIntensity(), 1.0E-9D);
        assertEquals(List.of("atmosphere", "sky", "twilight", "twilight_anti_solar_glow"), EncantationConfig.TWILIGHT_ANTI_SOLAR_GLOW.getPath());
        assertTrue(EncantationConfig.getLocalTwilightAntiSolarGlowEnabled());
        assertEquals(List.of("atmosphere", "sky", "twilight", "twilight_cloud_fog_tinting"), EncantationConfig.TWILIGHT_CLOUD_FOG_TINTING.getPath());
        assertTrue(EncantationConfig.getLocalTwilightCloudFogTintingEnabled());
        assertEquals(List.of("atmosphere", "sky", "twilight", "twilight_golden_hour_lightmap"), EncantationConfig.TWILIGHT_GOLDEN_HOUR_LIGHTMAP.getPath());
        assertTrue(EncantationConfig.getLocalTwilightGoldenHourLightmapEnabled());

        assertEquals(List.of("atmosphere", "lighting", "pitch_black_caves"), EncantationConfig.PITCH_BLACK_CAVES.getPath());
        assertEquals(List.of("atmosphere", "lighting", "dark_maroon_nether_lighting"), EncantationConfig.DARK_MAROON_NETHER_LIGHTING.getPath());
        assertEquals(List.of("atmosphere", "lighting", "pitch_black_end_lighting"), EncantationConfig.PITCH_BLACK_END_LIGHTING.getPath());
        assertEquals(List.of("atmosphere", "lighting", "enable_end_flashes"), EncantationConfig.ENABLE_END_FLASHES.getPath());

        assertEquals(List.of("gameplay", "combat", "remove_shield_block_delay"), EncantationConfig.REMOVE_SHIELD_BLOCK_DELAY.getPath());
        assertEquals(List.of("gameplay", "combat", "equipment", "no_extra_weapon_durability_loss"), EncantationConfig.NO_EXTRA_WEAPON_DURABILITY_LOSS.getPath());
        assertEquals(List.of("gameplay", "combat", "equipment", "shovel_extra_knockback"), EncantationConfig.SHOVEL_EXTRA_KNOCKBACK.getPath());
        assertEquals(List.of("gameplay", "combat", "equipment", "hoe_extra_reach"), EncantationConfig.HOE_EXTRA_REACH.getPath());
        assertEquals(List.of("gameplay", "combat", "equipment", "hoe_additional_reach"), EncantationConfig.HOE_ADDITIONAL_REACH.getPath());
        assertEquals(List.of("gameplay", "combat", "equipment", "pickaxe_ignores_armor"), EncantationConfig.PICKAXE_IGNORES_ARMOR.getPath());
        assertEquals(List.of("gameplay", "combat", "equipment", "prevent_item_loss_on_break"), EncantationConfig.PREVENT_ITEM_LOSS_ON_BREAK.getPath());
        assertTrue(EncantationConfig.getLocalNoExtraWeaponDurabilityLossEnabled());
        assertTrue(EncantationConfig.getLocalShovelExtraKnockbackEnabled());
        assertTrue(EncantationConfig.getLocalHoeExtraReachEnabled());
        assertEquals(3.0D, EncantationConfig.getLocalHoeAdditionalReach(), 1.0E-9D);
        assertTrue(EncantationConfig.getLocalPickaxeIgnoresArmorEnabled());
        assertTrue(EncantationConfig.getLocalPreventItemLossOnBreakEnabled());
        assertEquals(List.of("gameplay", "sleep", "prevent_beds_from_setting_respawn_point"), EncantationConfig.PREVENT_BEDS_FROM_SETTING_RESPAWN_POINT.getPath());
        assertEquals(List.of("gameplay", "sleep", "enable_sleep_nightmares"), EncantationConfig.ENABLE_SLEEP_NIGHTMARES.getPath());
        assertEquals(List.of("gameplay", "signs", "require_coal_to_edit_signs"), EncantationConfig.REQUIRE_COAL_TO_EDIT_SIGNS.getPath());
        assertEquals(List.of("gameplay", "signs", "consume_coal_on_sign_edit"), EncantationConfig.CONSUME_COAL_ON_SIGN_EDIT.getPath());
        assertEquals(List.of("gameplay", "spawning", "compact_player_spawn_exclusion"), EncantationConfig.COMPACT_PLAYER_SPAWN_EXCLUSION.getPath());
        assertEquals(List.of("gameplay", "spawning", "enable_spawn_animations"), EncantationConfig.ENABLE_SPAWN_ANIMATIONS.getPath());
        assertTrue(EncantationConfig.getLocalSpawnAnimationsEnabled());
        assertEquals(List.of("gameplay", "spawning", "spawn_animation_player_range"), EncantationConfig.SPAWN_ANIMATION_PLAYER_RANGE.getPath());
        assertEquals(64, EncantationConfig.getLocalSpawnAnimationPlayerRange());
        assertEquals(List.of("gameplay", "spawning", "spawn_animation_invulnerable"), EncantationConfig.SPAWN_ANIMATION_INVULNERABLE.getPath());
        assertTrue(EncantationConfig.getLocalSpawnAnimationInvulnerable());
        assertEquals(List.of("gameplay", "oxygen", "damage_reduces_oxygen"), EncantationConfig.DAMAGE_REDUCES_OXYGEN.getPath());
        assertEquals(List.of("gameplay", "oxygen", "bottle_restores_oxygen_underwater"), EncantationConfig.BOTTLE_RESTORES_OXYGEN_UNDERWATER.getPath());
        assertTrue(EncantationConfig.getLocalDamageReducesOxygenEnabled());
        assertTrue(EncantationConfig.getLocalBottleRestoresOxygenUnderwaterEnabled());
        assertEquals(List.of("gameplay", "turtles", "turtle_scute_drops"), EncantationConfig.TURTLE_SCUTE_DROPS.getPath());
        assertEquals(List.of("gameplay", "turtles", "turtle_shell_upgrade"), EncantationConfig.TURTLE_SHELL_UPGRADE.getPath());
        assertTrue(EncantationConfig.getLocalTurtleScuteDropsEnabled());
        assertTrue(EncantationConfig.getLocalTurtleShellUpgradeEnabled());
        assertEquals(List.of("gameplay", "milk", "cow_milking_cooldown"), EncantationConfig.COW_MILKING_COOLDOWN.getPath());
        assertEquals(List.of("gameplay", "milk", "milk_nutritional_value"), EncantationConfig.MILK_NUTRITIONAL_VALUE.getPath());
        assertTrue(EncantationConfig.getLocalCowMilkingCooldownEnabled());
        assertTrue(EncantationConfig.getLocalMilkNutritionalValueEnabled());
        assertEquals(List.of("gameplay", "removals", "remove_glow_lichen"), EncantationConfig.REMOVE_GLOW_LICHEN.getPath());
        assertEquals(List.of("gameplay", "removals", "remove_phantoms"), EncantationConfig.REMOVE_PHANTOMS.getPath());
        assertTrue(EncantationConfig.getLocalRemoveGlowLichen());
        assertTrue(EncantationConfig.getLocalRemovePhantoms());
        assertEquals(List.of("gameplay", "anvil", "rework_anvil"), EncantationConfig.ANVIL_REWORK.getPath());
        assertTrue(EncantationConfig.getLocalAnvilReworkEnabled());
        assertEquals(List.of("gameplay", "end", "low_gravity"), EncantationConfig.END_LOW_GRAVITY.getPath());
        assertEquals(List.of("gameplay", "end", "gravity_multiplier"), EncantationConfig.END_GRAVITY_MULTIPLIER.getPath());
        assertTrue(EncantationConfig.getLocalEndLowGravityEnabled());
        assertEquals(0.30D, EncantationConfig.getLocalEndGravityMultiplier(), 1.0E-9D);
        assertEquals(List.of("gameplay", "rails", "enable_minecart_momentum_physics"), EncantationConfig.ENABLE_MINECART_MOMENTUM_PHYSICS.getPath());
        assertTrue(EncantationConfig.getLocalMinecartMomentumPhysicsEnabled());
        assertEquals(List.of("gameplay", "rails", "enable_minecart_front_impact_damage"), EncantationConfig.ENABLE_MINECART_FRONT_IMPACT_DAMAGE.getPath());
        assertTrue(EncantationConfig.getLocalMinecartFrontImpactDamageEnabled());
        assertEquals(List.of("gameplay", "boats", "enable_boat_jumping"), EncantationConfig.ENABLE_BOAT_JUMPING.getPath());
        assertTrue(EncantationConfig.getLocalBoatJumpingEnabled());
        assertEquals(List.of("gameplay", "boats", "enable_boat_airborne_tilt"), EncantationConfig.ENABLE_BOAT_AIRBORNE_TILT.getPath());
        assertTrue(EncantationConfig.getLocalBoatAirborneTiltEnabled());
        assertEquals(List.of("gameplay", "boats", "enable_boat_fall_impact_damage"), EncantationConfig.ENABLE_BOAT_FALL_IMPACT_DAMAGE.getPath());
        assertTrue(EncantationConfig.getLocalBoatFallImpactDamageEnabled());
        assertEquals(List.of("gameplay", "beacons", "exponential_beacon_range"), EncantationConfig.EXPONENTIAL_BEACON_RANGE.getPath());
        assertTrue(EncantationConfig.getLocalExponentialBeaconRangeEnabled());
        assertEquals(List.of("gameplay", "soil", "persistent_soil"), EncantationConfig.PERSISTENT_SOIL.getPath());
        assertTrue(EncantationConfig.getLocalPersistentSoilEnabled());
        assertEquals(List.of("gameplay", "soil", "adjacent_water_hydration_only"), EncantationConfig.ADJACENT_WATER_HYDRATION_ONLY.getPath());
        assertTrue(EncantationConfig.getLocalAdjacentWaterHydrationOnlyEnabled());

        assertEquals(List.of("compatibility", "modest_meals", "stamina_consumed_on_sword_blocking"), EncantationConfig.MODEST_MEALS_STAMINA_ON_SWORD_BLOCKING.getPath());
        assertEquals(List.of("compatibility", "caverns_and_chasms", "mining_sparks"), EncantationConfig.CAVERNS_AND_CHASMS_MINING_SPARKS.getPath());
        assertTrue(EncantationConfig.getLocalCavernsAndChasmsMiningSparksEnabled());
    }

    @Test
    void syncConfigPayloadCodecRoundTripsAnvilReworkAndEndGravityFlags() {
        com.encantation.network.SyncConfigPayload original = new com.encantation.network.SyncConfigPayload(
                true, false, true, false, true, false, false, true, false, true, false, false, 0.25D, false, 48, false, false,
                false, false, false, 4.5D, false, false, false
        );
        io.netty.buffer.ByteBuf buffer = io.netty.buffer.Unpooled.buffer();
        try {
            com.encantation.network.SyncConfigPayload.STREAM_CODEC.encode(buffer, original);
            com.encantation.network.SyncConfigPayload decoded = com.encantation.network.SyncConfigPayload.STREAM_CODEC.decode(buffer);
            assertEquals(original, decoded);
            assertFalse(decoded.turtleScuteDrops());
            assertFalse(decoded.reworkAnvil());
            assertFalse(decoded.endLowGravity());
            assertEquals(0.25D, decoded.endGravityMultiplier(), 1.0E-9D);
            assertFalse(decoded.splineRailsEnabled());
            assertEquals(48, decoded.splineRailMaxLength());
            assertFalse(decoded.minecartMomentumPhysicsEnabled());
            assertFalse(decoded.boatJumpingEnabled());
            assertFalse(decoded.noExtraWeaponDurabilityLoss());
            assertFalse(decoded.shovelExtraKnockback());
            assertFalse(decoded.hoeExtraReach());
            assertEquals(4.5D, decoded.hoeAdditionalReach(), 1.0E-9D);
            assertFalse(decoded.pickaxeIgnoresArmor());
            assertFalse(decoded.preventItemLossOnBreak());
            assertFalse(decoded.persistentSoil());

            EncantationConfig.applyServerSync(
                    decoded.removeShieldBlockDelay(),
                    decoded.requireCoalToEditSigns(),
                    decoded.snowAboveClouds(),
                    decoded.modestMealsStaminaOnSwordBlocking(),
                    decoded.removeGlowLichen(),
                    decoded.removePhantoms(),
                    decoded.turtleScuteDrops(),
                    decoded.turtleShellUpgrade(),
                    decoded.cowMilkingCooldown(),
                    decoded.milkNutritionalValue(),
                    decoded.reworkAnvil(),
                    decoded.endLowGravity(),
                    decoded.endGravityMultiplier(),
                    decoded.splineRailsEnabled(),
                    decoded.splineRailMaxLength(),
                    decoded.minecartMomentumPhysicsEnabled(),
                    decoded.boatJumpingEnabled(),
                    decoded.noExtraWeaponDurabilityLoss(),
                    decoded.shovelExtraKnockback(),
                    decoded.hoeExtraReach(),
                    decoded.hoeAdditionalReach(),
                    decoded.pickaxeIgnoresArmor(),
                    decoded.preventItemLossOnBreak(),
                    decoded.persistentSoil()
            );
            assertFalse(EncantationConfig.isTurtleScuteDropsEnabled(true));
            assertEquals(1.0D, EncantationConfig.getEffectiveEndGravityMultiplier(true), 1.0E-9D);
            assertFalse(EncantationConfig.isSplineRailsEnabled(true));
            assertEquals(48, EncantationConfig.getSplineRailMaxLength(true));
            assertTrue(EncantationConfig.isSplineRailsEnabled(false));
            assertEquals(32, EncantationConfig.getSplineRailMaxLength(false));
            assertFalse(EncantationConfig.isMinecartMomentumPhysicsEnabled(true));
            assertTrue(EncantationConfig.isMinecartMomentumPhysicsEnabled(false));
            assertFalse(EncantationConfig.isBoatJumpingEnabled(true));
            assertTrue(EncantationConfig.isBoatJumpingEnabled(false));
            assertFalse(EncantationConfig.isNoExtraWeaponDurabilityLossEnabled(true));
            assertTrue(EncantationConfig.isNoExtraWeaponDurabilityLossEnabled(false));
            assertFalse(EncantationConfig.isShovelExtraKnockbackEnabled(true));
            assertTrue(EncantationConfig.isShovelExtraKnockbackEnabled(false));
            assertFalse(EncantationConfig.isHoeExtraReachEnabled(true));
            assertEquals(4.5D, EncantationConfig.getHoeAdditionalReach(true), 1.0E-9D);
            assertTrue(EncantationConfig.isHoeExtraReachEnabled(false));
            assertEquals(3.0D, EncantationConfig.getHoeAdditionalReach(false), 1.0E-9D);
            assertFalse(EncantationConfig.isPickaxeIgnoresArmorEnabled(true));
            assertTrue(EncantationConfig.isPickaxeIgnoresArmorEnabled(false));
            assertFalse(EncantationConfig.isPreventItemLossOnBreakEnabled(true));
            assertTrue(EncantationConfig.isPreventItemLossOnBreakEnabled(false));
            assertFalse(EncantationConfig.isPersistentSoilEnabled(true));
            assertTrue(EncantationConfig.isPersistentSoilEnabled(false));
        } finally {
            EncantationConfig.clearServerSync();
            buffer.release();
        }
    }

    @Test
    void legacyTomlMigratesCustomValuesPrunesOldSectionsAndIsIdempotent(@TempDir Path tempDir) throws Exception {
        Path configPath = tempDir.resolve("encantation-common.toml");
        Files.writeString(configPath, """
                [combat]
                remove_shield_block_delay = false

                [signs]
                require_coal_to_edit_signs = false
                consume_coal_on_sign_edit = false

                [weather]
                enable_daily_weather_cycle = false
                clear_weight = 11
                sunny_weight = 22
                cloudy_weight = 33
                rain_weight = 44
                thunder_weight = 55
                rain_after_rain_weight_multiplier = 0.5
                thunder_after_rain_weight_multiplier = 2.5
                forecast_days = 14
                forecast_permission_level = 2
                snow_above_clouds = false
                biome_colored_rain = false
                gradient_clouds = false
                noise_clouds = false
                weather_cloud_coverage = false

                [weather.cloud_noise]
                type = "SIMPLEX"
                scale = 42.0
                coverage = 0.65
                octaves = 4
                persistence = 0.45
                lacunarity = 2.2
                stretch_x = 1.5
                stretch_z = 0.75
                warp = 0.3
                morph_speed = 0.2
                seed = 123456789

                [sky]
                real_celestial_stars = false
                observer_latitude = 35.6762
                observer_longitude = 139.6503
                moon_phase_night_brightness = false

                [respawn]
                prevent_beds_from_setting_respawn_point = true

                [sleep]
                enable_sleep_nightmares = false

                [blood_moon]
                enable_blood_moon = false

                [compatibility.modest_meals]
                stamina_consumed_on_sword_blocking = false
                """);

        assertTrue(EncantationConfigMigration.migrate(configPath));
        assertFalse(EncantationConfigMigration.migrate(configPath), "Second migration pass should be a no-op");

        try (CommentedFileConfig migrated = CommentedFileConfig.builder(configPath).build()) {
            migrated.load();

            assertEquals(false, migrated.get(List.of("atmosphere", "weather", "enable_daily_weather_cycle")));
            assertEquals(false, migrated.get(List.of("atmosphere", "weather", "snow_above_clouds")));
            assertEquals(false, migrated.get(List.of("atmosphere", "weather", "biome_colored_rain")));
            assertEquals(14, migrated.<Integer>get(List.of("atmosphere", "weather", "forecast_days")));
            assertEquals(2, migrated.<Integer>get(List.of("atmosphere", "weather", "forecast_permission_level")));

            assertEquals(11, migrated.<Integer>get(List.of("atmosphere", "weather", "weights", "clear_weight")));
            assertEquals(22, migrated.<Integer>get(List.of("atmosphere", "weather", "weights", "sunny_weight")));
            assertEquals(33, migrated.<Integer>get(List.of("atmosphere", "weather", "weights", "cloudy_weight")));
            assertEquals(44, migrated.<Integer>get(List.of("atmosphere", "weather", "weights", "rain_weight")));
            assertEquals(55, migrated.<Integer>get(List.of("atmosphere", "weather", "weights", "thunder_weight")));
            assertEquals(0.5D, migrated.<Double>get(List.of("atmosphere", "weather", "weights", "rain_after_rain_weight_multiplier")), 1e-9);
            assertEquals(2.5D, migrated.<Double>get(List.of("atmosphere", "weather", "weights", "thunder_after_rain_weight_multiplier")), 1e-9);

            assertEquals(false, migrated.get(List.of("atmosphere", "clouds", "gradient_clouds")));
            assertEquals(false, migrated.get(List.of("atmosphere", "clouds", "noise_clouds")));
            assertEquals(false, migrated.get(List.of("atmosphere", "clouds", "weather_cloud_coverage")));
            assertEquals("VANILLA", migrated.get(List.of("atmosphere", "clouds", "cloud_noise", "type")));
            assertEquals(42.0D, migrated.<Double>get(List.of("atmosphere", "clouds", "cloud_noise", "scale")), 1e-9);
            assertEquals(123456789, ((Number) migrated.get(List.of("atmosphere", "clouds", "cloud_noise", "seed"))).intValue());

            assertEquals(false, migrated.get(List.of("atmosphere", "sky", "real_celestial_stars")));
            assertEquals(35.6762D, migrated.<Double>get(List.of("atmosphere", "sky", "observer_latitude")), 1e-9);
            assertEquals(139.6503D, migrated.<Double>get(List.of("atmosphere", "sky", "observer_longitude")), 1e-9);
            assertEquals(false, migrated.get(List.of("atmosphere", "sky", "moon_phase_night_brightness")));
            assertEquals(false, migrated.get(List.of("atmosphere", "sky", "enable_blood_moon")));

            assertEquals(false, migrated.get(List.of("gameplay", "combat", "remove_shield_block_delay")));
            assertEquals(true, migrated.get(List.of("gameplay", "sleep", "prevent_beds_from_setting_respawn_point")));
            assertEquals(false, migrated.get(List.of("gameplay", "sleep", "enable_sleep_nightmares")));
            assertEquals(false, migrated.get(List.of("gameplay", "signs", "require_coal_to_edit_signs")));
            assertEquals(false, migrated.get(List.of("gameplay", "signs", "consume_coal_on_sign_edit")));
            assertEquals(false, migrated.get(List.of("compatibility", "modest_meals", "stamina_consumed_on_sword_blocking")));

            // Empty legacy top-level sections should be pruned.
            assertFalse(migrated.contains(List.of("weather")));
            assertFalse(migrated.contains(List.of("sky")));
            assertFalse(migrated.contains(List.of("blood_moon")));
            assertFalse(migrated.contains(List.of("combat")));
            assertFalse(migrated.contains(List.of("respawn")));
            assertFalse(migrated.contains(List.of("sleep")));
            assertFalse(migrated.contains(List.of("signs")));
        }
    }

    @Test
    void migrationDoesNotOverwriteAlreadyPresentNewKeys(@TempDir Path tempDir) throws Exception {
        Path configPath = tempDir.resolve("encantation-common.toml");
        Files.writeString(configPath, """
                [sky]
                observer_latitude = 10.0

                [atmosphere.sky]
                observer_latitude = 55.5
                """);

        assertTrue(EncantationConfigMigration.migrate(configPath));

        try (CommentedFileConfig migrated = CommentedFileConfig.builder(configPath).build()) {
            migrated.load();
            assertEquals(55.5D, migrated.<Double>get(List.of("atmosphere", "sky", "observer_latitude")), 1e-9);
            assertFalse(migrated.contains(List.of("sky")));
        }
    }
}
