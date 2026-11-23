package com.encantation.config;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class EncantationConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue REMOVE_SHIELD_BLOCK_DELAY;
    public static final ModConfigSpec.BooleanValue MODEST_MEALS_STAMINA_ON_SWORD_BLOCKING;

    private static volatile Boolean serverSyncedRemoveShieldBlockDelay;
    private static volatile Boolean serverSyncedModestMealsStamina;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();

        builder.comment("Combat mechanics settings").push("combat");

        REMOVE_SHIELD_BLOCK_DELAY = builder
                .comment("If true, removes the vanilla 5-tick (0.25s) warm-up delay before shields block incoming damage.")
                .define("remove_shield_block_delay", true);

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

    public static void applyServerSync(boolean removeShieldBlockDelay, boolean modestMealsStaminaOnSwordBlocking) {
        serverSyncedRemoveShieldBlockDelay = removeShieldBlockDelay;
        serverSyncedModestMealsStamina = modestMealsStaminaOnSwordBlocking;
    }

    public static void clearServerSync() {
        serverSyncedRemoveShieldBlockDelay = null;
        serverSyncedModestMealsStamina = null;
    }
}
