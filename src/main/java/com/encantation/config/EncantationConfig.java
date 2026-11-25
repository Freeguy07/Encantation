package com.encantation.config;

import com.encantation.weather.CloudNoiseSettings;
import com.encantation.weather.CloudNoiseType;
import net.neoforged.neoforge.common.ModConfigSpec;

public final class EncantationConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue REMOVE_SHIELD_BLOCK_DELAY;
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
    public static final ModConfigSpec.BooleanValue REAL_CELESTIAL_STARS;
    public static final ModConfigSpec.DoubleValue OBSERVER_LATITUDE;
    public static final ModConfigSpec.DoubleValue OBSERVER_LONGITUDE;
    public static final ModConfigSpec.BooleanValue PREVENT_BEDS_FROM_SETTING_RESPAWN_POINT;
    public static final ModConfigSpec.BooleanValue MODEST_MEALS_STAMINA_ON_SWORD_BLOCKING;

    private static final boolean DEFAULT_ENABLE_DAILY_WEATHER_CYCLE = true;
    private static final int DEFAULT_WEATHER_CLEAR_WEIGHT = 65;
    private static final int DEFAULT_WEATHER_SUNNY_WEIGHT = 30;
    private static final int DEFAULT_WEATHER_CLOUDY_WEIGHT = 15;
    private static final int DEFAULT_WEATHER_RAIN_WEIGHT = 25;
    private static final int DEFAULT_WEATHER_THUNDER_WEIGHT = 10;
    private static final double DEFAULT_RAIN_AFTER_RAIN_WEIGHT_MULTIPLIER = 0.7D;
    private static final double DEFAULT_THUNDER_AFTER_RAIN_WEIGHT_MULTIPLIER = 3.0D;
    private static final int DEFAULT_WEATHER_FORECAST_DAYS = 7;
    private static final int DEFAULT_WEATHER_FORECAST_PERMISSION_LEVEL = 0;
    private static final boolean DEFAULT_SNOW_ABOVE_CLOUDS = true;
    private static final boolean DEFAULT_BIOME_COLORED_RAIN = true;
    private static final boolean DEFAULT_GRADIENT_CLOUDS = true;
    private static final boolean DEFAULT_NOISE_CLOUDS = true;
    private static final boolean DEFAULT_WEATHER_CLOUD_COVERAGE = true;
    private static final boolean DEFAULT_REAL_CELESTIAL_STARS = true;
    private static final double DEFAULT_OBSERVER_LATITUDE = 40.0D;
    private static final double DEFAULT_OBSERVER_LONGITUDE = 0.0D;
    private static final boolean DEFAULT_PREVENT_BEDS_FROM_SETTING_RESPAWN_POINT = false;

    private static volatile Boolean serverSyncedRemoveShieldBlockDelay;
    private static volatile Boolean serverSyncedRequireCoalToEditSigns;
    private static volatile Boolean serverSyncedSnowAboveClouds;
    private static volatile Boolean serverSyncedModestMealsStamina;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();

        builder.comment("Combat mechanics settings").push("combat");

        REMOVE_SHIELD_BLOCK_DELAY = builder
                .comment("If true, removes the vanilla 5-tick (0.25s) warm-up delay before shields block incoming damage.")
                .define("remove_shield_block_delay", true);

        builder.pop();

        builder.comment("Sign mechanics settings").push("signs");

        REQUIRE_COAL_TO_EDIT_SIGNS = builder
                .comment("If true, editing signs requires holding coal or charcoal (either when right-clicking a sign or in the other hand when placing one).")
                .define("require_coal_to_edit_signs", true);

        CONSUME_COAL_ON_SIGN_EDIT = builder
                .comment("If true (and require_coal_to_edit_signs is enabled), consumes one coal or charcoal after editing a sign when text is written.")
                .define("consume_coal_on_sign_edit", true);

        builder.pop();

        builder.comment("Weather mechanics settings").push("weather");

        ENABLE_DAILY_WEATHER_CYCLE = builder
                .comment("Master toggle. If true, replaces vanilla random weather with a day-by-day weather cycle (time 0 to 24000) and prevents sleeping from resetting weather.")
                .define("enable_daily_weather_cycle", DEFAULT_ENABLE_DAILY_WEATHER_CYCLE);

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
                .comment("Multiplier applied to rain_weight when the previous day was Rain (e.g. 0.7 reduces consecutive rain weight by 30%).")
                .defineInRange("rain_after_rain_weight_multiplier", DEFAULT_RAIN_AFTER_RAIN_WEIGHT_MULTIPLIER, 0.0D, 100.0D);

        THUNDER_AFTER_RAIN_WEIGHT_MULTIPLIER = builder
                .comment("Multiplier applied to thunder_weight when the previous day was Rain (e.g. 3.0 turns 65/25/10 weights into 65/17.5/30 with default rain_after_rain_weight_multiplier).")
                .defineInRange("thunder_after_rain_weight_multiplier", DEFAULT_THUNDER_AFTER_RAIN_WEIGHT_MULTIPLIER, 0.0D, 100.0D);

        WEATHER_FORECAST_DAYS = builder
                .comment("Number of upcoming days displayed by /weather forecast.")
                .defineInRange("forecast_days", DEFAULT_WEATHER_FORECAST_DAYS, 1, 30);

        WEATHER_FORECAST_PERMISSION_LEVEL = builder
                .comment("Minimum permission level required to run /weather forecast (0 = all players, 2 = operators).")
                .defineInRange("forecast_permission_level", DEFAULT_WEATHER_FORECAST_PERMISSION_LEVEL, 0, 4);

        SNOW_ABOVE_CLOUDS = builder
                .comment("Master toggle for height-based weather. If true, rain cuts off and fades out at the cloud layer height and is replaced by snow up to the world build height limit during rain and thunder.")
                .define("snow_above_clouds", DEFAULT_SNOW_ABOVE_CLOUDS);

        BIOME_COLORED_RAIN = builder
                .comment("Master toggle. If true, falling rain and rain splash particles match the local biome's water color.")
                .define("biome_colored_rain", DEFAULT_BIOME_COLORED_RAIN);

        GRADIENT_CLOUDS = builder
                .comment("Master toggle. If true, replaces vanilla clouds with taller volumetric clouds featuring a camera-relative vertical alpha gradient, sky/fog blending, and smooth horizon fade-out.")
                .define("gradient_clouds", DEFAULT_GRADIENT_CLOUDS);

        NOISE_CLOUDS = builder
                .comment("Master toggle. If true, generates blocky clouds procedurally from infinite 3D noise instead of clouds.png (works with both Gradient Clouds and vanilla-style blocky clouds). Edit live in-game via the Cloud Noise config tab or press K.")
                .define("noise_clouds", DEFAULT_NOISE_CLOUDS);

        WEATHER_CLOUD_COVERAGE = builder
                .comment("If true, dynamically adjusts cloud coverage based on current Overworld weather (Sunny 0.0, Clear 0.25, Cloudy 0.5, Rain 0.5, Thunder 1.0).")
                .define("weather_cloud_coverage", DEFAULT_WEATHER_CLOUD_COVERAGE);

        builder.comment("Procedural blocky cloud noise settings (opens the live Cloud Noise Editor in-game)").push("cloud_noise");

        CLOUD_NOISE_TYPE = builder
                .comment("Noise algorithm used to generate cloud formations: VANILLA, PERLIN, SIMPLEX, RIDGED, BILLOW, or CELLULAR.")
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

        builder.comment("Celestial sphere and night sky settings").push("sky");

        REAL_CELESTIAL_STARS = builder
                .comment("If true, replaces vanilla random stars with real stars from the Yale Bright Star Catalog (BSC5), each rendered as an individual shimmering square.")
                .define("real_celestial_stars", DEFAULT_REAL_CELESTIAL_STARS);

        OBSERVER_LATITUDE = builder
                .comment("Observer latitude in degrees (-90 = South Pole, 0 = Equator, +90 = North Pole). Controls the tilt of the celestial sphere and pole star altitude.")
                .defineInRange("observer_latitude", DEFAULT_OBSERVER_LATITUDE, -90.0D, 90.0D);

        OBSERVER_LONGITUDE = builder
                .comment("Observer longitude in degrees (-180 West to +180 East). Rotates the celestial sphere to match your longitudinal sky.")
                .defineInRange("observer_longitude", DEFAULT_OBSERVER_LONGITUDE, -180.0D, 180.0D);

        builder.pop();

        builder.comment("Respawn mechanics settings").push("respawn");

        PREVENT_BEDS_FROM_SETTING_RESPAWN_POINT = builder
                .comment("If true, interacting with or sleeping in beds will not set the player's respawn point.")
                .define("prevent_beds_from_setting_respawn_point", DEFAULT_PREVENT_BEDS_FROM_SETTING_RESPAWN_POINT);

        builder.pop();

        builder.comment("Compatibility settings for other mods").push("compatibility");
        builder.comment("Modest Meals compatibility settings").push("modest_meals");

        MODEST_MEALS_STAMINA_ON_SWORD_BLOCKING = builder
                .comment("If true, blocking with a sword consumes stamina, mirroring Modest Meals' shield blocking stamina consumption.")
                .define("stamina_consumed_on_sword_blocking", true);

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
        return SPEC.isLoaded() ? SNOW_ABOVE_CLOUDS.get() : DEFAULT_SNOW_ABOVE_CLOUDS;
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
        return SPEC.isLoaded() ? BIOME_COLORED_RAIN.get() : DEFAULT_BIOME_COLORED_RAIN;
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

    public static boolean getLocalRealCelestialStarsEnabled() {
        return SPEC.isLoaded() ? REAL_CELESTIAL_STARS.get() : DEFAULT_REAL_CELESTIAL_STARS;
    }

    public static double getLocalObserverLatitude() {
        return SPEC.isLoaded() ? OBSERVER_LATITUDE.get() : DEFAULT_OBSERVER_LATITUDE;
    }

    public static double getLocalObserverLongitude() {
        return SPEC.isLoaded() ? OBSERVER_LONGITUDE.get() : DEFAULT_OBSERVER_LONGITUDE;
    }

    public static boolean getLocalPreventBedsFromSettingRespawnPoint() {
        return SPEC.isLoaded()
                ? PREVENT_BEDS_FROM_SETTING_RESPAWN_POINT.get()
                : DEFAULT_PREVENT_BEDS_FROM_SETTING_RESPAWN_POINT;
    }

    public static boolean getLocalModestMealsSwordBlockingStaminaEnabled() {
        return !SPEC.isLoaded() || MODEST_MEALS_STAMINA_ON_SWORD_BLOCKING.get();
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
            boolean modestMealsStaminaOnSwordBlocking
    ) {
        serverSyncedRemoveShieldBlockDelay = removeShieldBlockDelay;
        serverSyncedRequireCoalToEditSigns = requireCoalToEditSigns;
        serverSyncedSnowAboveClouds = snowAboveClouds;
        serverSyncedModestMealsStamina = modestMealsStaminaOnSwordBlocking;
    }

    public static void clearServerSync() {
        serverSyncedRemoveShieldBlockDelay = null;
        serverSyncedRequireCoalToEditSigns = null;
        serverSyncedSnowAboveClouds = null;
        serverSyncedModestMealsStamina = null;
    }
}
