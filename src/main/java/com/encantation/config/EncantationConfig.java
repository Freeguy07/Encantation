package com.encantation.config;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class EncantationConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue MODEST_MEALS_STAMINA_ON_SWORD_BLOCKING;

    private static volatile Boolean serverSyncedModestMealsStamina;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();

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

    public static void applyServerSync(boolean modestMealsStaminaOnSwordBlocking) {
        serverSyncedModestMealsStamina = modestMealsStaminaOnSwordBlocking;
    }

    public static void clearServerSync() {
        serverSyncedModestMealsStamina = null;
    }
}
