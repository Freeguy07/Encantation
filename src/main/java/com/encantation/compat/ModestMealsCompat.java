package com.encantation.compat;

import com.encantation.Encantation;
import com.encantation.config.EncantationConfig;
import com.encantation.milk.MilkMechanicsHelper;
import com.encantation.mixin.EncantationMixinPlugin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.util.FakePlayer;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public final class ModestMealsCompat {
    public static final String MOD_ID = "modest_meals";
    private static final String HEALTH_ADDITION_MERGE_KEY = "modest_meals:health_addition";
    private static final String STAMINA_ADDITION_MERGE_KEY = "modest_meals:stamina_addition";

    private static volatile Boolean loaded;
    private static volatile boolean initialized;
    private static volatile boolean available;

    private static volatile boolean milkTraitsInitialized;
    private static volatile boolean milkTraitsAvailable;
    private static volatile boolean foodValuesTraitHookActive;

    private static MethodHandle staminaApiIsEnabled;
    private static MethodHandle staminaApiIsExhausted;
    private static volatile MethodHandle staminaApiRestore;
    private static MethodHandle modConfigGet;
    private static MethodHandle shieldBlockingGetter;

    private static Class<?> healthAdditionTraitClass;
    private static Class<?> staminaAdditionTraitClass;
    private static MethodHandle suppressionsForItem;
    private static Object cachedMilkHealthTrait;
    private static Object cachedMilkStaminaTrait;
    private static List<Object> cachedDefaultMilkTraits;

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

    public static void markFoodValuesTraitHookActive() {
        if (!foodValuesTraitHookActive) {
            foodValuesTraitHookActive = true;
        }
    }

    public static boolean isFoodValuesTraitHookActive() {
        return (foodValuesTraitHookActive || EncantationMixinPlugin.isFoodValuesMixinApplied())
                && ensureMilkTraitsInitialized();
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

    /**
     * Appends Steak-equivalent health regeneration (8.0F health / 4 full hearts over 240 ticks)
     * and 2 full stamina bolts (4.0F half-bolts) to Modest Meals' effective traits for Milk Buckets,
     * unless already authored or explicitly suppressed by the user.
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    public static List augmentMilkTraits(ItemStack stack, List existingTraits) {
        if (stack == null
                || !MilkMechanicsHelper.isMilkBucket(stack)
                || !ensureMilkTraitsInitialized()) {
            return existingTraits;
        }

        try {
            Set<?> suppressed = suppressionsForItem != null
                    ? (Set<?>) suppressionsForItem.invokeExact(stack.getItem())
                    : Set.of();

            boolean hasHealth = suppressed != null && suppressed.contains(HEALTH_ADDITION_MERGE_KEY);
            boolean hasStamina = suppressed != null && suppressed.contains(STAMINA_ADDITION_MERGE_KEY);
            boolean emptyExisting = existingTraits == null || existingTraits.isEmpty();
            if (!emptyExisting) {
                for (Object trait : existingTraits) {
                    if (healthAdditionTraitClass.isInstance(trait)) {
                        hasHealth = true;
                    } else if (staminaAdditionTraitClass.isInstance(trait)) {
                        hasStamina = true;
                    }
                }
            }

            if (hasHealth && hasStamina) {
                return existingTraits;
            }
            if (emptyExisting && !hasHealth && !hasStamina) {
                return cachedDefaultMilkTraits;
            }

            List augmented = emptyExisting ? new ArrayList<>(2) : new ArrayList<>(existingTraits.size() + 2);
            if (!emptyExisting) {
                augmented.addAll(existingTraits);
            }
            if (!hasHealth) {
                augmented.add(cachedMilkHealthTrait);
            }
            if (!hasStamina) {
                augmented.add(cachedMilkStaminaTrait);
            }
            return augmented;
        } catch (Throwable throwable) {
            milkTraitsAvailable = false;
            Encantation.LOGGER.warn("Failed to augment Modest Meals milk traits; falling back to direct stamina restore.", throwable);
            return existingTraits;
        }
    }

    /**
     * Direct fallback stamina restore used only if Modest Meals is loaded but FoodValues trait injection is unavailable.
     */
    public static void restoreMilkStaminaFallback(Player player, float halfBolts) {
        if (player == null
                || halfBolts <= 0.0F
                || player.level().isClientSide()
                || !isLoaded()
                || !ensureInitialized()) {
            return;
        }
        MethodHandle restoreHandle = staminaApiRestore;
        if (restoreHandle == null) {
            return;
        }
        try {
            if ((boolean) staminaApiIsEnabled.invokeExact()) {
                restoreHandle.invokeExact(player, halfBolts);
            }
        } catch (Throwable throwable) {
            staminaApiRestore = null;
            Encantation.LOGGER.warn("Failed to restore Modest Meals stamina on milk consumption.", throwable);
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
                try {
                    staminaApiRestore = lookup.findStatic(
                            staminaApiClass,
                            "restore",
                            MethodType.methodType(void.class, Player.class, float.class)
                    );
                } catch (NoSuchMethodException | IllegalAccessException ignored) {
                    staminaApiRestore = null;
                }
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

    private static boolean ensureMilkTraitsInitialized() {
        if (milkTraitsInitialized) {
            return milkTraitsAvailable;
        }
        synchronized (ModestMealsCompat.class) {
            if (milkTraitsInitialized) {
                return milkTraitsAvailable;
            }
            try {
                MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                healthAdditionTraitClass = Class.forName("com.evandev.modest_meals.trait.impl.HealthAdditionTrait");
                staminaAdditionTraitClass = Class.forName("com.evandev.modest_meals.trait.impl.StaminaAdditionTrait");

                MethodHandle healthAdditionTraitCtor = lookup.findConstructor(
                        healthAdditionTraitClass,
                        MethodType.methodType(void.class, float.class, int.class)
                ).asType(MethodType.methodType(Object.class, float.class, int.class));

                MethodHandle staminaAdditionTraitCtor = lookup.findConstructor(
                        staminaAdditionTraitClass,
                        MethodType.methodType(void.class, float.class)
                ).asType(MethodType.methodType(Object.class, float.class));

                cachedMilkHealthTrait = healthAdditionTraitCtor.invokeExact(
                        MilkMechanicsHelper.MODEST_MEALS_MILK_HEALTH,
                        MilkMechanicsHelper.MODEST_MEALS_MILK_DIGEST_TICKS
                );
                cachedMilkStaminaTrait = staminaAdditionTraitCtor.invokeExact(
                        MilkMechanicsHelper.MODEST_MEALS_MILK_STAMINA
                );
                cachedDefaultMilkTraits = List.of(cachedMilkHealthTrait, cachedMilkStaminaTrait);

                try {
                    Class<?> traitManagerClass = Class.forName("com.evandev.modest_meals.trait.FoodTraitManager");
                    suppressionsForItem = lookup.findStatic(
                            traitManagerClass,
                            "suppressionsFor",
                            MethodType.methodType(Set.class, Item.class)
                    );
                } catch (Throwable ignored) {
                    suppressionsForItem = null;
                }

                milkTraitsAvailable = true;
            } catch (Throwable throwable) {
                milkTraitsAvailable = false;
                Encantation.LOGGER.warn(
                        "Modest Meals is loaded, but HealthAdditionTrait/StaminaAdditionTrait hooks were not found; falling back to direct stamina restore.",
                        throwable
                );
            } finally {
                milkTraitsInitialized = true;
            }
            return milkTraitsAvailable;
        }
    }
}
