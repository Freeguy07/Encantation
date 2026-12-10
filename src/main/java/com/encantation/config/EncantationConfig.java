package com.encantation.config;

import com.encantation.beacon.BeaconRangeMath;
import com.encantation.boat.BoatAirPhysics;
import com.encantation.boat.BoatJumpPhysics;
import com.encantation.compat.MiningSparksHelper;
import com.encantation.equipment.BrokenItemHelper;
import com.encantation.equipment.EquipmentHandlingHelper;
import com.encantation.fog.DimensionFogSettings;
import com.encantation.fog.FogCondition;
import com.encantation.fog.FogControlSettings;
import com.encantation.fog.FogMultiplier;
import com.encantation.fog.FogShapeMode;
import com.encantation.fog.TimeOfDayFogSettings;
import com.encantation.fog.WaterFogSettings;
import com.encantation.fog.WaterLightFogMath;
import com.encantation.fog.WaterLightFogSettings;
import com.encantation.gravity.EndGravityMath;
import com.encantation.rail.MinecartMomentumPhysics;
import com.encantation.rail.SplineCurve;
import com.encantation.soil.PersistentSoilHelper;
import com.encantation.spawning.SpawnAnimationMath;
import com.encantation.stealth.StealthMath;
import com.encantation.weather.CloudNoiseSettings;
import com.encantation.weather.CloudNoiseType;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.EnumMap;
import java.util.Map;

public final class EncantationConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue REMOVE_SHIELD_BLOCK_DELAY;
    public static final ModConfigSpec.BooleanValue NO_EXTRA_WEAPON_DURABILITY_LOSS;
    public static final ModConfigSpec.BooleanValue SHOVEL_EXTRA_KNOCKBACK;
    public static final ModConfigSpec.BooleanValue HOE_EXTRA_REACH;
    public static final ModConfigSpec.DoubleValue HOE_ADDITIONAL_REACH;
    public static final ModConfigSpec.BooleanValue PICKAXE_IGNORES_ARMOR;
    public static final ModConfigSpec.BooleanValue PREVENT_ITEM_LOSS_ON_BREAK;
    public static final ModConfigSpec.BooleanValue REQUIRE_COAL_TO_EDIT_SIGNS;
    public static final ModConfigSpec.BooleanValue CONSUME_COAL_ON_SIGN_EDIT;
    public static final ModConfigSpec.BooleanValue ENABLE_DAILY_WEATHER_CYCLE;
    public static final ModConfigSpec.IntValue WEATHER_CLEAR_WEIGHT;
    public static final ModConfigSpec.IntValue WEATHER_SUNNY_WEIGHT;
    public static final ModConfigSpec.IntValue WEATHER_CLOUDY_WEIGHT;
    public static final ModConfigSpec.IntValue WEATHER_RAIN_WEIGHT;
    public static final ModConfigSpec.IntValue WEATHER_THUNDER_WEIGHT;
    public static final ModConfigSpec.DoubleValue RAIN_AFTER_RAIN_WEIGHT_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue THUNDER_AFTER_RAIN_WEIGHT_MULTIPLIER;
    public static final ModConfigSpec.IntValue WEATHER_FORECAST_DAYS;
    public static final ModConfigSpec.IntValue WEATHER_FORECAST_PERMISSION_LEVEL;
    public static final ModConfigSpec.BooleanValue SNOW_ABOVE_CLOUDS;
    public static final ModConfigSpec.BooleanValue BIOME_COLORED_RAIN;
    public static final ModConfigSpec.BooleanValue GRADIENT_CLOUDS;
    public static final ModConfigSpec.BooleanValue NOISE_CLOUDS;
    public static final ModConfigSpec.BooleanValue WEATHER_CLOUD_COVERAGE;
    public static final ModConfigSpec.EnumValue<CloudNoiseType> CLOUD_NOISE_TYPE;
    public static final ModConfigSpec.DoubleValue CLOUD_NOISE_SCALE;
    public static final ModConfigSpec.DoubleValue CLOUD_NOISE_COVERAGE;
    public static final ModConfigSpec.IntValue CLOUD_NOISE_OCTAVES;
    public static final ModConfigSpec.DoubleValue CLOUD_NOISE_PERSISTENCE;
    public static final ModConfigSpec.DoubleValue CLOUD_NOISE_LACUNARITY;
    public static final ModConfigSpec.DoubleValue CLOUD_NOISE_STRETCH_X;
    public static final ModConfigSpec.DoubleValue CLOUD_NOISE_STRETCH_Z;
    public static final ModConfigSpec.DoubleValue CLOUD_NOISE_WARP;
    public static final ModConfigSpec.DoubleValue CLOUD_NOISE_MORPH_SPEED;
    public static final ModConfigSpec.LongValue CLOUD_NOISE_SEED;
    public static final ModConfigSpec.BooleanValue FOG_CONTROL_ENABLED;
    public static final ModConfigSpec.BooleanValue FOG_TERRAIN_ENABLED;
    public static final ModConfigSpec.DoubleValue FOG_TERRAIN_START_PERCENT;
    public static final ModConfigSpec.DoubleValue FOG_TERRAIN_END_PERCENT;
    public static final ModConfigSpec.EnumValue<FogShapeMode> FOG_TERRAIN_SHAPE;
    public static final ModConfigSpec.DoubleValue FOG_TERRAIN_HORIZON_BLEND_PERCENT;
    public static final ModConfigSpec.BooleanValue FOG_SCREEN_SPACE_HORIZON_ENABLED;
    public static final ModConfigSpec.BooleanValue FOG_DISTANT_WATER_OPACITY_ENABLED;
    public static final ModConfigSpec.DoubleValue FOG_DISTANT_WATER_FRESNEL_STRENGTH;
    public static final ModConfigSpec.BooleanValue FOG_WEATHER_MULTIPLIERS_ENABLED;
    public static final Map<FogCondition, ModConfigSpec.DoubleValue> FOG_CONDITION_START_MULTIPLIERS;
    public static final Map<FogCondition, ModConfigSpec.DoubleValue> FOG_CONDITION_END_MULTIPLIERS;
    public static final ModConfigSpec.BooleanValue FOG_TIME_OF_DAY_ENABLED;
    public static final ModConfigSpec.DoubleValue FOG_NIGHT_START_OFFSET_PERCENT;
    public static final ModConfigSpec.DoubleValue FOG_NIGHT_END_OFFSET_PERCENT;
    public static final ModConfigSpec.DoubleValue FOG_MORNING_MIST_SOFTNESS;
    public static final ModConfigSpec.BooleanValue FOG_WATER_ENABLED;
    public static final ModConfigSpec.DoubleValue FOG_WATER_START_BLOCKS;
    public static final ModConfigSpec.DoubleValue FOG_WATER_END_BLOCKS;
    public static final ModConfigSpec.DoubleValue FOG_WATER_CLOSER_BIOME_END_BLOCKS;
    public static final ModConfigSpec.EnumValue<FogShapeMode> FOG_WATER_SHAPE;
    public static final ModConfigSpec.BooleanValue FOG_WATER_LIGHT_ENABLED;
    public static final ModConfigSpec.DoubleValue FOG_WATER_LIGHT_BRIGHT_LEVEL;
    public static final ModConfigSpec.DoubleValue FOG_WATER_LIGHT_DARK_LEVEL;
    public static final ModConfigSpec.DoubleValue FOG_WATER_LIGHT_MAX_DESATURATION;
    public static final ModConfigSpec.DoubleValue FOG_WATER_LIGHT_MIN_BRIGHTNESS;
    public static final ModConfigSpec.DoubleValue FOG_WATER_LIGHT_MIN_DISTANCE_SCALE;
    public static final ModConfigSpec.BooleanValue FOG_NETHER_ENABLED;
    public static final ModConfigSpec.DoubleValue FOG_NETHER_START_PERCENT;
    public static final ModConfigSpec.DoubleValue FOG_NETHER_END_PERCENT;
    public static final ModConfigSpec.EnumValue<FogShapeMode> FOG_NETHER_SHAPE;
    public static final ModConfigSpec.BooleanValue FOG_END_ENABLED;
    public static final ModConfigSpec.DoubleValue FOG_END_START_PERCENT;
    public static final ModConfigSpec.DoubleValue FOG_END_END_PERCENT;
    public static final ModConfigSpec.EnumValue<FogShapeMode> FOG_END_SHAPE;
    public static final ModConfigSpec.BooleanValue FOG_END_REMOVE_BOSS_FOG;
    public static final ModConfigSpec.BooleanValue REAL_CELESTIAL_STARS;
    public static final ModConfigSpec.BooleanValue SMOOTH_CELESTIAL_TIME;
    public static final ModConfigSpec.BooleanValue HIDE_SKY_IN_CAVES;
    public static final ModConfigSpec.BooleanValue END_CELESTIAL_SKY;
    public static final ModConfigSpec.DoubleValue OBSERVER_LATITUDE;
    public static final ModConfigSpec.DoubleValue OBSERVER_LONGITUDE;
    public static final ModConfigSpec.BooleanValue MOON_PHASE_NIGHT_BRIGHTNESS;
    public static final ModConfigSpec.BooleanValue TWILIGHT_HORIZON_ENABLED;
    public static final ModConfigSpec.DoubleValue TWILIGHT_INTENSITY;
    public static final ModConfigSpec.BooleanValue TWILIGHT_ANTI_SOLAR_GLOW;
    public static final ModConfigSpec.BooleanValue TWILIGHT_CLOUD_FOG_TINTING;
    public static final ModConfigSpec.BooleanValue TWILIGHT_GOLDEN_HOUR_LIGHTMAP;
    public static final ModConfigSpec.BooleanValue PREVENT_BEDS_FROM_SETTING_RESPAWN_POINT;
    public static final ModConfigSpec.BooleanValue ENABLE_SLEEP_NIGHTMARES;
    public static final ModConfigSpec.BooleanValue ENABLE_BLOOD_MOON;
    public static final ModConfigSpec.BooleanValue PITCH_BLACK_CAVES;
    public static final ModConfigSpec.BooleanValue DARK_MAROON_NETHER_LIGHTING;
    public static final ModConfigSpec.BooleanValue PITCH_BLACK_END_LIGHTING;
    public static final ModConfigSpec.BooleanValue ENABLE_END_FLASHES;
    public static final ModConfigSpec.BooleanValue DAMAGE_REDUCES_OXYGEN;
    public static final ModConfigSpec.BooleanValue BOTTLE_RESTORES_OXYGEN_UNDERWATER;
    public static final ModConfigSpec.BooleanValue TURTLE_SCUTE_DROPS;
    public static final ModConfigSpec.BooleanValue TURTLE_SHELL_UPGRADE;
    public static final ModConfigSpec.BooleanValue COW_MILKING_COOLDOWN;
    public static final ModConfigSpec.BooleanValue MILK_NUTRITIONAL_VALUE;
    public static final ModConfigSpec.BooleanValue ANVIL_REWORK;
    public static final ModConfigSpec.BooleanValue END_LOW_GRAVITY;
    public static final ModConfigSpec.DoubleValue END_GRAVITY_MULTIPLIER;
    public static final ModConfigSpec.BooleanValue COMPACT_PLAYER_SPAWN_EXCLUSION;
    public static final ModConfigSpec.BooleanValue ENABLE_SPAWN_ANIMATIONS;
    public static final ModConfigSpec.IntValue SPAWN_ANIMATION_PLAYER_RANGE;
    public static final ModConfigSpec.BooleanValue SPAWN_ANIMATION_INVULNERABLE;
    public static final ModConfigSpec.BooleanValue REMOVE_GLOW_LICHEN;
    public static final ModConfigSpec.BooleanValue REMOVE_PHANTOMS;
    public static final ModConfigSpec.BooleanValue ENABLE_CROUCH_STEALTH;
    public static final ModConfigSpec.DoubleValue STEALTH_MOB_FOV_DEGREES;
    public static final ModConfigSpec.BooleanValue ENABLE_STEALTH_NOTICE_SOUND;
    public static final ModConfigSpec.BooleanValue ENABLE_SPLINE_RAILS;
    public static final ModConfigSpec.IntValue SPLINE_RAIL_MAX_LENGTH;
    public static final ModConfigSpec.BooleanValue ROTATE_CAMERA_ON_SPLINES;
    public static final ModConfigSpec.BooleanValue SHOW_RAIL_PLACEMENT_PREVIEW;
    public static final ModConfigSpec.IntValue SPLINE_RENDER_SUBDIVISIONS_PER_BLOCK;
    public static final ModConfigSpec.IntValue SPLINE_RENDER_MAX_SEGMENTS;
    public static final ModConfigSpec.BooleanValue ENABLE_MINECART_MOMENTUM_PHYSICS;
    public static final ModConfigSpec.BooleanValue ENABLE_MINECART_FRONT_IMPACT_DAMAGE;
    public static final ModConfigSpec.DoubleValue MINECART_SOUND_VOLUME_MULTIPLIER;
    public static final ModConfigSpec.BooleanValue ENABLE_BOAT_JUMPING;
    public static final ModConfigSpec.BooleanValue ENABLE_BOAT_AIRBORNE_TILT;
    public static final ModConfigSpec.BooleanValue ENABLE_BOAT_FALL_IMPACT_DAMAGE;
    public static final ModConfigSpec.BooleanValue EXPONENTIAL_BEACON_RANGE;
    public static final ModConfigSpec.BooleanValue PERSISTENT_SOIL;
    public static final ModConfigSpec.BooleanValue ADJACENT_WATER_HYDRATION_ONLY;
    public static final ModConfigSpec.BooleanValue MODEST_MEALS_STAMINA_ON_SWORD_BLOCKING;
    public static final ModConfigSpec.BooleanValue CAVERNS_AND_CHASMS_MINING_SPARKS;

    private static final boolean DEFAULT_ENABLE_DAILY_WEATHER_CYCLE = true;
    private static final int DEFAULT_WEATHER_CLEAR_WEIGHT = 50;
    private static final int DEFAULT_WEATHER_SUNNY_WEIGHT = 50;
    private static final int DEFAULT_WEATHER_CLOUDY_WEIGHT = 25;
    private static final int DEFAULT_WEATHER_RAIN_WEIGHT = 15;
    private static final int DEFAULT_WEATHER_THUNDER_WEIGHT = 5;
    private static final double DEFAULT_RAIN_AFTER_RAIN_WEIGHT_MULTIPLIER = 0.5D;
    private static final double DEFAULT_THUNDER_AFTER_RAIN_WEIGHT_MULTIPLIER = 3.0D;
    private static final int DEFAULT_WEATHER_FORECAST_DAYS = 7;
    private static final int DEFAULT_WEATHER_FORECAST_PERMISSION_LEVEL = 2;
    private static final boolean DEFAULT_SNOW_ABOVE_CLOUDS = true;
    private static final boolean DEFAULT_BIOME_COLORED_RAIN = true;
    private static final boolean DEFAULT_GRADIENT_CLOUDS = true;
    private static final boolean DEFAULT_NOISE_CLOUDS = true;
    private static final boolean DEFAULT_WEATHER_CLOUD_COVERAGE = true;
    private static final boolean DEFAULT_REAL_CELESTIAL_STARS = true;
    private static final boolean DEFAULT_SMOOTH_CELESTIAL_TIME = true;
    private static final boolean DEFAULT_HIDE_SKY_IN_CAVES = true;
    private static final boolean DEFAULT_END_CELESTIAL_SKY = true;
    private static final double DEFAULT_OBSERVER_LATITUDE = 49.9935D;
    private static final double DEFAULT_OBSERVER_LONGITUDE = 36.2304D;
    private static final boolean DEFAULT_MOON_PHASE_NIGHT_BRIGHTNESS = true;
    private static final boolean DEFAULT_TWILIGHT_HORIZON_ENABLED = true;
    private static final double DEFAULT_TWILIGHT_INTENSITY = 1.0D;
    private static final boolean DEFAULT_TWILIGHT_ANTI_SOLAR_GLOW = true;
    private static final boolean DEFAULT_TWILIGHT_CLOUD_FOG_TINTING = true;
    private static final boolean DEFAULT_TWILIGHT_GOLDEN_HOUR_LIGHTMAP = true;
    private static final boolean DEFAULT_PREVENT_BEDS_FROM_SETTING_RESPAWN_POINT = false;
    private static final boolean DEFAULT_ENABLE_SLEEP_NIGHTMARES = true;
    private static final boolean DEFAULT_ENABLE_BLOOD_MOON = true;
    private static final boolean DEFAULT_PITCH_BLACK_CAVES = true;
    private static final boolean DEFAULT_DARK_MAROON_NETHER_LIGHTING = true;
    private static final boolean DEFAULT_PITCH_BLACK_END_LIGHTING = true;
    private static final boolean DEFAULT_ENABLE_END_FLASHES = true;
    private static final boolean DEFAULT_DAMAGE_REDUCES_OXYGEN = true;
    private static final boolean DEFAULT_BOTTLE_RESTORES_OXYGEN_UNDERWATER = true;
    private static final boolean DEFAULT_TURTLE_SCUTE_DROPS = true;
    private static final boolean DEFAULT_TURTLE_SHELL_UPGRADE = true;
    private static final boolean DEFAULT_COW_MILKING_COOLDOWN = true;
    private static final boolean DEFAULT_MILK_NUTRITIONAL_VALUE = true;
    private static final boolean DEFAULT_ANVIL_REWORK = true;
    private static final boolean DEFAULT_COMPACT_PLAYER_SPAWN_EXCLUSION = true;
    private static final boolean DEFAULT_REMOVE_GLOW_LICHEN = true;
    private static final boolean DEFAULT_REMOVE_PHANTOMS = true;
    private static final boolean DEFAULT_SHOW_RAIL_PLACEMENT_PREVIEW = false;

    private static volatile Boolean serverSyncedRemoveShieldBlockDelay;
    private static volatile Boolean serverSyncedRequireCoalToEditSigns;
    private static volatile Boolean serverSyncedSnowAboveClouds;
    private static volatile Boolean serverSyncedModestMealsStamina;
    private static volatile Boolean serverSyncedRemoveGlowLichen;
    private static volatile Boolean serverSyncedRemovePhantoms;
    private static volatile Boolean serverSyncedTurtleScuteDrops;
    private static volatile Boolean serverSyncedTurtleShellUpgrade;
    private static volatile Boolean serverSyncedCowMilkingCooldown;
    private static volatile Boolean serverSyncedMilkNutritionalValue;
    private static volatile Boolean serverSyncedAnvilRework;
    private static volatile Boolean serverSyncedEndLowGravity;
    private static volatile Double serverSyncedEndGravityMultiplier;
    private static volatile Boolean serverSyncedSplineRailsEnabled;
    private static volatile Integer serverSyncedSplineRailMaxLength;
    private static volatile Boolean serverSyncedMinecartMomentumPhysicsEnabled;
    private static volatile Boolean serverSyncedBoatJumpingEnabled;
    private static volatile Boolean serverSyncedNoExtraWeaponDurabilityLoss;
    private static volatile Boolean serverSyncedShovelExtraKnockback;
    private static volatile Boolean serverSyncedHoeExtraReach;
    private static volatile Double serverSyncedHoeAdditionalReach;
    private static volatile Boolean serverSyncedPickaxeIgnoresArmor;
    private static volatile Boolean serverSyncedPreventItemLossOnBreak;
    private static volatile Boolean serverSyncedPersistentSoil;

    // Volatile primitive caches for hot-path local config toggles (refreshed on config load/reload).
    private static volatile boolean localCachesLoaded;
    private static volatile boolean cachedBiomeColoredRain = DEFAULT_BIOME_COLORED_RAIN;
    private static volatile boolean cachedSnowAboveClouds = DEFAULT_SNOW_ABOVE_CLOUDS;
    private static volatile boolean cachedSmoothCelestialTime = DEFAULT_SMOOTH_CELESTIAL_TIME;
    private static volatile boolean cachedHideSkyInCaves = DEFAULT_HIDE_SKY_IN_CAVES;
    private static volatile boolean cachedDamageReducesOxygen = DEFAULT_DAMAGE_REDUCES_OXYGEN;
    private static volatile boolean cachedBottleRestoresOxygen = DEFAULT_BOTTLE_RESTORES_OXYGEN_UNDERWATER;
    private static volatile boolean cachedTurtleScuteDrops = DEFAULT_TURTLE_SCUTE_DROPS;
    private static volatile boolean cachedTurtleShellUpgrade = DEFAULT_TURTLE_SHELL_UPGRADE;
    private static volatile boolean cachedCowMilkingCooldown = DEFAULT_COW_MILKING_COOLDOWN;
    private static volatile boolean cachedMilkNutritionalValue = DEFAULT_MILK_NUTRITIONAL_VALUE;
    private static volatile boolean cachedAnvilRework = DEFAULT_ANVIL_REWORK;
    private static volatile boolean cachedEndLowGravity = EndGravityMath.DEFAULT_ENABLED;
    private static volatile double cachedEndGravityMultiplier = EndGravityMath.DEFAULT_GRAVITY_MULTIPLIER;
    private static volatile double cachedLocalEffectiveEndGravity = EndGravityMath.DEFAULT_GRAVITY_MULTIPLIER;
    private static volatile double cachedClientEffectiveEndGravity = EndGravityMath.DEFAULT_GRAVITY_MULTIPLIER;
    private static volatile boolean cachedRemoveGlowLichen = DEFAULT_REMOVE_GLOW_LICHEN;
    private static volatile boolean cachedRemovePhantoms = DEFAULT_REMOVE_PHANTOMS;
    private static volatile boolean cachedCrouchStealth = StealthMath.DEFAULT_ENABLED;
    private static volatile double cachedStealthCosHalfFov = StealthMath.cosHalfFov(StealthMath.DEFAULT_FOV_DEGREES);
    private static volatile boolean cachedStealthNoticeSound = StealthMath.DEFAULT_NOTICE_SOUND_ENABLED;
    private static volatile boolean cachedSplineRailsEnabled = SplineCurve.DEFAULT_ENABLED;
    private static volatile int cachedSplineRailMaxLength = SplineCurve.DEFAULT_MAX_LENGTH;
    private static volatile boolean cachedRotateCameraOnSplines = SplineCurve.DEFAULT_ROTATE_CAMERA;
    private static volatile boolean cachedShowRailPlacementPreview = DEFAULT_SHOW_RAIL_PLACEMENT_PREVIEW;
    private static volatile int cachedSplineRenderSubdivisionsPerBlock = SplineCurve.DEFAULT_RENDER_SUBDIVISIONS_PER_BLOCK;
    private static volatile int cachedSplineRenderMaxSegments = SplineCurve.DEFAULT_RENDER_MAX_SEGMENTS;
    private static volatile boolean cachedMinecartMomentumPhysicsEnabled = MinecartMomentumPhysics.DEFAULT_ENABLED;
    private static volatile boolean cachedMinecartFrontImpactDamageEnabled = MinecartMomentumPhysics.DEFAULT_FRONT_IMPACT_DAMAGE_ENABLED;
    private static volatile double cachedMinecartSoundVolumeMultiplier = MinecartMomentumPhysics.DEFAULT_MINECART_SOUND_VOLUME_MULTIPLIER;
    private static volatile boolean cachedBoatJumpingEnabled = BoatJumpPhysics.DEFAULT_ENABLED;
    private static volatile boolean cachedBoatAirborneTiltEnabled = BoatAirPhysics.DEFAULT_AIRBORNE_TILT_ENABLED;
    private static volatile boolean cachedBoatFallImpactDamageEnabled = BoatAirPhysics.DEFAULT_FALL_IMPACT_DAMAGE_ENABLED;
    private static volatile boolean cachedExponentialBeaconRange = BeaconRangeMath.DEFAULT_ENABLED;
    private static volatile boolean cachedPersistentSoil = PersistentSoilHelper.DEFAULT_ENABLED;
    private static volatile boolean cachedAdjacentWaterHydrationOnly = PersistentSoilHelper.DEFAULT_ADJACENT_WATER_HYDRATION_ONLY;
    private static volatile boolean cachedNoExtraWeaponDurabilityLoss = EquipmentHandlingHelper.DEFAULT_NO_EXTRA_WEAPON_DURABILITY_LOSS;
    private static volatile boolean cachedShovelExtraKnockback = EquipmentHandlingHelper.DEFAULT_SHOVEL_EXTRA_KNOCKBACK;
    private static volatile boolean cachedHoeExtraReach = EquipmentHandlingHelper.DEFAULT_HOE_EXTRA_REACH;
    private static volatile double cachedHoeAdditionalReach = EquipmentHandlingHelper.DEFAULT_HOE_ADDITIONAL_REACH;
    private static volatile boolean cachedPickaxeIgnoresArmor = EquipmentHandlingHelper.DEFAULT_PICKAXE_IGNORES_ARMOR;
    private static volatile boolean cachedPreventItemLossOnBreak = BrokenItemHelper.DEFAULT_PREVENT_ITEM_LOSS_ON_BREAK;
    private static volatile boolean cachedModestMealsStamina = true;
    private static volatile boolean cachedCavernsAndChasmsMiningSparks = MiningSparksHelper.DEFAULT_ENABLED;
    private static volatile boolean cachedSpawnAnimationsEnabled = SpawnAnimationMath.DEFAULT_ENABLED;
    private static volatile int cachedSpawnAnimationPlayerRange = SpawnAnimationMath.DEFAULT_PLAYER_RANGE;
    private static volatile boolean cachedSpawnAnimationInvulnerable = SpawnAnimationMath.DEFAULT_INVULNERABLE;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();

        builder.comment("Atmosphere, weather, clouds, sky, and lunar settings").push("atmosphere");

        builder.comment("Weather cycle, precipitation, and forecast settings").push("weather");

        ENABLE_DAILY_WEATHER_CYCLE = builder
                .comment("Master toggle. If true, replaces vanilla random weather with a day-by-day weather cycle (time 0 to 24000) and prevents sleeping from resetting weather.")
                .define("enable_daily_weather_cycle", DEFAULT_ENABLE_DAILY_WEATHER_CYCLE);

        SNOW_ABOVE_CLOUDS = builder
                .comment("Master toggle for height-based weather. If true, rain cuts off and fades out at the cloud layer height and is replaced by snow up to the world build height limit during rain and thunder.")
                .define("snow_above_clouds", DEFAULT_SNOW_ABOVE_CLOUDS);

        BIOME_COLORED_RAIN = builder
                .comment("Master toggle. If true, falling rain and rain splash particles match the local biome's water color.")
                .define("biome_colored_rain", DEFAULT_BIOME_COLORED_RAIN);

        WEATHER_FORECAST_DAYS = builder
                .comment("Number of upcoming days displayed by /weather forecast.")
                .defineInRange("forecast_days", DEFAULT_WEATHER_FORECAST_DAYS, 1, 30);

        WEATHER_FORECAST_PERMISSION_LEVEL = builder
                .comment("Minimum permission level required to run /weather forecast (0 = all players, 2 = operators).")
                .defineInRange("forecast_permission_level", DEFAULT_WEATHER_FORECAST_PERMISSION_LEVEL, 0, 4);

        builder.comment("Daily weather type probability weights and consecutive-day multipliers").push("weights");

        WEATHER_CLEAR_WEIGHT = builder
                .comment("Relative weight for Clear weather (weights do not need to sum to 100).")
                .defineInRange("clear_weight", DEFAULT_WEATHER_CLEAR_WEIGHT, 0, 10000);

        WEATHER_SUNNY_WEIGHT = builder
                .comment("Relative weight for Sunny weather (cloudless sky, no rain; weights do not need to sum to 100).")
                .defineInRange("sunny_weight", DEFAULT_WEATHER_SUNNY_WEIGHT, 0, 10000);

        WEATHER_CLOUDY_WEIGHT = builder
                .comment("Relative weight for Cloudy weather (rain-level cloud coverage without rain; weights do not need to sum to 100).")
                .defineInRange("cloudy_weight", DEFAULT_WEATHER_CLOUDY_WEIGHT, 0, 10000);

        WEATHER_RAIN_WEIGHT = builder
                .comment("Relative weight for Rain weather (weights do not need to sum to 100).")
                .defineInRange("rain_weight", DEFAULT_WEATHER_RAIN_WEIGHT, 0, 10000);

        WEATHER_THUNDER_WEIGHT = builder
                .comment("Relative weight for Thunder weather (weights do not need to sum to 100). Thunder is always 0 weight if the previous day was Thunder.")
                .defineInRange("thunder_weight", DEFAULT_WEATHER_THUNDER_WEIGHT, 0, 10000);

        RAIN_AFTER_RAIN_WEIGHT_MULTIPLIER = builder
                .comment("Multiplier applied to rain_weight when the previous day was Rain (e.g. 0.5 reduces consecutive rain weight by 50%).")
                .defineInRange("rain_after_rain_weight_multiplier", DEFAULT_RAIN_AFTER_RAIN_WEIGHT_MULTIPLIER, 0.0D, 100.0D);

        THUNDER_AFTER_RAIN_WEIGHT_MULTIPLIER = builder
                .comment("Multiplier applied to thunder_weight when the previous day was Rain (e.g. 3.0 turns 50/15/5 weights into 50/7.5/15 with default rain_after_rain_weight_multiplier).")
                .defineInRange("thunder_after_rain_weight_multiplier", DEFAULT_THUNDER_AFTER_RAIN_WEIGHT_MULTIPLIER, 0.0D, 100.0D);

        builder.pop();
        builder.pop();

        builder.comment("Cloud rendering and procedural cloud generation settings").push("clouds");

        GRADIENT_CLOUDS = builder
                .comment("Master toggle. If true, replaces vanilla clouds with taller volumetric clouds featuring a camera-relative vertical alpha gradient, sky/fog blending, and smooth horizon fade-out.")
                .define("gradient_clouds", DEFAULT_GRADIENT_CLOUDS);

        NOISE_CLOUDS = builder
                .comment("Master toggle. If true, generates blocky clouds procedurally from infinite 3D noise instead of clouds.png (works with both Gradient Clouds and vanilla-style blocky clouds). Edit live in-game via Atmosphere -> Clouds -> Cloud Noise or press K.")
                .define("noise_clouds", DEFAULT_NOISE_CLOUDS);

        WEATHER_CLOUD_COVERAGE = builder
                .comment("If true, dynamically adjusts cloud coverage based on current Overworld weather (Sunny 0.0, Clear 0.25, Cloudy 0.5, Rain 0.5, Thunder 1.0).")
                .define("weather_cloud_coverage", DEFAULT_WEATHER_CLOUD_COVERAGE);

        builder.comment("Procedural blocky cloud noise settings (opens the live Cloud Noise Editor in-game)").push("cloud_noise");

        CLOUD_NOISE_TYPE = builder
                .comment("Noise algorithm used to generate cloud formations: VANILLA (square, edgy, noisy) or REALISTIC (smooth, big).")
                .defineEnum("type", CloudNoiseSettings.DEFAULT.type());

        CLOUD_NOISE_SCALE = builder
                .comment("Size of cloud formations in cloud cells (each cell is 12x12 blocks).")
                .defineInRange("scale", CloudNoiseSettings.DEFAULT_SCALE, CloudNoiseSettings.MIN_SCALE, CloudNoiseSettings.MAX_SCALE);

        CLOUD_NOISE_COVERAGE = builder
                .comment("Manual cloud coverage level when weather_cloud_coverage is disabled (0.0 = clear sky, 0.25 = default clear, 1.0 = heavy overcast, 2.0 = solid sky).")
                .defineInRange("coverage", CloudNoiseSettings.DEFAULT_COVERAGE, CloudNoiseSettings.MIN_COVERAGE, CloudNoiseSettings.MAX_COVERAGE);

        CLOUD_NOISE_OCTAVES = builder
                .comment("Number of fractal noise detail octaves.")
                .defineInRange("octaves", CloudNoiseSettings.DEFAULT_OCTAVES, CloudNoiseSettings.MIN_OCTAVES, CloudNoiseSettings.MAX_OCTAVES);

        CLOUD_NOISE_PERSISTENCE = builder
                .comment("Amplitude multiplier per octave (higher values add rougher blocky edge detail).")
                .defineInRange("persistence", CloudNoiseSettings.DEFAULT_PERSISTENCE, CloudNoiseSettings.MIN_PERSISTENCE, CloudNoiseSettings.MAX_PERSISTENCE);

        CLOUD_NOISE_LACUNARITY = builder
                .comment("Frequency multiplier per octave.")
                .defineInRange("lacunarity", CloudNoiseSettings.DEFAULT_LACUNARITY, CloudNoiseSettings.MIN_LACUNARITY, CloudNoiseSettings.MAX_LACUNARITY);

        CLOUD_NOISE_STRETCH_X = builder
                .comment("Horizontal stretch along the East-West (X) axis.")
                .defineInRange("stretch_x", CloudNoiseSettings.DEFAULT_STRETCH_X, CloudNoiseSettings.MIN_STRETCH, CloudNoiseSettings.MAX_STRETCH);

        CLOUD_NOISE_STRETCH_Z = builder
                .comment("Horizontal stretch along the North-South (Z) axis.")
                .defineInRange("stretch_z", CloudNoiseSettings.DEFAULT_STRETCH_Z, CloudNoiseSettings.MIN_STRETCH, CloudNoiseSettings.MAX_STRETCH);

        CLOUD_NOISE_WARP = builder
                .comment("Domain warp strength for twisting/swirling organic cloud fronts.")
                .defineInRange("warp", CloudNoiseSettings.DEFAULT_WARP, CloudNoiseSettings.MIN_WARP, CloudNoiseSettings.MAX_WARP);

        CLOUD_NOISE_MORPH_SPEED = builder
                .comment("Speed at which cloud shapes evolve over time (0.0 = static drifting shapes).")
                .defineInRange("morph_speed", CloudNoiseSettings.DEFAULT_MORPH_SPEED, CloudNoiseSettings.MIN_MORPH_SPEED, CloudNoiseSettings.MAX_MORPH_SPEED);

        CLOUD_NOISE_SEED = builder
                .comment("Seed controlling the procedural cloud layout.")
                .defineInRange("seed", CloudNoiseSettings.DEFAULT_SEED, Long.MIN_VALUE, Long.MAX_VALUE);

        builder.pop();
        builder.pop();

        builder.comment("Authoritative fog distance, shape, and weather multiplier overrides (opens the live Fog Control Editor in-game)").push("fog");

        FOG_CONTROL_ENABLED = builder
                .comment("Master toggle. If true, Encantation overrides fog start/end distances and shapes after vanilla and other mods (leaving fog colors intact).")
                .define("enable_fog_control", FogControlSettings.DEFAULT_ENABLED);

        FOG_TERRAIN_ENABLED = builder
                .comment("If true, overrides Overworld and custom dimension terrain fog distances.")
                .define("terrain_enabled", FogControlSettings.DEFAULT_TERRAIN_ENABLED);

        FOG_TERRAIN_START_PERCENT = builder
                .comment("Terrain fog start distance as a percentage of render distance in Clear weather (default 55%).")
                .defineInRange("terrain_start_percent", FogControlSettings.DEFAULT_TERRAIN_START_PERCENT, FogControlSettings.MIN_START_PERCENT, FogControlSettings.MAX_START_PERCENT);

        FOG_TERRAIN_END_PERCENT = builder
                .comment("Terrain fog end distance as a percentage of render distance in Clear weather (default 100%).")
                .defineInRange("terrain_end_percent", FogControlSettings.DEFAULT_TERRAIN_END_PERCENT, FogControlSettings.MIN_END_PERCENT, FogControlSettings.MAX_END_PERCENT);

        FOG_TERRAIN_SHAPE = builder
                .comment("Terrain fog geometry shape: SPHERE (default) or CYLINDER.")
                .defineEnum("terrain_shape", FogControlSettings.DEFAULT_TERRAIN_SHAPE);

        FOG_TERRAIN_HORIZON_BLEND_PERCENT = builder
                .comment("Percentage (0 to 100, default 50) to blend final terrain fog color — including modded biome fog colors — into the horizon sky color.")
                .defineInRange(
                        "terrain_horizon_blend_percent",
                        FogControlSettings.DEFAULT_HORIZON_BLEND_PERCENT,
                        FogControlSettings.MIN_HORIZON_BLEND_PERCENT,
                        FogControlSettings.MAX_HORIZON_BLEND_PERCENT
                );

        FOG_SCREEN_SPACE_HORIZON_ENABLED = builder
                .comment("If true, renders an Overworld open-air screen-space depth fog post-pass so distant terrain, oceans, and entities dissolve per-pixel into the multi-color sunrise, sunset, and twilight horizon (automatically falls back under Fabulous graphics or shaderpacks).")
                .define("screen_space_horizon_fog", FogControlSettings.DEFAULT_SCREEN_SPACE_HORIZON_FOG_ENABLED);

        FOG_DISTANT_WATER_OPACITY_ENABLED = builder
                .comment("If true (when screen_space_horizon_fog is active), smoothly fades underwater terrain and kelp into opaque deep water along the active terrain fog curve (FogStart..FogEnd) so distant ocean cutoffs hide naturally.")
                .define("distant_water_opacity", FogControlSettings.DEFAULT_DISTANT_WATER_OPACITY_ENABLED);

        FOG_DISTANT_WATER_FRESNEL_STRENGTH = builder
                .comment("Restrained grazing-angle sky reflection strength on opaque distant water (0.0 = matte vanilla-style opaque water, 1.0 = full atmospheric sky sheen, default 0.50).")
                .defineInRange(
                        "distant_water_sky_sheen",
                        FogControlSettings.DEFAULT_DISTANT_WATER_FRESNEL_STRENGTH,
                        FogControlSettings.MIN_DISTANT_WATER_FRESNEL_STRENGTH,
                        FogControlSettings.MAX_DISTANT_WATER_FRESNEL_STRENGTH
                );

        builder.comment("Weather and atmospheric condition multipliers applied to terrain fog start/end distances").push("weather_multipliers");

        FOG_WEATHER_MULTIPLIERS_ENABLED = builder
                .comment("If true, applies smooth condition-based fog start/end multipliers on top of terrain fog distances.")
                .define("enabled", FogControlSettings.DEFAULT_WEATHER_MULTIPLIERS_ENABLED);

        EnumMap<FogCondition, ModConfigSpec.DoubleValue> startMultipliers = new EnumMap<>(FogCondition.class);
        EnumMap<FogCondition, ModConfigSpec.DoubleValue> endMultipliers = new EnumMap<>(FogCondition.class);
        for (FogCondition condition : FogCondition.values()) {
            FogMultiplier defaults = condition.defaultMultiplier();
            startMultipliers.put(
                    condition,
                    builder.comment("Fog start distance multiplier during " + condition.configKey() + " conditions.")
                            .defineInRange(condition.startConfigKey(), defaults.start(), FogMultiplier.MIN, FogMultiplier.MAX)
            );
            endMultipliers.put(
                    condition,
                    builder.comment("Fog end distance multiplier during " + condition.configKey() + " conditions.")
                            .defineInRange(condition.endConfigKey(), defaults.end(), FogMultiplier.MIN, FogMultiplier.MAX)
            );
        }
        FOG_CONDITION_START_MULTIPLIERS = java.util.Collections.unmodifiableMap(startMultipliers);
        FOG_CONDITION_END_MULTIPLIERS = java.util.Collections.unmodifiableMap(endMultipliers);

        builder.pop();

        builder.comment("Time-of-day additive percentage-point shifts applied to terrain fog regardless of weather").push("time_of_day");

        FOG_TIME_OF_DAY_ENABLED = builder
                .comment("If true, shifts Overworld terrain fog closer at night (fading out smoothly from sunrise tick 0 to mid-morning).")
                .define("enabled", FogControlSettings.DEFAULT_TIME_OF_DAY_FOG_ENABLED);

        FOG_NIGHT_START_OFFSET_PERCENT = builder
                .comment("Percentage-point shift applied to terrain fog start at night regardless of weather (default -50.0%, clamped at 0% minimum).")
                .defineInRange("night_start_offset_percent", FogControlSettings.DEFAULT_NIGHT_START_OFFSET_PERCENT, FogControlSettings.MIN_TIME_OFFSET_PERCENT, FogControlSettings.MAX_TIME_OFFSET_PERCENT);

        FOG_NIGHT_END_OFFSET_PERCENT = builder
                .comment("Percentage-point shift applied to terrain fog end at night regardless of weather (default 0.0%).")
                .defineInRange("night_end_offset_percent", FogControlSettings.DEFAULT_NIGHT_END_OFFSET_PERCENT, FogControlSettings.MIN_TIME_OFFSET_PERCENT, FogControlSettings.MAX_TIME_OFFSET_PERCENT);

        FOG_MORNING_MIST_SOFTNESS = builder
                .comment("Softness (0.0 to 1.0, default 0.65) used to gently diffuse directional sunrise hues into pastel warm-gold and pale blue-lavender morning mist during dense early-morning fog.")
                .defineInRange(
                        "morning_mist_softness",
                        TimeOfDayFogSettings.DEFAULT_MORNING_MIST_SOFTNESS,
                        TimeOfDayFogSettings.MIN_MORNING_MIST_SOFTNESS,
                        TimeOfDayFogSettings.MAX_MORNING_MIST_SOFTNESS
                );

        builder.pop();

        builder.comment("Underwater fog override settings").push("water");

        FOG_WATER_ENABLED = builder
                .comment("If true, overrides underwater fog distances.")
                .define("enabled", FogControlSettings.DEFAULT_WATER_ENABLED);

        FOG_WATER_START_BLOCKS = builder
                .comment("Underwater fog start distance in blocks (vanilla is -8.0).")
                .defineInRange("start_blocks", FogControlSettings.DEFAULT_WATER_START_BLOCKS, FogControlSettings.MIN_WATER_START_BLOCKS, FogControlSettings.MAX_WATER_START_BLOCKS);

        FOG_WATER_END_BLOCKS = builder
                .comment("Maximum underwater fog end distance in blocks for normal biomes (default 50.0; vanilla is 96.0).")
                .defineInRange("end_blocks", FogControlSettings.DEFAULT_WATER_END_BLOCKS, FogControlSettings.MIN_WATER_END_BLOCKS, FogControlSettings.MAX_WATER_END_BLOCKS);

        FOG_WATER_CLOSER_BIOME_END_BLOCKS = builder
                .comment("Maximum underwater fog end distance in blocks for biomes tagged minecraft:has_closer_water_fog, such as swamps (default 30.0; vanilla is 81.6).")
                .defineInRange("closer_biome_end_blocks", FogControlSettings.DEFAULT_WATER_CLOSER_BIOME_END_BLOCKS, FogControlSettings.MIN_WATER_END_BLOCKS, FogControlSettings.MAX_WATER_END_BLOCKS);

        FOG_WATER_SHAPE = builder
                .comment("Underwater fog geometry shape: SPHERE (default) or CYLINDER.")
                .defineEnum("shape", FogControlSettings.DEFAULT_WATER_SHAPE);

        FOG_WATER_LIGHT_ENABLED = builder
                .comment("If true, gradually desaturates, darkens, and pulls underwater fog closer as the effective light level drops (combining time/weather/moon-adjusted sky light and block light).")
                .define("light_fog_enabled", WaterLightFogMath.DEFAULT_ENABLED);

        FOG_WATER_LIGHT_BRIGHT_LEVEL = builder
                .comment("Effective light level at or above which underwater fog keeps its full vibrant biome color and full distance (default 14.0, matching sunlit surface water).")
                .defineInRange("light_bright_level", WaterLightFogMath.DEFAULT_BRIGHT_LIGHT_LEVEL, WaterLightFogMath.MIN_BRIGHT_LIGHT_LEVEL, WaterLightFogMath.MAX_BRIGHT_LIGHT_LEVEL);

        FOG_WATER_LIGHT_DARK_LEVEL = builder
                .comment("Effective light level at or below which underwater fog reaches maximum desaturation, minimum brightness, and minimum distance scale (default 0.0).")
                .defineInRange("light_dark_level", WaterLightFogMath.DEFAULT_DARK_LIGHT_LEVEL, WaterLightFogMath.MIN_DARK_LIGHT_LEVEL, WaterLightFogMath.MAX_DARK_LIGHT_LEVEL);

        FOG_WATER_LIGHT_MAX_DESATURATION = builder
                .comment("Maximum desaturation applied to underwater fog in complete darkness (0.0 = unchanged, 1.0 = grayscale, default 0.25).")
                .defineInRange("light_max_desaturation", WaterLightFogMath.DEFAULT_MAX_DESATURATION, 0.0D, 1.0D);

        FOG_WATER_LIGHT_MIN_BRIGHTNESS = builder
                .comment("Minimum brightness multiplier applied to underwater fog in complete darkness (0.0 = pitch black, 1.0 = unchanged, default 0.12).")
                .defineInRange("light_min_brightness", WaterLightFogMath.DEFAULT_MIN_BRIGHTNESS, 0.0D, 1.0D);

        FOG_WATER_LIGHT_MIN_DISTANCE_SCALE = builder
                .comment("Minimum underwater fog distance multiplier in complete darkness (0.10 = 10% of bright-water distance, 1.0 = unchanged, default 0.40).")
                .defineInRange("light_min_distance_scale", WaterLightFogMath.DEFAULT_MIN_DISTANCE_SCALE, WaterLightFogMath.MIN_DISTANCE_SCALE, WaterLightFogMath.MAX_DISTANCE_SCALE);

        builder.pop();

        builder.comment("Nether fog override settings").push("nether");

        FOG_NETHER_ENABLED = builder
                .comment("If true, overrides Nether fog distances.")
                .define("enabled", FogControlSettings.DEFAULT_NETHER_ENABLED);

        FOG_NETHER_START_PERCENT = builder
                .comment("Nether fog start distance as a percentage of render distance (default 5%).")
                .defineInRange("start_percent", FogControlSettings.DEFAULT_NETHER_START_PERCENT, FogControlSettings.MIN_START_PERCENT, FogControlSettings.MAX_START_PERCENT);

        FOG_NETHER_END_PERCENT = builder
                .comment("Nether fog end distance as a percentage of render distance (default 80%).")
                .defineInRange("end_percent", FogControlSettings.DEFAULT_NETHER_END_PERCENT, FogControlSettings.MIN_END_PERCENT, FogControlSettings.MAX_END_PERCENT);

        FOG_NETHER_SHAPE = builder
                .comment("Nether fog geometry shape: SPHERE (default) or CYLINDER.")
                .defineEnum("shape", FogControlSettings.DEFAULT_NETHER_SHAPE);

        builder.pop();

        builder.comment("The End fog override settings").push("end");

        FOG_END_ENABLED = builder
                .comment("If true, overrides The End fog distances.")
                .define("enabled", FogControlSettings.DEFAULT_END_ENABLED);

        FOG_END_START_PERCENT = builder
                .comment("The End fog start distance as a percentage of render distance (default 35%).")
                .defineInRange("start_percent", FogControlSettings.DEFAULT_END_START_PERCENT, FogControlSettings.MIN_START_PERCENT, FogControlSettings.MAX_START_PERCENT);

        FOG_END_END_PERCENT = builder
                .comment("The End fog end distance as a percentage of render distance (default 100%).")
                .defineInRange("end_percent", FogControlSettings.DEFAULT_END_END_PERCENT, FogControlSettings.MIN_END_PERCENT, FogControlSettings.MAX_END_PERCENT);

        FOG_END_SHAPE = builder
                .comment("The End fog geometry shape: SPHERE (default) or CYLINDER.")
                .defineEnum("shape", FogControlSettings.DEFAULT_END_SHAPE);

        FOG_END_REMOVE_BOSS_FOG = builder
                .comment("If true, removes vanilla's forced Ender Dragon boss fog around the central End island so the End celestial dome and normal End fog remain unobstructed.")
                .define("remove_boss_fog", FogControlSettings.DEFAULT_END_REMOVE_BOSS_FOG);

        builder.pop();
        builder.pop();

        builder.comment("Celestial sphere, night brightness, and lunar event settings").push("sky");

        REAL_CELESTIAL_STARS = builder
                .comment("If true, replaces vanilla random stars with real stars from the Yale Bright Star Catalog (BSC5), each rendered as an individual shimmering square.")
                .define("real_celestial_stars", DEFAULT_REAL_CELESTIAL_STARS);

        SMOOTH_CELESTIAL_TIME = builder
                .comment("If true, smoothly interpolates Overworld sun, moon, star, twilight, cloud, and horizon-fog movement every frame instead of stepping at 20 Hz, while staying frozen when doDaylightCycle is disabled.")
                .define("smooth_celestial_time", DEFAULT_SMOOTH_CELESTIAL_TIME);

        HIDE_SKY_IN_CAVES = builder
                .comment("If true, smoothly fades out and skips rendering the Overworld sky, sun, moon, stars, and clouds when enclosed underground, while keeping open ravines, crevasses, cave mouths, dense forests, and glass-windowed rooms visible.")
                .define("hide_sky_in_caves", DEFAULT_HIDE_SKY_IN_CAVES);

        END_CELESTIAL_SKY = builder
                .comment("If true, replaces The End's vanilla skybox with an inverted, counter-rotating purple/pink/blue celestial dome where End flashes originate from exploding stars.")
                .define("end_celestial_sky", DEFAULT_END_CELESTIAL_SKY);

        OBSERVER_LATITUDE = builder
                .comment("Observer latitude in degrees (-90 = South Pole, 0 = Equator, +90 = North Pole). Controls the tilt of the celestial sphere and pole star altitude. Defaults to Kharkiv, Ukraine (49.9935).")
                .defineInRange("observer_latitude", DEFAULT_OBSERVER_LATITUDE, -90.0D, 90.0D);

        OBSERVER_LONGITUDE = builder
                .comment("Observer longitude in degrees (-180 West to +180 East). Rotates the celestial sphere to match your longitudinal sky. Defaults to Kharkiv, Ukraine (36.2304).")
                .defineInRange("observer_longitude", DEFAULT_OBSERVER_LONGITUDE, -180.0D, 180.0D);

        MOON_PHASE_NIGHT_BRIGHTNESS = builder
                .comment("If true, Overworld night brightness depends on the moon phase (0.50 on full moons down to 0.00 on new moons) and sky-lit night lighting has a cool blue moonlight tint while caves stay neutral.")
                .define("moon_phase_night_brightness", DEFAULT_MOON_PHASE_NIGHT_BRIGHTNESS);

        ENABLE_BLOOD_MOON = builder
                .comment("If true, every full moon (excluding day 0) has a 50% chance to trigger a Blood Moon with red night lighting, blocked sleep, and doubled hostile mob spawns.")
                .define("enable_blood_moon", DEFAULT_ENABLE_BLOOD_MOON);

        builder.comment("Overworld sunrise, sunset, horizon twilight shader, and cross-system atmospheric cohesion settings").push("twilight");

        TWILIGHT_HORIZON_ENABLED = builder
                .comment("Master toggle. If true, replaces vanilla's flat sunrise/sunset triangle fan with a smooth full-dome atmospheric gradient shader featuring distinct dawn/dusk palettes, lingering afterglow, and soft solar scattering.")
                .define("twilight_horizon_enabled", DEFAULT_TWILIGHT_HORIZON_ENABLED);

        TWILIGHT_INTENSITY = builder
                .comment("Multiplier for sunrise/sunset glow saturation, horizon drama, and scattering intensity (0.0 to 2.0, default 1.0).")
                .defineInRange("twilight_intensity", DEFAULT_TWILIGHT_INTENSITY, 0.0D, 2.0D);

        TWILIGHT_ANTI_SOLAR_GLOW = builder
                .comment("If true, renders Earth's shadow band and the muted rose-violet Belt of Venus arch rising along the horizon opposite the sun during twilight.")
                .define("twilight_anti_solar_glow", DEFAULT_TWILIGHT_ANTI_SOLAR_GLOW);

        TWILIGHT_CLOUD_FOG_TINTING = builder
                .comment("If true, tints volumetric clouds (warm golden/crimson undersides sunward, cool violet-indigo anti-solar) and aligns directional horizon terrain fog with the twilight sky dome.")
                .define("twilight_cloud_fog_tinting", DEFAULT_TWILIGHT_CLOUD_FOG_TINTING);

        TWILIGHT_GOLDEN_HOUR_LIGHTMAP = builder
                .comment("If true, adds a restrained warm-amber sky-light bias during low-sun golden hour while keeping pitch-black caves and darker night lighting intact.")
                .define("twilight_golden_hour_lightmap", DEFAULT_TWILIGHT_GOLDEN_HOUR_LIGHTMAP);

        builder.pop();

        builder.pop();

        builder.comment("Dimension lighting overhaul and End Flash settings").push("lighting");

        PITCH_BLACK_CAVES = builder
                .comment("If true, removes vanilla's ambient lightmap floor in Overworld caves so zero-light caves are truly pitch black (while preserving Night Vision and moonlit surfaces).")
                .define("pitch_black_caves", DEFAULT_PITCH_BLACK_CAVES);

        DARK_MAROON_NETHER_LIGHTING = builder
                .comment("If true, makes Nether lighting darker with a deep maroon tint while keeping lava, glowstone, and torches bright.")
                .define("dark_maroon_nether_lighting", DEFAULT_DARK_MAROON_NETHER_LIGHTING);

        PITCH_BLACK_END_LIGHTING = builder
                .comment("If true, removes The End's bright ambient lightmap so unlit End terrain is pitch black when no End flash is active.")
                .define("pitch_black_end_lighting", DEFAULT_PITCH_BLACK_END_LIGHTING);

        ENABLE_END_FLASHES = builder
                .comment("If true, periodically triggers End sky flashes with a lavender sky flare, delayed distant rumble, and lavender world illumination.")
                .define("enable_end_flashes", DEFAULT_ENABLE_END_FLASHES);

        builder.pop();

        builder.pop();

        builder.comment("Survival, combat, sleep, and sign gameplay mechanics").push("gameplay");

        builder.comment("Combat mechanics settings").push("combat");

        REMOVE_SHIELD_BLOCK_DELAY = builder
                .comment("If true, removes the vanilla 5-tick (0.25s) warm-up delay before shields block incoming damage.")
                .define("remove_shield_block_delay", true);

        builder.comment("Improved equipment handling for tools used in combat and interaction").push("equipment");

        NO_EXTRA_WEAPON_DURABILITY_LOSS = builder
                .comment("If true, axes, pickaxes, shovels, hoes, and other non-weapon tools lose 1 durability instead of 2 when used to attack entities.")
                .define("no_extra_weapon_durability_loss", EquipmentHandlingHelper.DEFAULT_NO_EXTRA_WEAPON_DURABILITY_LOSS);

        SHOVEL_EXTRA_KNOCKBACK = builder
                .comment("If true, shovels deal 1.5x knockback strength (applying to base knockback, sprinting hits, and Knockback enchantments on shovels).")
                .define("shovel_extra_knockback", EquipmentHandlingHelper.DEFAULT_SHOVEL_EXTRA_KNOCKBACK);

        HOE_EXTRA_REACH = builder
                .comment("If true, holding a hoe grants additional entity and block interaction reach.")
                .define("hoe_extra_reach", EquipmentHandlingHelper.DEFAULT_HOE_EXTRA_REACH);

        HOE_ADDITIONAL_REACH = builder
                .comment("Additional entity and block reach in blocks granted while holding a hoe when hoe_extra_reach is enabled (default 3.0).")
                .defineInRange(
                        "hoe_additional_reach",
                        EquipmentHandlingHelper.DEFAULT_HOE_ADDITIONAL_REACH,
                        EquipmentHandlingHelper.MIN_HOE_ADDITIONAL_REACH,
                        EquipmentHandlingHelper.MAX_HOE_ADDITIONAL_REACH
                );

        PICKAXE_IGNORES_ARMOR = builder
                .comment("If true, direct melee attacks with pickaxes pierce target armor and armor toughness.")
                .define("pickaxe_ignores_armor", EquipmentHandlingHelper.DEFAULT_PICKAXE_IGNORES_ARMOR);

        PREVENT_ITEM_LOSS_ON_BREAK = builder
                .comment("If true, eligible damageable items (maxDamage > 1 and not in #encantation:ignore_broken_state) freeze at 1 durability instead of breaking, becoming unusable until repaired.")
                .define("prevent_item_loss_on_break", BrokenItemHelper.DEFAULT_PREVENT_ITEM_LOSS_ON_BREAK);

        builder.pop();

        builder.pop();

        builder.comment("Lightweight crouch-stealth mob vision and notice alert settings").push("stealth");

        ENABLE_CROUCH_STEALTH = builder
                .comment("If true, mobs do not react to crouching players unless the player is within the mob's field of vision and unobstructed line of sight.")
                .define("enable_crouch_stealth", StealthMath.DEFAULT_ENABLED);

        STEALTH_MOB_FOV_DEGREES = builder
                .comment("Total viewing cone angle in degrees within which mobs can spot a crouching player (default 120.0 = 60 degrees to each side).")
                .defineInRange("mob_fov_degrees", StealthMath.DEFAULT_FOV_DEGREES, StealthMath.MIN_FOV_DEGREES, StealthMath.MAX_FOV_DEGREES);

        ENABLE_STEALTH_NOTICE_SOUND = builder
                .comment("If true, untargeted mobs play a random high-pitched sound from their ambient sound pool (falling back to hurt/death sounds for ambient-silent mobs) when they first notice a player.")
                .define("enable_notice_sound", StealthMath.DEFAULT_NOTICE_SOUND_ENABLED);

        builder.pop();

        builder.comment("Bed respawn and sleep mechanics settings").push("sleep");

        PREVENT_BEDS_FROM_SETTING_RESPAWN_POINT = builder
                .comment("If true, interacting with or sleeping in beds will not set the player's respawn point.")
                .define("prevent_beds_from_setting_respawn_point", DEFAULT_PREVENT_BEDS_FROM_SETTING_RESPAWN_POINT);

        ENABLE_SLEEP_NIGHTMARES = builder
                .comment("If true, sleeping in a bed with low surrounding light (<= 13 within a 1-block radius) has a chance to wake the player with a cave noise and spawn a bowless skeleton.")
                .define("enable_sleep_nightmares", DEFAULT_ENABLE_SLEEP_NIGHTMARES);

        builder.pop();

        builder.comment("Sign mechanics settings").push("signs");

        REQUIRE_COAL_TO_EDIT_SIGNS = builder
                .comment("If true, editing signs requires holding coal or charcoal (either when right-clicking a sign or in the other hand when placing one).")
                .define("require_coal_to_edit_signs", true);

        CONSUME_COAL_ON_SIGN_EDIT = builder
                .comment("If true (and require_coal_to_edit_signs is enabled), consumes one coal or charcoal after editing a sign when text is written.")
                .define("consume_coal_on_sign_edit", true);

        builder.pop();

        builder.comment("Natural mob spawning mechanics settings").push("spawning");

        COMPACT_PLAYER_SPAWN_EXCLUSION = builder
                .comment("If true, replaces vanilla's 24-block spherical player no-spawn radius with a compact 3x3x3 block box centered on each non-spectator player while preserving vanilla's 24-block world spawn safe zone, despawn distances, and monster spawner rules.")
                .define("compact_player_spawn_exclusion", DEFAULT_COMPACT_PLAYER_SPAWN_EXCLUSION);

        ENABLE_SPAWN_ANIMATIONS = builder
                .comment("If true, naturally spawned ground mobs (MobSpawnType.NATURAL) emerge smoothly out of the solid block beneath them with footprint-matched block particles and digging sounds. Customizable via #encantation:spawn_animation_blacklist, #encantation:spawn_animation_whitelist, and the encantation:spawn_animation entity_type DataMap.")
                .define("enable_spawn_animations", SpawnAnimationMath.DEFAULT_ENABLED);

        SPAWN_ANIMATION_PLAYER_RANGE = builder
                .comment("Maximum distance in blocks from the nearest non-spectator player within which natural mob spawns play the ground-emerging animation (avoids wasted sync/particle traffic in unseen caves).")
                .defineInRange(
                        "spawn_animation_player_range",
                        SpawnAnimationMath.DEFAULT_PLAYER_RANGE,
                        SpawnAnimationMath.MIN_PLAYER_RANGE,
                        SpawnAnimationMath.MAX_PLAYER_RANGE
                );

        SPAWN_ANIMATION_INVULNERABLE = builder
                .comment("If true, mobs ignore non-bypassing damage during their brief ground-emergence animation.")
                .define("spawn_animation_invulnerable", SpawnAnimationMath.DEFAULT_INVULNERABLE);

        builder.pop();

        builder.comment("Underwater oxygen loss on damage and glass bottle air refill settings").push("oxygen");

        DAMAGE_REDUCES_OXYGEN = builder
                .comment("If true, taking non-suffocation damage while underwater reduces the player's oxygen bar by 2 bubbles (ignored with Water Breathing or Conduit Power).")
                .define("damage_reduces_oxygen", DEFAULT_DAMAGE_REDUCES_OXYGEN);

        BOTTLE_RESTORES_OXYGEN_UNDERWATER = builder
                .comment("If true, filling an empty glass bottle with water while submerged restores 3 bubbles to the player's oxygen bar.")
                .define("bottle_restores_oxygen_underwater", DEFAULT_BOTTLE_RESTORES_OXYGEN_UNDERWATER);

        builder.pop();

        builder.comment("Turtle scute drop and Turtle Shell oxygen upgrade settings").push("turtles");

        TURTLE_SCUTE_DROPS = builder
                .comment("If true, killing adult turtles (1%) or brushing adult turtles (10%) can drop a Turtle Scute, and killing baby turtles has a 50% chance to drop a Turtle Scute.")
                .define("turtle_scute_drops", DEFAULT_TURTLE_SCUTE_DROPS);

        TURTLE_SHELL_UPGRADE = builder
                .comment("If true, wearing a Turtle Shell replaces its vanilla 10-second Water Breathing with doubled oxygen (a second row of 10 bubbles) and prevents underwater bubble loss on hits.")
                .define("turtle_shell_upgrade", DEFAULT_TURTLE_SHELL_UPGRADE);

        builder.pop();

        builder.comment("Milking cooldown and Milk Bucket nutrition settings").push("milk");

        COW_MILKING_COOLDOWN = builder
                .comment("If true, milking a Cow, Mooshroom (bucket or bowl), or Goat puts it on a 3-minute cooldown; attempting to milk while on cooldown shows angry villager particles and plays an angry moo/bleat.")
                .define("cow_milking_cooldown", DEFAULT_COW_MILKING_COOLDOWN);

        MILK_NUTRITIONAL_VALUE = builder
                .comment("If true, drinking a Milk Bucket replenishes Steak-equivalent food (and with Modest Meals installed, 4 hearts of health regeneration over 12s plus 2 full stamina bolts).")
                .define("milk_nutritional_value", DEFAULT_MILK_NUTRITIONAL_VALUE);

        builder.pop();

        builder.comment("Reworked Anvil, repair balance, and Smithing Table replacement settings").push("anvil");

        ANVIL_REWORK = builder
                .comment("If true, removes Anvil XP costs and prior-work limits, suppresses Anvil and crafting-grid item combining, makes Anvil repairs restore 50% durability per material, adds 5%-per-material crafting-grid repairs, adds a trim/upgrade template slot to the Anvil, and replaces the Smithing Table across recipes, structures, and Toolsmith villagers.")
                .define("rework_anvil", DEFAULT_ANVIL_REWORK);

        builder.pop();

        builder.comment("Lunar low-gravity physics settings for The End dimension").push("end");

        END_LOW_GRAVITY = builder
                .comment("If true, reduces gravity in The End for players, mobs, projectiles, dropped items, falling blocks, and falling debris particles, with physically scaled safe fall distance and fall damage.")
                .define("low_gravity", EndGravityMath.DEFAULT_ENABLED);

        END_GRAVITY_MULTIPLIER = builder
                .comment("Gravity scale in The End relative to the Overworld (default 0.30 = ~3.2-block lunar hops and 10-block safe fall distance; 0.165 = literal 1/6g Moon gravity).")
                .defineInRange("gravity_multiplier", EndGravityMath.DEFAULT_GRAVITY_MULTIPLIER, EndGravityMath.MIN_GRAVITY_MULTIPLIER, EndGravityMath.MAX_GRAVITY_MULTIPLIER);

        builder.pop();

        builder.comment("Toggles to completely remove specific vanilla content and spawning mechanics").push("removals");

        REMOVE_GLOW_LICHEN = builder
                .comment("If true, completely removes Glow Lichen from world generation, Creative tabs, player and container inventories, drops, placement, and bonemeal spreading.")
                .define("remove_glow_lichen", DEFAULT_REMOVE_GLOW_LICHEN);

        REMOVE_PHANTOMS = builder
                .comment("If true, completely removes Phantoms, Phantom Spawn Eggs, and vanilla's insomnia/nightmare phantom spawning mechanic.")
                .define("remove_phantoms", DEFAULT_REMOVE_PHANTOMS);

        builder.pop();

        builder.comment("Create-style 3D curved normal rails, wall/ceiling rail placement, camera rotation, and visual bend quality").push("rails");

        ENABLE_SPLINE_RAILS = builder
                .comment("If true, Shift + Right-Clicking any rail with a normal rail creates Create-style 3D curved rails across floors, walls, and ceilings, and all 4 vanilla rail types can be placed flush on walls and ceilings.")
                .define("enable_spline_rails", SplineCurve.DEFAULT_ENABLED);

        SPLINE_RAIL_MAX_LENGTH = builder
                .comment("Maximum arc length in blocks for a single curved normal-rail spline (default 32; range 8 to 128).")
                .defineInRange("max_spline_length", SplineCurve.DEFAULT_MAX_LENGTH, SplineCurve.MIN_MAX_LENGTH, SplineCurve.MAX_MAX_LENGTH);

        ROTATE_CAMERA_ON_SPLINES = builder
                .comment("If true, riding a minecart on slopes, walls, ceilings, or loops pitches and rolls your camera to match the 3D rail orientation.")
                .define("rotate_camera_on_splines", SplineCurve.DEFAULT_ROTATE_CAMERA);

        SHOW_RAIL_PLACEMENT_PREVIEW = builder
                .comment("Client-side toggle. If true, shows the placement orientation preview overlay when holding rails outside spline placement mode (default false; spline rail previews are always shown).")
                .define("show_rail_placement_preview", DEFAULT_SHOW_RAIL_PLACEMENT_PREVIEW);

        SPLINE_RENDER_SUBDIVISIONS_PER_BLOCK = builder
                .comment("Visual rail bend quality: number of 2D rail plane subdivisions per block along curved rails (default 4; higher values look smoother on tight loops and spirals).")
                .defineInRange("render_subdivisions_per_block", SplineCurve.DEFAULT_RENDER_SUBDIVISIONS_PER_BLOCK, SplineCurve.MIN_RENDER_SUBDIVISIONS_PER_BLOCK, SplineCurve.MAX_RENDER_SUBDIVISIONS_PER_BLOCK);

        SPLINE_RENDER_MAX_SEGMENTS = builder
                .comment("Visual rail bend quality: maximum rendered 2D rail plane segments per single curved rail span (default 256).")
                .defineInRange("render_max_segments", SplineCurve.DEFAULT_RENDER_MAX_SEGMENTS, SplineCurve.MIN_RENDER_MAX_SEGMENTS, SplineCurve.MAX_RENDER_MAX_SEGMENTS);

        ENABLE_MINECART_MOMENTUM_PHYSICS = builder
                .comment("If true, reworks minecart physics with uncapped momentum, realistic ramp jumps and airborne arcs, tiered furnace minecart fuel speeds (1 fuel at a time for 8 minutes: lava 32 b/s, coal/charcoal 16 b/s, other fuels 8 b/s), 8 b/s powered rail boost cap, 1 b/s player push cap, upside-down stall detachment, and high-speed sharp corner derailment.")
                .define("enable_minecart_momentum_physics", MinecartMomentumPhysics.DEFAULT_ENABLED);

        ENABLE_MINECART_FRONT_IMPACT_DAMAGE = builder
                .comment("If true, minecarts moving faster than 8 b/s deal up to 10 damage (5 hearts at 32+ b/s) with directional knockback to mobs and players struck by the cart's front side.")
                .define("enable_minecart_front_impact_damage", MinecartMomentumPhysics.DEFAULT_FRONT_IMPACT_DAMAGE_ENABLED);

        MINECART_SOUND_VOLUME_MULTIPLIER = builder
                .comment("Client-side volume multiplier for minecart rolling and riding sounds (0.50 = 50% of vanilla volume, 0.0 = muted, 1.0 = vanilla).")
                .defineInRange("minecart_sound_volume_multiplier", MinecartMomentumPhysics.DEFAULT_MINECART_SOUND_VOLUME_MULTIPLIER, 0.0D, 1.0D);

        builder.pop();

        builder.comment("Boat movement and charged jumping settings").push("boats");

        ENABLE_BOAT_JUMPING = builder
                .comment("If true, holding and releasing Spacebar while driving a boat on water or land/ice charges a horse-style jump meter up to 1.5 blocks high.")
                .define("enable_boat_jumping", BoatJumpPhysics.DEFAULT_ENABLED);

        ENABLE_BOAT_AIRBORNE_TILT = builder
                .comment("Client-side visual toggle. If true, airborne boats smoothly tilt into the direction of their movement while jumping or falling, matching airborne minecarts.")
                .define("enable_boat_airborne_tilt", BoatAirPhysics.DEFAULT_AIRBORNE_TILT_ENABLED);

        ENABLE_BOAT_FALL_IMPACT_DAMAGE = builder
                .comment("If true, boats landing on land after falling more than 3 blocks or entering water after dropping more than 8 blocks take a single bare-hand player-hit wobble/damage instead of vanilla's plank/stick shattering.")
                .define("enable_boat_fall_impact_damage", BoatAirPhysics.DEFAULT_FALL_IMPACT_DAMAGE_ENABLED);

        builder.pop();

        builder.comment("Beacon effect radius scaling settings").push("beacons");

        EXPONENTIAL_BEACON_RANGE = builder
                .comment("If true, beacon horizontal effect radius doubles with each pyramid layer starting at 64 blocks (64 / 128 / 256 / 512 blocks for Tiers 1-4, capped at 2048 blocks for modded taller pyramids).")
                .define("exponential_beacon_range", BeaconRangeMath.DEFAULT_ENABLED);

        builder.pop();

        builder.comment("Farmland trampling, shovel reversion, and persistent hydration settings").push("soil");

        PERSISTENT_SOIL = builder
                .comment("If true, disables farmland trampling by players and mobs, allows right-clicking empty farmland with a shovel to revert it to dirt, and keeps watered farmland hydrated for 1/8th of a Minecraft day (3000 ticks).")
                .define("persistent_soil", PersistentSoilHelper.DEFAULT_ENABLED);

        ADJACENT_WATER_HYDRATION_ONLY = builder
                .comment("If true, shrinks farmland water hydration from vanilla's 9x2x9 scan (4-block radius) down to immediately adjacent blocks only (3x2x3: 1-block horizontal radius at the same Y level and 1 block above), supporting source, flowing, waterlogged, and modded hydrating fluids.")
                .define("adjacent_water_hydration_only", PersistentSoilHelper.DEFAULT_ADJACENT_WATER_HYDRATION_ONLY);

        builder.pop();
        builder.pop();

        builder.comment("Compatibility settings for other mods").push("compatibility");
        builder.comment("Modest Meals compatibility settings").push("modest_meals");

        MODEST_MEALS_STAMINA_ON_SWORD_BLOCKING = builder
                .comment("If true, blocking with a sword consumes stamina, mirroring Modest Meals' shield blocking stamina consumption.")
                .define("stamina_consumed_on_sword_blocking", true);

        builder.pop();

        builder.comment("Caverns & Chasms compatibility settings").push("caverns_and_chasms");

        CAVERNS_AND_CHASMS_MINING_SPARKS = builder
                .comment("If true (and Caverns & Chasms is installed), hitting an unbreakable block or a block your held tool/weapon cannot harvest (wrong tool type or insufficient mining tier) emits Tin Spark particles on each initial strike.")
                .define("mining_sparks", MiningSparksHelper.DEFAULT_ENABLED);

        builder.pop();
        builder.pop();

        SPEC = builder.build();
    }

    private EncantationConfig() {
    }

    public static boolean getLocalRemoveShieldBlockDelayEnabled() {
        return !SPEC.isLoaded() || REMOVE_SHIELD_BLOCK_DELAY.get();
    }

    public static boolean isRemoveShieldBlockDelayEnabled(boolean isClientSide) {
        if (isClientSide) {
            Boolean synced = serverSyncedRemoveShieldBlockDelay;
            if (synced != null) {
                return synced;
            }
        }
        return getLocalRemoveShieldBlockDelayEnabled();
    }

    public static boolean getLocalRequireCoalToEditSignsEnabled() {
        return !SPEC.isLoaded() || REQUIRE_COAL_TO_EDIT_SIGNS.get();
    }

    public static boolean isRequireCoalToEditSignsEnabled(boolean isClientSide) {
        if (isClientSide) {
            Boolean synced = serverSyncedRequireCoalToEditSigns;
            if (synced != null) {
                return synced;
            }
        }
        return getLocalRequireCoalToEditSignsEnabled();
    }

    public static boolean getLocalConsumeCoalOnSignEditEnabled() {
        return !SPEC.isLoaded() || CONSUME_COAL_ON_SIGN_EDIT.get();
    }

    public static boolean getLocalDailyWeatherCycleEnabled() {
        return SPEC.isLoaded() ? ENABLE_DAILY_WEATHER_CYCLE.get() : DEFAULT_ENABLE_DAILY_WEATHER_CYCLE;
    }

    public static int getLocalWeatherClearWeight() {
        return SPEC.isLoaded() ? WEATHER_CLEAR_WEIGHT.get() : DEFAULT_WEATHER_CLEAR_WEIGHT;
    }

    public static int getLocalWeatherSunnyWeight() {
        return SPEC.isLoaded() ? WEATHER_SUNNY_WEIGHT.get() : DEFAULT_WEATHER_SUNNY_WEIGHT;
    }

    public static int getLocalWeatherCloudyWeight() {
        return SPEC.isLoaded() ? WEATHER_CLOUDY_WEIGHT.get() : DEFAULT_WEATHER_CLOUDY_WEIGHT;
    }

    public static int getLocalWeatherRainWeight() {
        return SPEC.isLoaded() ? WEATHER_RAIN_WEIGHT.get() : DEFAULT_WEATHER_RAIN_WEIGHT;
    }

    public static int getLocalWeatherThunderWeight() {
        return SPEC.isLoaded() ? WEATHER_THUNDER_WEIGHT.get() : DEFAULT_WEATHER_THUNDER_WEIGHT;
    }

    public static double getLocalRainAfterRainWeightMultiplier() {
        return SPEC.isLoaded() ? RAIN_AFTER_RAIN_WEIGHT_MULTIPLIER.get() : DEFAULT_RAIN_AFTER_RAIN_WEIGHT_MULTIPLIER;
    }

    public static double getLocalThunderAfterRainWeightMultiplier() {
        return SPEC.isLoaded() ? THUNDER_AFTER_RAIN_WEIGHT_MULTIPLIER.get() : DEFAULT_THUNDER_AFTER_RAIN_WEIGHT_MULTIPLIER;
    }

    public static int getLocalWeatherForecastDays() {
        return SPEC.isLoaded() ? WEATHER_FORECAST_DAYS.get() : DEFAULT_WEATHER_FORECAST_DAYS;
    }

    public static int getLocalWeatherForecastPermissionLevel() {
        return SPEC.isLoaded() ? WEATHER_FORECAST_PERMISSION_LEVEL.get() : DEFAULT_WEATHER_FORECAST_PERMISSION_LEVEL;
    }

    public static boolean getLocalSnowAboveCloudsEnabled() {
        ensureLocalCachesLoaded();
        return cachedSnowAboveClouds;
    }

    public static boolean isSnowAboveCloudsEnabled(boolean isClientSide) {
        if (isClientSide) {
            Boolean synced = serverSyncedSnowAboveClouds;
            if (synced != null) {
                return synced;
            }
        }
        return getLocalSnowAboveCloudsEnabled();
    }

    public static boolean getLocalBiomeColoredRainEnabled() {
        ensureLocalCachesLoaded();
        return cachedBiomeColoredRain;
    }

    public static boolean getLocalGradientCloudsEnabled() {
        return SPEC.isLoaded() ? GRADIENT_CLOUDS.get() : DEFAULT_GRADIENT_CLOUDS;
    }

    public static boolean getLocalNoiseCloudsEnabled() {
        return SPEC.isLoaded() ? NOISE_CLOUDS.get() : DEFAULT_NOISE_CLOUDS;
    }

    public static boolean getLocalWeatherCloudCoverageEnabled() {
        return SPEC.isLoaded() ? WEATHER_CLOUD_COVERAGE.get() : DEFAULT_WEATHER_CLOUD_COVERAGE;
    }

    public static CloudNoiseSettings getLocalCloudNoiseSettings() {
        if (!SPEC.isLoaded()) {
            return CloudNoiseSettings.DEFAULT;
        }
        return new CloudNoiseSettings(
                CLOUD_NOISE_TYPE.get(),
                CLOUD_NOISE_SCALE.get(),
                CLOUD_NOISE_COVERAGE.get(),
                CLOUD_NOISE_OCTAVES.get(),
                CLOUD_NOISE_PERSISTENCE.get(),
                CLOUD_NOISE_LACUNARITY.get(),
                CLOUD_NOISE_STRETCH_X.get(),
                CLOUD_NOISE_STRETCH_Z.get(),
                CLOUD_NOISE_WARP.get(),
                CLOUD_NOISE_MORPH_SPEED.get(),
                CLOUD_NOISE_SEED.get()
        );
    }

    public static void saveCloudNoiseConfig(
            boolean noiseEnabled,
            boolean gradientEnabled,
            boolean weatherCoverageEnabled,
            CloudNoiseSettings settings
    ) {
        if (!SPEC.isLoaded() || settings == null) {
            return;
        }
        NOISE_CLOUDS.set(noiseEnabled);
        GRADIENT_CLOUDS.set(gradientEnabled);
        WEATHER_CLOUD_COVERAGE.set(weatherCoverageEnabled);
        CLOUD_NOISE_TYPE.set(settings.type());
        CLOUD_NOISE_SCALE.set(settings.scale());
        CLOUD_NOISE_COVERAGE.set(settings.coverage());
        CLOUD_NOISE_OCTAVES.set(settings.octaves());
        CLOUD_NOISE_PERSISTENCE.set(settings.persistence());
        CLOUD_NOISE_LACUNARITY.set(settings.lacunarity());
        CLOUD_NOISE_STRETCH_X.set(settings.stretchX());
        CLOUD_NOISE_STRETCH_Z.set(settings.stretchZ());
        CLOUD_NOISE_WARP.set(settings.warp());
        CLOUD_NOISE_MORPH_SPEED.set(settings.morphSpeed());
        CLOUD_NOISE_SEED.set(settings.seed());
        SPEC.save();
    }

    public static FogControlSettings getLocalFogControlSettings() {
        if (!SPEC.isLoaded()) {
            return FogControlSettings.DEFAULT;
        }
        EnumMap<FogCondition, FogMultiplier> multipliers = new EnumMap<>(FogCondition.class);
        for (FogCondition condition : FogCondition.cachedValues()) {
            multipliers.put(
                    condition,
                    new FogMultiplier(
                            FOG_CONDITION_START_MULTIPLIERS.get(condition).get(),
                            FOG_CONDITION_END_MULTIPLIERS.get(condition).get()
                    )
            );
        }
        return new FogControlSettings(
                FOG_CONTROL_ENABLED.get(),
                new DimensionFogSettings(
                        FOG_TERRAIN_ENABLED.get(),
                        FOG_TERRAIN_START_PERCENT.get(),
                        FOG_TERRAIN_END_PERCENT.get(),
                        FOG_TERRAIN_SHAPE.get()
                ),
                FOG_TERRAIN_HORIZON_BLEND_PERCENT.get(),
                FOG_SCREEN_SPACE_HORIZON_ENABLED.get(),
                FOG_DISTANT_WATER_OPACITY_ENABLED.get(),
                FOG_DISTANT_WATER_FRESNEL_STRENGTH.get(),
                FOG_WEATHER_MULTIPLIERS_ENABLED.get(),
                multipliers,
                new TimeOfDayFogSettings(
                        FOG_TIME_OF_DAY_ENABLED.get(),
                        FOG_NIGHT_START_OFFSET_PERCENT.get(),
                        FOG_NIGHT_END_OFFSET_PERCENT.get(),
                        FOG_MORNING_MIST_SOFTNESS.get()
                ),
                new WaterFogSettings(
                        FOG_WATER_ENABLED.get(),
                        FOG_WATER_START_BLOCKS.get(),
                        FOG_WATER_END_BLOCKS.get(),
                        FOG_WATER_CLOSER_BIOME_END_BLOCKS.get(),
                        FOG_WATER_SHAPE.get(),
                        new WaterLightFogSettings(
                                FOG_WATER_LIGHT_ENABLED.get(),
                                FOG_WATER_LIGHT_BRIGHT_LEVEL.get(),
                                FOG_WATER_LIGHT_DARK_LEVEL.get(),
                                FOG_WATER_LIGHT_MAX_DESATURATION.get(),
                                FOG_WATER_LIGHT_MIN_BRIGHTNESS.get(),
                                FOG_WATER_LIGHT_MIN_DISTANCE_SCALE.get()
                        )
                ),
                new DimensionFogSettings(
                        FOG_NETHER_ENABLED.get(),
                        FOG_NETHER_START_PERCENT.get(),
                        FOG_NETHER_END_PERCENT.get(),
                        FOG_NETHER_SHAPE.get()
                ),
                new DimensionFogSettings(
                        FOG_END_ENABLED.get(),
                        FOG_END_START_PERCENT.get(),
                        FOG_END_END_PERCENT.get(),
                        FOG_END_SHAPE.get()
                ),
                FOG_END_REMOVE_BOSS_FOG.get()
        );
    }

    public static boolean getLocalFogEndRemoveBossFog() {
        return SPEC.isLoaded()
                ? FOG_END_REMOVE_BOSS_FOG.get()
                : FogControlSettings.DEFAULT_END_REMOVE_BOSS_FOG;
    }

    public static void saveFogControlConfig(FogControlSettings settings) {
        if (!SPEC.isLoaded() || settings == null) {
            return;
        }
        FOG_CONTROL_ENABLED.set(settings.enabled());
        DimensionFogSettings terrain = settings.terrain();
        FOG_TERRAIN_ENABLED.set(terrain.enabled());
        FOG_TERRAIN_START_PERCENT.set(terrain.startPercent());
        FOG_TERRAIN_END_PERCENT.set(terrain.endPercent());
        FOG_TERRAIN_SHAPE.set(terrain.shape());
        FOG_TERRAIN_HORIZON_BLEND_PERCENT.set(settings.horizonBlendPercent());
        FOG_SCREEN_SPACE_HORIZON_ENABLED.set(settings.screenSpaceHorizonFogEnabled());
        FOG_DISTANT_WATER_OPACITY_ENABLED.set(settings.distantWaterOpacityEnabled());
        FOG_DISTANT_WATER_FRESNEL_STRENGTH.set(settings.distantWaterFresnelStrength());
        FOG_WEATHER_MULTIPLIERS_ENABLED.set(settings.weatherMultipliersEnabled());
        for (FogCondition condition : FogCondition.cachedValues()) {
            FogMultiplier mult = settings.multiplierFor(condition);
            FOG_CONDITION_START_MULTIPLIERS.get(condition).set(mult.start());
            FOG_CONDITION_END_MULTIPLIERS.get(condition).set(mult.end());
        }
        TimeOfDayFogSettings tod = settings.timeOfDay();
        FOG_TIME_OF_DAY_ENABLED.set(tod.enabled());
        FOG_NIGHT_START_OFFSET_PERCENT.set(tod.nightStartOffsetPercent());
        FOG_NIGHT_END_OFFSET_PERCENT.set(tod.nightEndOffsetPercent());
        FOG_MORNING_MIST_SOFTNESS.set(tod.morningMistSoftness());
        WaterFogSettings water = settings.water();
        FOG_WATER_ENABLED.set(water.enabled());
        FOG_WATER_START_BLOCKS.set(water.startBlocks());
        FOG_WATER_END_BLOCKS.set(water.endBlocks());
        FOG_WATER_CLOSER_BIOME_END_BLOCKS.set(water.closerBiomeEndBlocks());
        FOG_WATER_SHAPE.set(water.shape());
        WaterLightFogSettings waterLight = water.light();
        FOG_WATER_LIGHT_ENABLED.set(waterLight.enabled());
        FOG_WATER_LIGHT_BRIGHT_LEVEL.set(waterLight.brightLightLevel());
        FOG_WATER_LIGHT_DARK_LEVEL.set(waterLight.darkLightLevel());
        FOG_WATER_LIGHT_MAX_DESATURATION.set(waterLight.maxDesaturation());
        FOG_WATER_LIGHT_MIN_BRIGHTNESS.set(waterLight.minBrightness());
        FOG_WATER_LIGHT_MIN_DISTANCE_SCALE.set(waterLight.minDistanceScale());
        DimensionFogSettings nether = settings.nether();
        FOG_NETHER_ENABLED.set(nether.enabled());
        FOG_NETHER_START_PERCENT.set(nether.startPercent());
        FOG_NETHER_END_PERCENT.set(nether.endPercent());
        FOG_NETHER_SHAPE.set(nether.shape());
        DimensionFogSettings end = settings.end();
        FOG_END_ENABLED.set(end.enabled());
        FOG_END_START_PERCENT.set(end.startPercent());
        FOG_END_END_PERCENT.set(end.endPercent());
        FOG_END_SHAPE.set(end.shape());
        FOG_END_REMOVE_BOSS_FOG.set(settings.removeEndBossFog());
        SPEC.save();
    }

    public static boolean getLocalRealCelestialStarsEnabled() {
        return SPEC.isLoaded() ? REAL_CELESTIAL_STARS.get() : DEFAULT_REAL_CELESTIAL_STARS;
    }

    public static boolean getLocalSmoothCelestialTimeEnabled() {
        ensureLocalCachesLoaded();
        return cachedSmoothCelestialTime;
    }

    public static boolean getLocalHideSkyInCavesEnabled() {
        ensureLocalCachesLoaded();
        return cachedHideSkyInCaves;
    }

    public static boolean getLocalEndCelestialSkyEnabled() {
        return SPEC.isLoaded() ? END_CELESTIAL_SKY.get() : DEFAULT_END_CELESTIAL_SKY;
    }

    public static double getLocalObserverLatitude() {
        return SPEC.isLoaded() ? OBSERVER_LATITUDE.get() : DEFAULT_OBSERVER_LATITUDE;
    }

    public static double getLocalObserverLongitude() {
        return SPEC.isLoaded() ? OBSERVER_LONGITUDE.get() : DEFAULT_OBSERVER_LONGITUDE;
    }

    public static boolean getLocalMoonPhaseNightBrightnessEnabled() {
        return SPEC.isLoaded() ? MOON_PHASE_NIGHT_BRIGHTNESS.get() : DEFAULT_MOON_PHASE_NIGHT_BRIGHTNESS;
    }

    public static boolean getLocalTwilightHorizonEnabled() {
        return SPEC.isLoaded() ? TWILIGHT_HORIZON_ENABLED.get() : DEFAULT_TWILIGHT_HORIZON_ENABLED;
    }

    public static double getLocalTwilightIntensity() {
        return SPEC.isLoaded() ? TWILIGHT_INTENSITY.get() : DEFAULT_TWILIGHT_INTENSITY;
    }

    public static boolean getLocalTwilightAntiSolarGlowEnabled() {
        return SPEC.isLoaded() ? TWILIGHT_ANTI_SOLAR_GLOW.get() : DEFAULT_TWILIGHT_ANTI_SOLAR_GLOW;
    }

    public static boolean getLocalTwilightCloudFogTintingEnabled() {
        return SPEC.isLoaded() ? TWILIGHT_CLOUD_FOG_TINTING.get() : DEFAULT_TWILIGHT_CLOUD_FOG_TINTING;
    }

    public static boolean getLocalTwilightGoldenHourLightmapEnabled() {
        return SPEC.isLoaded() ? TWILIGHT_GOLDEN_HOUR_LIGHTMAP.get() : DEFAULT_TWILIGHT_GOLDEN_HOUR_LIGHTMAP;
    }

    public static boolean getLocalPreventBedsFromSettingRespawnPoint() {
        return SPEC.isLoaded()
                ? PREVENT_BEDS_FROM_SETTING_RESPAWN_POINT.get()
                : DEFAULT_PREVENT_BEDS_FROM_SETTING_RESPAWN_POINT;
    }

    public static boolean getLocalEnableSleepNightmares() {
        return SPEC.isLoaded()
                ? ENABLE_SLEEP_NIGHTMARES.get()
                : DEFAULT_ENABLE_SLEEP_NIGHTMARES;
    }

    public static boolean getLocalEnableBloodMoon() {
        return SPEC.isLoaded()
                ? ENABLE_BLOOD_MOON.get()
                : DEFAULT_ENABLE_BLOOD_MOON;
    }

    public static boolean getLocalPitchBlackCavesEnabled() {
        return SPEC.isLoaded()
                ? PITCH_BLACK_CAVES.get()
                : DEFAULT_PITCH_BLACK_CAVES;
    }

    public static boolean getLocalDarkMaroonNetherLightingEnabled() {
        return SPEC.isLoaded()
                ? DARK_MAROON_NETHER_LIGHTING.get()
                : DEFAULT_DARK_MAROON_NETHER_LIGHTING;
    }

    public static boolean getLocalPitchBlackEndLightingEnabled() {
        return SPEC.isLoaded()
                ? PITCH_BLACK_END_LIGHTING.get()
                : DEFAULT_PITCH_BLACK_END_LIGHTING;
    }

    public static boolean getLocalEnableEndFlashes() {
        return SPEC.isLoaded()
                ? ENABLE_END_FLASHES.get()
                : DEFAULT_ENABLE_END_FLASHES;
    }

    public static boolean getLocalCompactPlayerSpawnExclusionEnabled() {
        return SPEC.isLoaded()
                ? COMPACT_PLAYER_SPAWN_EXCLUSION.get()
                : DEFAULT_COMPACT_PLAYER_SPAWN_EXCLUSION;
    }

    public static void reloadLocalCaches() {
        if (!SPEC.isLoaded()) {
            return;
        }
        cachedBiomeColoredRain = BIOME_COLORED_RAIN.get();
        cachedSnowAboveClouds = SNOW_ABOVE_CLOUDS.get();
        cachedSmoothCelestialTime = SMOOTH_CELESTIAL_TIME.get();
        cachedHideSkyInCaves = HIDE_SKY_IN_CAVES.get();
        cachedDamageReducesOxygen = DAMAGE_REDUCES_OXYGEN.get();
        cachedBottleRestoresOxygen = BOTTLE_RESTORES_OXYGEN_UNDERWATER.get();
        cachedTurtleScuteDrops = TURTLE_SCUTE_DROPS.get();
        cachedTurtleShellUpgrade = TURTLE_SHELL_UPGRADE.get();
        cachedCowMilkingCooldown = COW_MILKING_COOLDOWN.get();
        cachedMilkNutritionalValue = MILK_NUTRITIONAL_VALUE.get();
        cachedAnvilRework = ANVIL_REWORK.get();
        boolean endLow = END_LOW_GRAVITY.get();
        double endMult = EndGravityMath.sanitizeMultiplier(END_GRAVITY_MULTIPLIER.get());
        cachedEndLowGravity = endLow;
        cachedEndGravityMultiplier = endMult;
        cachedRemoveGlowLichen = REMOVE_GLOW_LICHEN.get();
        cachedRemovePhantoms = REMOVE_PHANTOMS.get();
        cachedCrouchStealth = ENABLE_CROUCH_STEALTH.get();
        cachedStealthCosHalfFov = StealthMath.cosHalfFov(STEALTH_MOB_FOV_DEGREES.get());
        cachedStealthNoticeSound = ENABLE_STEALTH_NOTICE_SOUND.get();
        cachedSplineRailsEnabled = ENABLE_SPLINE_RAILS.get();
        cachedSplineRailMaxLength = SplineCurve.sanitizeMaxLength(SPLINE_RAIL_MAX_LENGTH.get());
        cachedRotateCameraOnSplines = ROTATE_CAMERA_ON_SPLINES.get();
        cachedShowRailPlacementPreview = SHOW_RAIL_PLACEMENT_PREVIEW.get();
        cachedSplineRenderSubdivisionsPerBlock = SplineCurve.sanitizeSubdivisionsPerBlock(SPLINE_RENDER_SUBDIVISIONS_PER_BLOCK.get());
        cachedSplineRenderMaxSegments = SplineCurve.sanitizeMaxRenderSegments(SPLINE_RENDER_MAX_SEGMENTS.get());
        cachedMinecartMomentumPhysicsEnabled = ENABLE_MINECART_MOMENTUM_PHYSICS.get();
        cachedMinecartFrontImpactDamageEnabled = ENABLE_MINECART_FRONT_IMPACT_DAMAGE.get();
        cachedMinecartSoundVolumeMultiplier = Math.max(0.0D, Math.min(1.0D, MINECART_SOUND_VOLUME_MULTIPLIER.get()));
        cachedBoatJumpingEnabled = ENABLE_BOAT_JUMPING.get();
        cachedBoatAirborneTiltEnabled = ENABLE_BOAT_AIRBORNE_TILT.get();
        cachedBoatFallImpactDamageEnabled = ENABLE_BOAT_FALL_IMPACT_DAMAGE.get();
        cachedExponentialBeaconRange = EXPONENTIAL_BEACON_RANGE.get();
        cachedPersistentSoil = PERSISTENT_SOIL.get();
        cachedAdjacentWaterHydrationOnly = ADJACENT_WATER_HYDRATION_ONLY.get();
        cachedNoExtraWeaponDurabilityLoss = NO_EXTRA_WEAPON_DURABILITY_LOSS.get();
        cachedShovelExtraKnockback = SHOVEL_EXTRA_KNOCKBACK.get();
        cachedHoeExtraReach = HOE_EXTRA_REACH.get();
        cachedHoeAdditionalReach = EquipmentHandlingHelper.sanitizeHoeAdditionalReach(HOE_ADDITIONAL_REACH.get());
        cachedPickaxeIgnoresArmor = PICKAXE_IGNORES_ARMOR.get();
        cachedPreventItemLossOnBreak = PREVENT_ITEM_LOSS_ON_BREAK.get();
        cachedModestMealsStamina = MODEST_MEALS_STAMINA_ON_SWORD_BLOCKING.get();
        cachedCavernsAndChasmsMiningSparks = CAVERNS_AND_CHASMS_MINING_SPARKS.get();
        cachedSpawnAnimationsEnabled = ENABLE_SPAWN_ANIMATIONS.get();
        cachedSpawnAnimationPlayerRange = SpawnAnimationMath.clampInt(
                SPAWN_ANIMATION_PLAYER_RANGE.get(),
                SpawnAnimationMath.MIN_PLAYER_RANGE,
                SpawnAnimationMath.MAX_PLAYER_RANGE
        );
        cachedSpawnAnimationInvulnerable = SPAWN_ANIMATION_INVULNERABLE.get();
        refreshEffectiveEndGravityCaches();
        localCachesLoaded = true;
    }

    public static boolean getLocalSpawnAnimationsEnabled() {
        ensureLocalCachesLoaded();
        return cachedSpawnAnimationsEnabled;
    }

    public static int getLocalSpawnAnimationPlayerRange() {
        ensureLocalCachesLoaded();
        return cachedSpawnAnimationPlayerRange;
    }

    public static boolean getLocalSpawnAnimationInvulnerable() {
        ensureLocalCachesLoaded();
        return cachedSpawnAnimationInvulnerable;
    }

    public static boolean getLocalCrouchStealthEnabled() {
        ensureLocalCachesLoaded();
        return cachedCrouchStealth;
    }

    public static double getLocalStealthCosHalfFov() {
        ensureLocalCachesLoaded();
        return cachedStealthCosHalfFov;
    }

    public static boolean getLocalStealthNoticeSoundEnabled() {
        ensureLocalCachesLoaded();
        return cachedStealthNoticeSound;
    }

    public static boolean getLocalSplineRailsEnabled() {
        ensureLocalCachesLoaded();
        return cachedSplineRailsEnabled;
    }

    public static boolean isSplineRailsEnabled(boolean isClientSide) {
        if (isClientSide) {
            Boolean synced = serverSyncedSplineRailsEnabled;
            if (synced != null) {
                return synced;
            }
        }
        return getLocalSplineRailsEnabled();
    }

    public static int getLocalSplineRailMaxLength() {
        ensureLocalCachesLoaded();
        return cachedSplineRailMaxLength;
    }

    public static int getSplineRailMaxLength(boolean isClientSide) {
        if (isClientSide) {
            Integer synced = serverSyncedSplineRailMaxLength;
            if (synced != null) {
                return synced;
            }
        }
        return getLocalSplineRailMaxLength();
    }

    public static boolean getLocalRotateCameraOnSplinesEnabled() {
        ensureLocalCachesLoaded();
        return cachedRotateCameraOnSplines;
    }

    public static boolean getLocalShowRailPlacementPreviewEnabled() {
        ensureLocalCachesLoaded();
        return cachedShowRailPlacementPreview;
    }

    public static int getLocalSplineRenderSubdivisionsPerBlock() {
        ensureLocalCachesLoaded();
        return cachedSplineRenderSubdivisionsPerBlock;
    }

    public static int getLocalSplineRenderMaxSegments() {
        ensureLocalCachesLoaded();
        return cachedSplineRenderMaxSegments;
    }

    public static boolean getLocalMinecartMomentumPhysicsEnabled() {
        ensureLocalCachesLoaded();
        return cachedMinecartMomentumPhysicsEnabled;
    }

    public static boolean isMinecartMomentumPhysicsEnabled(boolean isClientSide) {
        if (isClientSide) {
            Boolean synced = serverSyncedMinecartMomentumPhysicsEnabled;
            if (synced != null) {
                return synced;
            }
        }
        return getLocalMinecartMomentumPhysicsEnabled();
    }

    public static boolean getLocalMinecartFrontImpactDamageEnabled() {
        ensureLocalCachesLoaded();
        return cachedMinecartFrontImpactDamageEnabled;
    }

    public static double getLocalMinecartSoundVolumeMultiplier() {
        ensureLocalCachesLoaded();
        return cachedMinecartSoundVolumeMultiplier;
    }

    public static boolean getLocalBoatJumpingEnabled() {
        ensureLocalCachesLoaded();
        return cachedBoatJumpingEnabled;
    }

    public static boolean isBoatJumpingEnabled(boolean isClientSide) {
        if (isClientSide) {
            Boolean synced = serverSyncedBoatJumpingEnabled;
            if (synced != null) {
                return synced;
            }
        }
        return getLocalBoatJumpingEnabled();
    }

    public static boolean getLocalBoatAirborneTiltEnabled() {
        ensureLocalCachesLoaded();
        return cachedBoatAirborneTiltEnabled;
    }

    public static boolean getLocalBoatFallImpactDamageEnabled() {
        ensureLocalCachesLoaded();
        return cachedBoatFallImpactDamageEnabled;
    }

    public static boolean getLocalExponentialBeaconRangeEnabled() {
        ensureLocalCachesLoaded();
        return cachedExponentialBeaconRange;
    }

    public static boolean getLocalPersistentSoilEnabled() {
        ensureLocalCachesLoaded();
        return cachedPersistentSoil;
    }

    public static boolean isPersistentSoilEnabled(boolean isClientSide) {
        if (isClientSide) {
            Boolean synced = serverSyncedPersistentSoil;
            if (synced != null) {
                return synced;
            }
        }
        return getLocalPersistentSoilEnabled();
    }

    public static boolean getLocalAdjacentWaterHydrationOnlyEnabled() {
        ensureLocalCachesLoaded();
        return cachedAdjacentWaterHydrationOnly;
    }

    private static void ensureLocalCachesLoaded() {
        if (!localCachesLoaded && SPEC.isLoaded()) {
            reloadLocalCaches();
        }
    }

    private static void refreshEffectiveEndGravityCaches() {
        boolean localEnabled = cachedEndLowGravity;
        double localMult = cachedEndGravityMultiplier;
        cachedLocalEffectiveEndGravity = (localEnabled && EndGravityMath.isReducedGravity(localMult))
                ? localMult
                : EndGravityMath.MAX_GRAVITY_MULTIPLIER;

        Boolean syncedEnabled = serverSyncedEndLowGravity;
        Double syncedMult = serverSyncedEndGravityMultiplier;
        boolean clientEnabled = syncedEnabled != null ? syncedEnabled : localEnabled;
        double clientMult = syncedMult != null ? syncedMult : localMult;
        cachedClientEffectiveEndGravity = (clientEnabled && EndGravityMath.isReducedGravity(clientMult))
                ? clientMult
                : EndGravityMath.MAX_GRAVITY_MULTIPLIER;
    }

    public static boolean getLocalDamageReducesOxygenEnabled() {
        ensureLocalCachesLoaded();
        return cachedDamageReducesOxygen;
    }

    public static boolean getLocalBottleRestoresOxygenUnderwaterEnabled() {
        ensureLocalCachesLoaded();
        return cachedBottleRestoresOxygen;
    }

    public static boolean getLocalTurtleScuteDropsEnabled() {
        ensureLocalCachesLoaded();
        return cachedTurtleScuteDrops;
    }

    public static boolean isTurtleScuteDropsEnabled(boolean isClientSide) {
        if (isClientSide) {
            Boolean synced = serverSyncedTurtleScuteDrops;
            if (synced != null) {
                return synced;
            }
        }
        return getLocalTurtleScuteDropsEnabled();
    }

    public static boolean getLocalTurtleShellUpgradeEnabled() {
        ensureLocalCachesLoaded();
        return cachedTurtleShellUpgrade;
    }

    public static boolean isTurtleShellUpgradeEnabled(boolean isClientSide) {
        if (isClientSide) {
            Boolean synced = serverSyncedTurtleShellUpgrade;
            if (synced != null) {
                return synced;
            }
        }
        return getLocalTurtleShellUpgradeEnabled();
    }

    public static boolean getLocalCowMilkingCooldownEnabled() {
        ensureLocalCachesLoaded();
        return cachedCowMilkingCooldown;
    }

    public static boolean isCowMilkingCooldownEnabled(boolean isClientSide) {
        if (isClientSide) {
            Boolean synced = serverSyncedCowMilkingCooldown;
            if (synced != null) {
                return synced;
            }
        }
        return getLocalCowMilkingCooldownEnabled();
    }

    public static boolean getLocalMilkNutritionalValueEnabled() {
        ensureLocalCachesLoaded();
        return cachedMilkNutritionalValue;
    }

    public static boolean isMilkNutritionalValueEnabled(boolean isClientSide) {
        if (isClientSide) {
            Boolean synced = serverSyncedMilkNutritionalValue;
            if (synced != null) {
                return synced;
            }
        }
        return getLocalMilkNutritionalValueEnabled();
    }

    public static boolean getLocalAnvilReworkEnabled() {
        ensureLocalCachesLoaded();
        return cachedAnvilRework;
    }

    public static boolean isAnvilReworkEnabled(boolean isClientSide) {
        if (isClientSide) {
            Boolean synced = serverSyncedAnvilRework;
            if (synced != null) {
                return synced;
            }
        }
        return getLocalAnvilReworkEnabled();
    }

    public static boolean getEffectiveAnvilReworkEnabled() {
        Boolean synced = serverSyncedAnvilRework;
        return synced != null ? synced : getLocalAnvilReworkEnabled();
    }

    public static boolean getLocalEndLowGravityEnabled() {
        ensureLocalCachesLoaded();
        return cachedEndLowGravity;
    }

    public static boolean isEndLowGravityEnabled(boolean isClientSide) {
        if (isClientSide) {
            Boolean synced = serverSyncedEndLowGravity;
            if (synced != null) {
                return synced;
            }
        }
        return getLocalEndLowGravityEnabled();
    }

    public static double getLocalEndGravityMultiplier() {
        ensureLocalCachesLoaded();
        return cachedEndGravityMultiplier;
    }

    public static double getEndGravityMultiplier(boolean isClientSide) {
        if (isClientSide) {
            Double synced = serverSyncedEndGravityMultiplier;
            if (synced != null) {
                return synced;
            }
        }
        return getLocalEndGravityMultiplier();
    }

    /**
     * Single-read primitive getter returning the effective End gravity multiplier ({@code 1.0D} when disabled
     * or at unity) for per-entity and per-particle hot paths.
     */
    public static double getEffectiveEndGravityMultiplier(boolean isClientSide) {
        ensureLocalCachesLoaded();
        return isClientSide ? cachedClientEffectiveEndGravity : cachedLocalEffectiveEndGravity;
    }

    public static boolean getLocalRemoveGlowLichen() {
        ensureLocalCachesLoaded();
        return cachedRemoveGlowLichen;
    }

    public static boolean isRemoveGlowLichenEnabled(boolean isClientSide) {
        if (isClientSide) {
            Boolean synced = serverSyncedRemoveGlowLichen;
            if (synced != null) {
                return synced;
            }
        }
        return getLocalRemoveGlowLichen();
    }

    public static boolean getLocalRemovePhantoms() {
        ensureLocalCachesLoaded();
        return cachedRemovePhantoms;
    }

    public static boolean isRemovePhantomsEnabled(boolean isClientSide) {
        if (isClientSide) {
            Boolean synced = serverSyncedRemovePhantoms;
            if (synced != null) {
                return synced;
            }
        }
        return getLocalRemovePhantoms();
    }

    public static boolean getLocalModestMealsSwordBlockingStaminaEnabled() {
        ensureLocalCachesLoaded();
        return cachedModestMealsStamina;
    }

    public static boolean getLocalCavernsAndChasmsMiningSparksEnabled() {
        ensureLocalCachesLoaded();
        return cachedCavernsAndChasmsMiningSparks;
    }

    public static boolean getLocalNoExtraWeaponDurabilityLossEnabled() {
        ensureLocalCachesLoaded();
        return cachedNoExtraWeaponDurabilityLoss;
    }

    public static boolean isNoExtraWeaponDurabilityLossEnabled(boolean isClientSide) {
        if (isClientSide) {
            Boolean synced = serverSyncedNoExtraWeaponDurabilityLoss;
            if (synced != null) {
                return synced;
            }
        }
        return getLocalNoExtraWeaponDurabilityLossEnabled();
    }

    public static boolean getLocalShovelExtraKnockbackEnabled() {
        ensureLocalCachesLoaded();
        return cachedShovelExtraKnockback;
    }

    public static boolean isShovelExtraKnockbackEnabled(boolean isClientSide) {
        if (isClientSide) {
            Boolean synced = serverSyncedShovelExtraKnockback;
            if (synced != null) {
                return synced;
            }
        }
        return getLocalShovelExtraKnockbackEnabled();
    }

    public static boolean getEffectiveShovelExtraKnockbackEnabled() {
        Boolean synced = serverSyncedShovelExtraKnockback;
        return synced != null ? synced : getLocalShovelExtraKnockbackEnabled();
    }

    public static boolean getLocalHoeExtraReachEnabled() {
        ensureLocalCachesLoaded();
        return cachedHoeExtraReach;
    }

    public static boolean isHoeExtraReachEnabled(boolean isClientSide) {
        if (isClientSide) {
            Boolean synced = serverSyncedHoeExtraReach;
            if (synced != null) {
                return synced;
            }
        }
        return getLocalHoeExtraReachEnabled();
    }

    public static boolean getEffectiveHoeExtraReachEnabled() {
        Boolean synced = serverSyncedHoeExtraReach;
        return synced != null ? synced : getLocalHoeExtraReachEnabled();
    }

    public static double getLocalHoeAdditionalReach() {
        ensureLocalCachesLoaded();
        return cachedHoeAdditionalReach;
    }

    public static double getHoeAdditionalReach(boolean isClientSide) {
        if (isClientSide) {
            Double synced = serverSyncedHoeAdditionalReach;
            if (synced != null) {
                return synced;
            }
        }
        return getLocalHoeAdditionalReach();
    }

    public static double getEffectiveHoeAdditionalReach() {
        Double synced = serverSyncedHoeAdditionalReach;
        return synced != null ? synced : getLocalHoeAdditionalReach();
    }

    public static boolean getLocalPickaxeIgnoresArmorEnabled() {
        ensureLocalCachesLoaded();
        return cachedPickaxeIgnoresArmor;
    }

    public static boolean isPickaxeIgnoresArmorEnabled(boolean isClientSide) {
        if (isClientSide) {
            Boolean synced = serverSyncedPickaxeIgnoresArmor;
            if (synced != null) {
                return synced;
            }
        }
        return getLocalPickaxeIgnoresArmorEnabled();
    }

    public static boolean getEffectivePickaxeIgnoresArmorEnabled() {
        Boolean synced = serverSyncedPickaxeIgnoresArmor;
        return synced != null ? synced : getLocalPickaxeIgnoresArmorEnabled();
    }

    public static boolean getLocalPreventItemLossOnBreakEnabled() {
        ensureLocalCachesLoaded();
        return cachedPreventItemLossOnBreak;
    }

    public static boolean isPreventItemLossOnBreakEnabled(boolean isClientSide) {
        if (isClientSide) {
            Boolean synced = serverSyncedPreventItemLossOnBreak;
            if (synced != null) {
                return synced;
            }
        }
        return getLocalPreventItemLossOnBreakEnabled();
    }

    public static boolean getEffectivePreventItemLossOnBreakEnabled() {
        Boolean synced = serverSyncedPreventItemLossOnBreak;
        return synced != null ? synced : getLocalPreventItemLossOnBreakEnabled();
    }

    public static boolean isModestMealsSwordBlockingStaminaEnabled(boolean isClientSide) {
        if (isClientSide) {
            Boolean synced = serverSyncedModestMealsStamina;
            if (synced != null) {
                return synced;
            }
        }
        return getLocalModestMealsSwordBlockingStaminaEnabled();
    }

    public static void applyServerSync(
            boolean removeShieldBlockDelay,
            boolean requireCoalToEditSigns,
            boolean snowAboveClouds,
            boolean modestMealsStaminaOnSwordBlocking,
            boolean removeGlowLichen,
            boolean removePhantoms,
            boolean turtleScuteDrops,
            boolean turtleShellUpgrade,
            boolean cowMilkingCooldown,
            boolean milkNutritionalValue,
            boolean reworkAnvil,
            boolean endLowGravity,
            double endGravityMultiplier,
            boolean splineRailsEnabled,
            int splineRailMaxLength,
            boolean minecartMomentumPhysicsEnabled,
            boolean boatJumpingEnabled,
            boolean noExtraWeaponDurabilityLoss,
            boolean shovelExtraKnockback,
            boolean hoeExtraReach,
            double hoeAdditionalReach,
            boolean pickaxeIgnoresArmor,
            boolean preventItemLossOnBreak,
            boolean persistentSoil
    ) {
        serverSyncedRemoveShieldBlockDelay = removeShieldBlockDelay;
        serverSyncedRequireCoalToEditSigns = requireCoalToEditSigns;
        serverSyncedSnowAboveClouds = snowAboveClouds;
        serverSyncedModestMealsStamina = modestMealsStaminaOnSwordBlocking;
        serverSyncedRemoveGlowLichen = removeGlowLichen;
        serverSyncedRemovePhantoms = removePhantoms;
        serverSyncedTurtleScuteDrops = turtleScuteDrops;
        serverSyncedTurtleShellUpgrade = turtleShellUpgrade;
        serverSyncedCowMilkingCooldown = cowMilkingCooldown;
        serverSyncedMilkNutritionalValue = milkNutritionalValue;
        serverSyncedAnvilRework = reworkAnvil;
        serverSyncedEndLowGravity = endLowGravity;
        serverSyncedEndGravityMultiplier = EndGravityMath.sanitizeMultiplier(endGravityMultiplier);
        serverSyncedSplineRailsEnabled = splineRailsEnabled;
        serverSyncedSplineRailMaxLength = SplineCurve.sanitizeMaxLength(splineRailMaxLength);
        serverSyncedMinecartMomentumPhysicsEnabled = minecartMomentumPhysicsEnabled;
        serverSyncedBoatJumpingEnabled = boatJumpingEnabled;
        serverSyncedNoExtraWeaponDurabilityLoss = noExtraWeaponDurabilityLoss;
        serverSyncedShovelExtraKnockback = shovelExtraKnockback;
        serverSyncedHoeExtraReach = hoeExtraReach;
        serverSyncedHoeAdditionalReach = EquipmentHandlingHelper.sanitizeHoeAdditionalReach(hoeAdditionalReach);
        serverSyncedPickaxeIgnoresArmor = pickaxeIgnoresArmor;
        serverSyncedPreventItemLossOnBreak = preventItemLossOnBreak;
        serverSyncedPersistentSoil = persistentSoil;
        refreshEffectiveEndGravityCaches();
    }

    public static void clearServerSync() {
        serverSyncedRemoveShieldBlockDelay = null;
        serverSyncedRequireCoalToEditSigns = null;
        serverSyncedSnowAboveClouds = null;
        serverSyncedModestMealsStamina = null;
        serverSyncedRemoveGlowLichen = null;
        serverSyncedRemovePhantoms = null;
        serverSyncedTurtleScuteDrops = null;
        serverSyncedTurtleShellUpgrade = null;
        serverSyncedCowMilkingCooldown = null;
        serverSyncedMilkNutritionalValue = null;
        serverSyncedAnvilRework = null;
        serverSyncedEndLowGravity = null;
        serverSyncedEndGravityMultiplier = null;
        serverSyncedSplineRailsEnabled = null;
        serverSyncedSplineRailMaxLength = null;
        serverSyncedMinecartMomentumPhysicsEnabled = null;
        serverSyncedBoatJumpingEnabled = null;
        serverSyncedNoExtraWeaponDurabilityLoss = null;
        serverSyncedShovelExtraKnockback = null;
        serverSyncedHoeExtraReach = null;
        serverSyncedHoeAdditionalReach = null;
        serverSyncedPickaxeIgnoresArmor = null;
        serverSyncedPreventItemLossOnBreak = null;
        serverSyncedPersistentSoil = null;
        refreshEffectiveEndGravityCaches();
    }
}
