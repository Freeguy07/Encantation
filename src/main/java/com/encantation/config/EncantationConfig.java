package com.encantation.config;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class EncantationConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue REMOVE_SHIELD_BLOCK_DELAY;
    public static final ModConfigSpec.BooleanValue REQUIRE_COAL_TO_EDIT_SIGNS;
    public static final ModConfigSpec.BooleanValue CONSUME_COAL_ON_SIGN_EDIT;
    public static final ModConfigSpec.BooleanValue ENABLE_DAILY_WEATHER_CYCLE;
    public static final ModConfigSpec.IntValue WEATHER_CLEAR_WEIGHT;
    public static final ModConfigSpec.IntValue WEATHER_RAIN_WEIGHT;
    public static final ModConfigSpec.IntValue WEATHER_THUNDER_WEIGHT;
    public static final ModConfigSpec.DoubleValue THUNDER_AFTER_RAIN_WEIGHT_MULTIPLIER;
    public static final ModConfigSpec.IntValue WEATHER_FORECAST_DAYS;
    public static final ModConfigSpec.IntValue WEATHER_FORECAST_PERMISSION_LEVEL;
    public static final ModConfigSpec.BooleanValue MODEST_MEALS_STAMINA_ON_SWORD_BLOCKING;

    private static volatile Boolean serverSyncedRemoveShieldBlockDelay;
    private static volatile Boolean serverSyncedRequireCoalToEditSigns;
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

        builder.comment("Day-by-day weather cycle settings").push("weather");

        ENABLE_DAILY_WEATHER_CYCLE = builder
                .comment("Master toggle. If true, replaces vanilla random weather with a day-by-day weather cycle (time 0 to 24000) and prevents sleeping from resetting weather.")
                .define("enable_daily_weather_cycle", true);

        WEATHER_CLEAR_WEIGHT = builder
                .comment("Relative weight for Clear weather (weights do not need to sum to 100).")
                .defineInRange("clear_weight", 65, 0, 10000);

        WEATHER_RAIN_WEIGHT = builder
                .comment("Relative weight for Rain weather (weights do not need to sum to 100).")
                .defineInRange("rain_weight", 25, 0, 10000);

        WEATHER_THUNDER_WEIGHT = builder
                .comment("Relative weight for Thunder weather (weights do not need to sum to 100). Thunder is always 0 weight if the previous day was Thunder.")
                .defineInRange("thunder_weight", 10, 0, 10000);

        THUNDER_AFTER_RAIN_WEIGHT_MULTIPLIER = builder
                .comment("Multiplier applied to thunder_weight when the previous day was Rain (e.g. 3.0 turns 65/25/10 weights into 65/25/30 = 25% thunder chance).")
                .defineInRange("thunder_after_rain_weight_multiplier", 3.0D, 0.0D, 100.0D);

        WEATHER_FORECAST_DAYS = builder
                .comment("Number of upcoming days displayed by /weather forecast.")
                .defineInRange("forecast_days", 7, 1, 30);

        WEATHER_FORECAST_PERMISSION_LEVEL = builder
                .comment("Minimum permission level required to run /weather forecast (0 = all players, 2 = operators).")
                .defineInRange("forecast_permission_level", 0, 0, 4);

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
        return !SPEC.isLoaded() || ENABLE_DAILY_WEATHER_CYCLE.get();
    }

    public static int getLocalWeatherClearWeight() {
        return SPEC.isLoaded() ? WEATHER_CLEAR_WEIGHT.get() : 65;
    }

    public static int getLocalWeatherRainWeight() {
        return SPEC.isLoaded() ? WEATHER_RAIN_WEIGHT.get() : 25;
    }

    public static int getLocalWeatherThunderWeight() {
        return SPEC.isLoaded() ? WEATHER_THUNDER_WEIGHT.get() : 10;
    }

    public static double getLocalThunderAfterRainWeightMultiplier() {
        return SPEC.isLoaded() ? THUNDER_AFTER_RAIN_WEIGHT_MULTIPLIER.get() : 3.0D;
    }

    public static int getLocalWeatherForecastDays() {
        return SPEC.isLoaded() ? WEATHER_FORECAST_DAYS.get() : 7;
    }

    public static int getLocalWeatherForecastPermissionLevel() {
        return SPEC.isLoaded() ? WEATHER_FORECAST_PERMISSION_LEVEL.get() : 0;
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
            boolean modestMealsStaminaOnSwordBlocking
    ) {
        serverSyncedRemoveShieldBlockDelay = removeShieldBlockDelay;
        serverSyncedRequireCoalToEditSigns = requireCoalToEditSigns;
        serverSyncedModestMealsStamina = modestMealsStaminaOnSwordBlocking;
    }

    public static void clearServerSync() {
        serverSyncedRemoveShieldBlockDelay = null;
        serverSyncedRequireCoalToEditSigns = null;
        serverSyncedModestMealsStamina = null;
    }
}
