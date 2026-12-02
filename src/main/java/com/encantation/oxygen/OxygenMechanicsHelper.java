package com.encantation.oxygen;

import com.encantation.config.EncantationConfig;
import com.encantation.turtle.TurtleUpgradeHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectUtil;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;

/**
 * Survival oxygen mechanics:
 * <ul>
 *     <li>Non-suffocation damage taken while submerged in water removes {@value #DAMAGE_LOSS_BUBBLES} oxygen bubbles.</li>
 *     <li>Filling an empty glass bottle with water while submerged restores {@value #BOTTLE_RESTORE_BUBBLES} oxygen bubbles.</li>
 * </ul>
 */
public final class OxygenMechanicsHelper {
    public static final int VANILLA_BASE_MAX_AIR = 300;
    public static final int TOTAL_HUD_BUBBLES = 10;
    public static final int AIR_TICKS_PER_BUBBLE = VANILLA_BASE_MAX_AIR / TOTAL_HUD_BUBBLES;
    public static final int DAMAGE_LOSS_BUBBLES = 2;
    public static final int BOTTLE_RESTORE_BUBBLES = 3;

    private OxygenMechanicsHelper() {
    }

    /**
     * Converts a bubble count into air supply ticks using vanilla's 30-ticks-per-bubble scale
     * (clamped to {@code maxAirSupply}), so 1 bubble stays 30 ticks even when a Turtle Shell
     * doubles max air to 20 bubbles (600 ticks).
     */
    public static int bubblesToAirTicks(int maxAirSupply, int bubbles) {
        if (maxAirSupply <= 0 || bubbles <= 0) {
            return 0;
        }
        return Math.min(maxAirSupply, bubbles * AIR_TICKS_PER_BUBBLE);
    }

    /**
     * Computes the new air supply after losing {@code bubblesLost} bubbles from a hit.
     * Clamps positive air at {@code 0} (preventing an immediate negative drowning double-hit)
     * while preserving an already-negative drowning countdown.
     */
    public static int applyDamageAirLoss(int currentAir, int maxAirSupply, int bubblesLost) {
        int loss = bubblesToAirTicks(maxAirSupply, bubblesLost);
        if (loss <= 0 || currentAir <= 0) {
            return currentAir;
        }
        return Math.max(0, currentAir - loss);
    }

    /**
     * Computes the new air supply after restoring {@code bubblesRestored} bubbles from filling
     * an empty glass bottle underwater. Restores from at least {@code 0} if mid-drowning and
     * clamps to {@code maxAirSupply}.
     */
    public static int applyBottleAirRestore(int currentAir, int maxAirSupply, int bubblesRestored) {
        if (maxAirSupply <= 0) {
            return currentAir;
        }
        int gain = bubblesToAirTicks(maxAirSupply, bubblesRestored);
        if (gain <= 0) {
            return Math.min(currentAir, maxAirSupply);
        }
        int baseAir = Math.max(0, currentAir);
        return Math.min(maxAirSupply, baseAir + gain);
    }

    public static boolean isSuffocationDamage(DamageSource source) {
        return source != null
                && (source.is(DamageTypes.DROWN)
                || source.is(DamageTypes.IN_WALL)
                || source.is(DamageTypes.CRAMMING));
    }

    public static boolean isSubmergedInWater(Player player) {
        return player != null && player.isEyeInFluid(FluidTags.WATER);
    }

    public static boolean canLoseOxygenUnderwater(Player player) {
        if (player == null || !player.isAlive() || player.isSpectator() || player.getAbilities().invulnerable) {
            return false;
        }
        if (!isSubmergedInWater(player)) {
            return false;
        }
        if (!player.canDrownInFluidType(player.getEyeInFluidType())
                || MobEffectUtil.hasWaterBreathing(player)
                || TurtleUpgradeHelper.preventsHitOxygenLoss(player)) {
            return false;
        }
        BlockPos eyePos = BlockPos.containing(player.getX(), player.getEyeY(), player.getZ());
        return !player.level().getBlockState(eyePos).is(Blocks.BUBBLE_COLUMN);
    }

    public static void onPlayerDamaged(
            Player player,
            DamageSource source,
            float actualDamage,
            float absorbedDamage
    ) {
        if (player == null || player.level().isClientSide()) {
            return;
        }
        if (actualDamage <= 0.0F && absorbedDamage <= 0.0F) {
            return;
        }
        if (!isSubmergedInWater(player)
                || !EncantationConfig.getLocalDamageReducesOxygenEnabled()
                || isSuffocationDamage(source)
                || !canLoseOxygenUnderwater(player)) {
            return;
        }

        int currentAir = player.getAirSupply();
        int maxAir = player.getMaxAirSupply();
        int nextAir = applyDamageAirLoss(currentAir, maxAir, DAMAGE_LOSS_BUBBLES);
        if (nextAir != currentAir) {
            player.setAirSupply(nextAir);
            spawnBubbleFeedback(player, 5);
        }
    }

    public static void onUnderwaterBottleFilled(Player player) {
        if (player == null || player.level().isClientSide()) {
            return;
        }
        if (!EncantationConfig.getLocalBottleRestoresOxygenUnderwaterEnabled()) {
            return;
        }
        if (!isSubmergedInWater(player)) {
            return;
        }

        int currentAir = player.getAirSupply();
        int maxAir = player.getMaxAirSupply();
        if (currentAir >= maxAir) {
            return;
        }

        int nextAir = applyBottleAirRestore(currentAir, maxAir, BOTTLE_RESTORE_BUBBLES);
        if (nextAir != currentAir) {
            player.setAirSupply(nextAir);
            spawnBubbleFeedback(player, 6);
        }
    }

    private static void spawnBubbleFeedback(Player player, int count) {
        if (player.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(
                    ParticleTypes.BUBBLE,
                    player.getX(),
                    player.getEyeY(),
                    player.getZ(),
                    count,
                    0.22D,
                    0.15D,
                    0.22D,
                    0.04D
            );
        }
    }
}
