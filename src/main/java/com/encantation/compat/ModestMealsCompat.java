package com.encantation.compat;

import com.encantation.Encantation;
import com.encantation.config.EncantationConfig;
import net.minecraft.world.entity.player.Player;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.util.FakePlayer;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;

public final class ModestMealsCompat {
    public static final String MOD_ID = "modest_meals";

    private static volatile Boolean loaded;
    private static volatile boolean initialized;
    private static volatile boolean available;

    private static MethodHandle staminaApiIsEnabled;
    private static MethodHandle staminaApiIsExhausted;
    private static MethodHandle modConfigGet;
    private static MethodHandle shieldBlockingGetter;

    private ModestMealsCompat() {
    }

    public static boolean isLoaded() {
        Boolean cached = loaded;
        if (cached != null) {
            return cached;
        }
        ModList modList = ModList.get();
        if (modList == null) {
            return false;
        }
        boolean result = modList.isLoaded(MOD_ID);
        loaded = result;
        return result;
    }

    /**
     * Returns whether the player is allowed to start sword blocking under Modest Meals' stamina rules.
     * Mirrors Modest Meals' shield blocking exhaustion lockout while failing open if the mod is absent
     * or incompatible.
     */
    public static boolean canStartSwordBlocking(Player player) {
        if (player == null
                || !isLoaded()
                || !EncantationConfig.isModestMealsSwordBlockingStaminaEnabled(player.level().isClientSide())
                || player.isCreative()
                || player.isSpectator()
                || player instanceof FakePlayer) {
            return true;
        }

        if (!ensureInitialized()) {
            return true;
        }

        try {
            if (!(boolean) staminaApiIsEnabled.invokeExact()) {
                return true;
            }
            Object config = modConfigGet.invokeExact();
            if (config == null || !(boolean) shieldBlockingGetter.invokeExact(config)) {
                return true;
            }
            return !(boolean) staminaApiIsExhausted.invokeExact(player);
        } catch (Throwable throwable) {
            available = false;
            Encantation.LOGGER.warn("Failed to query Modest Meals stamina state; disabling sword-blocking exhaustion guard.", throwable);
            return true;
        }
    }

    private static boolean ensureInitialized() {
        if (initialized) {
            return available;
        }
        synchronized (ModestMealsCompat.class) {
            if (initialized) {
                return available;
            }
            try {
                MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                Class<?> staminaApiClass = Class.forName("com.evandev.modest_meals.api.StaminaApi");
                Class<?> modConfigClass = Class.forName("com.evandev.modest_meals.config.ModConfig");

                staminaApiIsEnabled = lookup.findStatic(
                        staminaApiClass,
                        "isEnabled",
                        MethodType.methodType(boolean.class)
                );
                staminaApiIsExhausted = lookup.findStatic(
                        staminaApiClass,
                        "isExhausted",
                        MethodType.methodType(boolean.class, Player.class)
                );
                modConfigGet = lookup.findStatic(
                        modConfigClass,
                        "get",
                        MethodType.methodType(modConfigClass)
                ).asType(MethodType.methodType(Object.class));

                Field shieldBlockingField = modConfigClass.getField("staminaShieldBlocking");
                shieldBlockingGetter = lookup.unreflectGetter(shieldBlockingField)
                        .asType(MethodType.methodType(boolean.class, Object.class));

                available = true;
            } catch (Throwable throwable) {
                available = false;
                Encantation.LOGGER.warn(
                        "Modest Meals is loaded, but compatible stamina API/config hooks were not found; skipping sword-blocking exhaustion guard.",
                        throwable
                );
            } finally {
                initialized = true;
            }
            return available;
        }
    }
}
