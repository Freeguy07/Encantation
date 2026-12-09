package com.encantation.turtle;

import com.encantation.config.EncantationConfig;
import com.encantation.equipment.BrokenItemHelper;
import com.encantation.oxygen.OxygenMechanicsHelper;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Turtle;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.gameevent.GameEvent;
import net.neoforged.neoforge.common.ItemAbilities;

/**
 * Turtle upgrade mechanics:
 * <ul>
 *     <li>Killing adult turtles has a 1% chance to drop a Turtle Scute; killing baby turtles has a 50% chance.</li>
 *     <li>Brushing adult turtles with a Brush has a 10% chance per brush to shed a Turtle Scute.</li>
 *     <li>Wearing a Turtle Shell replaces vanilla's 10s Water Breathing with doubled oxygen (20 bubbles / 2 HUD rows)
 *         and prevents underwater bubble loss when taking hits.</li>
 * </ul>
 */
public final class TurtleUpgradeHelper {
    public static final float ADULT_KILL_SCUTE_CHANCE = 0.01F;
    public static final float BABY_KILL_SCUTE_CHANCE = 0.50F;
    public static final float ADULT_BRUSH_SCUTE_CHANCE = 0.10F;

    public static final int BRUSH_COOLDOWN_TICKS = 10;
    public static final int BRUSH_DURABILITY_COST = 1;

    public static final int TURTLE_SHELL_MAX_AIR_MULTIPLIER = 2;
    public static final int BUBBLES_PER_ROW = 10;

    public record HudBubbleLayout(int fullBubbles, int burstingBubbles, int visibleRows) {
        public int totalVisibleBubbles() {
            return this.fullBubbles + this.burstingBubbles;
        }
    }

    private TurtleUpgradeHelper() {
    }

    public static boolean shouldDropScuteOnKill(boolean isBaby, float roll) {
        if (!Float.isFinite(roll) || roll < 0.0F) {
            return false;
        }
        return roll < (isBaby ? BABY_KILL_SCUTE_CHANCE : ADULT_KILL_SCUTE_CHANCE);
    }

    public static boolean shouldDropScuteOnBrush(boolean isBaby, float roll) {
        if (isBaby || !Float.isFinite(roll) || roll < 0.0F) {
            return false;
        }
        return roll < ADULT_BRUSH_SCUTE_CHANCE;
    }

    public static int computeMaxAirSupply(int baseMaxAir, boolean wearingTurtleShell, boolean upgradeEnabled) {
        if (baseMaxAir <= 0 || !wearingTurtleShell || !upgradeEnabled) {
            return baseMaxAir;
        }
        return baseMaxAir * TURTLE_SHELL_MAX_AIR_MULTIPLIER;
    }

    /**
     * Adjusts air supply when equipping or unequipping a Turtle Shell:
     * <ul>
     *     <li>Clamps excess air down to {@code newMaxAir} when unequipping.</li>
     *     <li>Tops air immediately to {@code newMaxAir} when equipping on dry land with full normal air
     *         so the bubble bar doesn't briefly pop up on land.</li>
     *     <li>Preserves current air when equipping underwater (no free instant air).</li>
     * </ul>
     */
    public static int computeAirOnEquipmentChange(
            int currentAir,
            int oldMaxAir,
            int newMaxAir,
            boolean submergedInWater
    ) {
        if (newMaxAir <= 0) {
            return currentAir;
        }
        if (currentAir > newMaxAir) {
            return newMaxAir;
        }
        if (!submergedInWater && newMaxAir > oldMaxAir && currentAir >= oldMaxAir) {
            return newMaxAir;
        }
        return currentAir;
    }

    public static int computeHudFullBubbles(int airSupply, int maxAirSupply) {
        int clampedMax = Math.max(OxygenMechanicsHelper.AIR_TICKS_PER_BUBBLE, maxAirSupply);
        int clampedAir = Math.min(airSupply, clampedMax);
        if (clampedAir <= 0) {
            return 0;
        }
        return Math.max(0, Mth.ceil((double) (clampedAir - 2) / (double) OxygenMechanicsHelper.AIR_TICKS_PER_BUBBLE));
    }

    public static int computeHudTotalBubbles(int airSupply, int maxAirSupply) {
        int clampedMax = Math.max(OxygenMechanicsHelper.AIR_TICKS_PER_BUBBLE, maxAirSupply);
        int clampedAir = Math.min(airSupply, clampedMax);
        if (clampedAir <= 0) {
            return 0;
        }
        return Math.max(0, Mth.ceil((double) clampedAir / (double) OxygenMechanicsHelper.AIR_TICKS_PER_BUBBLE));
    }

    public static int computeHudVisibleRows(int totalVisibleBubbles) {
        return totalVisibleBubbles <= 0 ? 1 : ((totalVisibleBubbles - 1) / BUBBLES_PER_ROW) + 1;
    }

    /**
     * Computes multi-row HUD bubble counts using vanilla's 30-air-ticks-per-bubble scale
     * so 600 max air renders as 2 rows of 10 bubbles (top row draining first).
     */
    public static HudBubbleLayout computeHudBubbleLayout(int airSupply, int maxAirSupply) {
        int full = computeHudFullBubbles(airSupply, maxAirSupply);
        int total = computeHudTotalBubbles(airSupply, maxAirSupply);
        int bursting = Math.max(0, total - full);
        int visibleRows = computeHudVisibleRows(full + bursting);
        return new HudBubbleLayout(full, bursting, visibleRows);
    }

    public static boolean isWearingTurtleShell(Player player) {
        if (player == null || player.getInventory() == null) {
            return false;
        }
        ItemStack head = player.getItemBySlot(EquipmentSlot.HEAD);
        boolean isClient = player.level() != null && player.level().isClientSide();
        return head.is(Items.TURTLE_HELMET) && !BrokenItemHelper.isBroken(head, isClient);
    }

    public static int computePlayerMaxAirSupply(Player player, int baseMaxAir) {
        if (player == null || baseMaxAir <= 0) {
            return baseMaxAir;
        }
        boolean isClient = player.level() != null && player.level().isClientSide();
        if (!EncantationConfig.isTurtleShellUpgradeEnabled(isClient)) {
            return baseMaxAir;
        }
        return isWearingTurtleShell(player) ? baseMaxAir * TURTLE_SHELL_MAX_AIR_MULTIPLIER : baseMaxAir;
    }

    public static boolean preventsHitOxygenLoss(Player player) {
        if (player == null) {
            return false;
        }
        boolean isClient = player.level() != null && player.level().isClientSide();
        return EncantationConfig.isTurtleShellUpgradeEnabled(isClient) && isWearingTurtleShell(player);
    }

    public static boolean shouldReplaceVanillaWaterBreathing(Player player) {
        if (player == null) {
            return false;
        }
        boolean isClient = player.level() != null && player.level().isClientSide();
        return EncantationConfig.isTurtleShellUpgradeEnabled(isClient);
    }

    public static void handleHeadEquipmentChange(Player player, ItemStack fromStack, ItemStack toStack) {
        if (player == null || player.level().isClientSide()) {
            return;
        }
        boolean wasTurtle = fromStack.is(Items.TURTLE_HELMET) && !BrokenItemHelper.isBroken(fromStack, false);
        boolean isTurtle = toStack.is(Items.TURTLE_HELMET) && !BrokenItemHelper.isBroken(toStack, false);
        if (wasTurtle == isTurtle) {
            return;
        }
        boolean upgradeEnabled = EncantationConfig.getLocalTurtleShellUpgradeEnabled();
        int baseMax = OxygenMechanicsHelper.VANILLA_BASE_MAX_AIR;
        int oldMax = computeMaxAirSupply(baseMax, wasTurtle, upgradeEnabled);
        int newMax = player.getMaxAirSupply();
        boolean submerged = player.isEyeInFluid(FluidTags.WATER);
        int currentAir = player.getAirSupply();
        int nextAir = computeAirOnEquipmentChange(currentAir, oldMax, newMax, submerged);
        if (nextAir != currentAir) {
            player.setAirSupply(nextAir);
        }
    }

    public static InteractionResult handleTurtleBrush(
            Player player,
            Turtle turtle,
            InteractionHand hand,
            ItemStack stack
    ) {
        if (player == null || turtle == null || !turtle.isAlive() || turtle.isBaby()) {
            return InteractionResult.PASS;
        }
        if (!stack.canPerformAction(ItemAbilities.BRUSH_BRUSH)) {
            return InteractionResult.PASS;
        }
        boolean isClient = player.level().isClientSide();
        if (!EncantationConfig.isTurtleScuteDropsEnabled(isClient)) {
            return InteractionResult.PASS;
        }
        if (player.getCooldowns().isOnCooldown(stack.getItem())) {
            return InteractionResult.CONSUME;
        }
        if (isClient) {
            return InteractionResult.SUCCESS;
        }

        player.getCooldowns().addCooldown(stack.getItem(), BRUSH_COOLDOWN_TICKS);
        stack.hurtAndBreak(BRUSH_DURABILITY_COST, player, LivingEntity.getSlotForHand(hand));
        turtle.gameEvent(GameEvent.ENTITY_INTERACT);

        if (shouldDropScuteOnBrush(false, turtle.getRandom().nextFloat())) {
            turtle.spawnAtLocation(new ItemStack(Items.TURTLE_SCUTE));
            turtle.playSound(SoundEvents.ARMADILLO_BRUSH);
        } else {
            turtle.playSound(SoundEvents.BRUSH_GENERIC);
        }
        return InteractionResult.CONSUME;
    }
}
