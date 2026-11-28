package com.encantation.milk;

import com.encantation.compat.ModestMealsCompat;
import com.encantation.config.EncantationConfig;
import com.encantation.registry.ModAttachments;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.MushroomCow;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.Foods;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.neoforged.fml.util.thread.EffectiveSide;

/**
 * Milking cooldown and milk nutritional value mechanics:
 * <ul>
 *     <li>Milking a Cow, Mooshroom (bucket or bowl), or Goat puts it on a 3-minute (3,600-tick) cooldown.</li>
 *     <li>Attempting to milk an animal on cooldown cancels milking, emits angry villager particles, and plays an angry moo/bleat.</li>
 *     <li>Drinking Milk restores Steak-equivalent food ({@link Foods#COOKED_BEEF}: 8 nutrition, 0.8F saturation modifier),
 *         and with Modest Meals installed also grants Steak's health regen (8 health points / 4 hearts over 12s) and 2 full stamina bolts (4.0F half-bolts).</li>
 * </ul>
 */
public final class MilkMechanicsHelper {
    public static final long MILK_COOLDOWN_TICKS = 3_600L;
    public static final int ANGRY_PARTICLE_COUNT = 5;

    public static final int MILK_NUTRITION = 8;
    public static final float MILK_SATURATION_MODIFIER = 0.8F;

    public static final float MODEST_MEALS_MILK_HEALTH = 8.0F;
    public static final int MODEST_MEALS_MILK_DIGEST_TICKS = 240;
    public static final float MODEST_MEALS_MILK_STAMINA = 4.0F;

    private MilkMechanicsHelper() {
    }

    public static boolean isOnMilkCooldown(long currentGameTime, long cooldownUntil) {
        return cooldownUntil > 0L && currentGameTime < cooldownUntil;
    }

    public static long computeCooldownUntil(long currentGameTime) {
        return Math.max(0L, currentGameTime) + MILK_COOLDOWN_TICKS;
    }

    public static long remainingCooldownTicks(long currentGameTime, long cooldownUntil) {
        if (!isOnMilkCooldown(currentGameTime, cooldownUntil)) {
            return 0L;
        }
        return cooldownUntil - currentGameTime;
    }

    public static boolean isMilkableAnimal(Entity entity) {
        if (!(entity instanceof Animal animal) || !animal.isAlive() || animal.isBaby()) {
            return false;
        }
        return animal instanceof Cow || animal instanceof Goat;
    }

    public static boolean isMilkingItemFor(Animal animal, ItemStack stack) {
        if (animal == null || stack == null || stack.isEmpty()) {
            return false;
        }
        if (stack.is(Items.BUCKET)) {
            return animal instanceof Cow || animal instanceof Goat;
        }
        if (stack.is(Items.BOWL)) {
            return animal instanceof MushroomCow;
        }
        return false;
    }

    public static boolean isMilkBucket(ItemStack stack) {
        return stack != null && stack.is(Items.MILK_BUCKET);
    }

    public static boolean isLogicalClient() {
        return EffectiveSide.get().isClient();
    }

    public static InteractionResult handleMilkInteraction(Player player, Animal animal, ItemStack heldStack) {
        if (player == null
                || !isMilkableAnimal(animal)
                || animal.getLeashHolder() == player
                || !isMilkingItemFor(animal, heldStack)) {
            return InteractionResult.PASS;
        }
        Level level = animal.level();
        if (!EncantationConfig.isCowMilkingCooldownEnabled(level.isClientSide())) {
            return InteractionResult.PASS;
        }

        long now = level.getGameTime();
        long cooldownUntil = animal.hasData(ModAttachments.MILK_COOLDOWN_UNTIL)
                ? animal.getData(ModAttachments.MILK_COOLDOWN_UNTIL)
                : 0L;
        if (isOnMilkCooldown(now, cooldownUntil)) {
            if (level instanceof ServerLevel serverLevel) {
                spawnAngryCooldownFeedback(serverLevel, animal);
            }
            return InteractionResult.sidedSuccess(level.isClientSide());
        }

        if (!level.isClientSide()) {
            animal.setData(ModAttachments.MILK_COOLDOWN_UNTIL, computeCooldownUntil(now));
        }
        return InteractionResult.PASS;
    }

    public static void applyMilkNutrition(LivingEntity entity) {
        if (!(entity instanceof Player player) || player.level().isClientSide()) {
            return;
        }
        if (!EncantationConfig.getLocalMilkNutritionalValueEnabled()) {
            return;
        }
        player.getFoodData().eat(Foods.COOKED_BEEF);
        if (ModestMealsCompat.isLoaded() && !ModestMealsCompat.isFoodValuesTraitHookActive()) {
            ModestMealsCompat.restoreMilkStaminaFallback(player, MODEST_MEALS_MILK_STAMINA);
        }
    }

    private static void spawnAngryCooldownFeedback(ServerLevel level, Animal animal) {
        RandomSource random = animal.getRandom();
        double halfWidth = animal.getBbWidth() * 0.5D;
        double halfHeight = animal.getBbHeight() * 0.5D;
        level.sendParticles(
                ParticleTypes.ANGRY_VILLAGER,
                animal.getX(),
                animal.getY() + halfHeight + 0.5D,
                animal.getZ(),
                ANGRY_PARTICLE_COUNT,
                halfWidth,
                halfHeight,
                halfWidth,
                0.02D
        );

        SoundEvent angrySound;
        float pitch;
        if (animal instanceof Goat goat) {
            angrySound = goat.isScreamingGoat() ? SoundEvents.GOAT_SCREAMING_HURT : SoundEvents.GOAT_HURT;
            pitch = 0.82F + random.nextFloat() * 0.12F;
        } else {
            angrySound = SoundEvents.COW_HURT;
            pitch = 0.78F + random.nextFloat() * 0.12F;
        }
        level.playSound(null, animal, angrySound, SoundSource.NEUTRAL, 0.85F, pitch);
    }
}
