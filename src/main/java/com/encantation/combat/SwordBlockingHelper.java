package com.encantation.combat;

import com.encantation.equipment.BrokenItemHelper;
import com.encantation.tag.ModTags;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.stats.Stats;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BoneMealItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.EnderEyeItem;
import net.minecraft.world.item.FireworkRocketItem;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.FlintAndSteelItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileItem;
import net.minecraft.world.item.UseAnim;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.EventHooks;

public final class SwordBlockingHelper {
    public static final int SWORD_BLOCK_DURATION = 72000;
    public static final float DAMAGE_MULTIPLIER = 0.5F;
    /**
     * Vanilla shield/item-use multiplies movement impulse by 0.20F (80% slowdown).
     * 0.70F yields a 30% slowdown while sword blocking.
     */
    public static final float SWORD_BLOCK_IMPULSE_MULTIPLIER = 0.70F;

    private SwordBlockingHelper() {
    }

    public static boolean canSwordBlock(ItemStack stack) {
        return !stack.isEmpty() && !BrokenItemHelper.isBroken(stack) && stack.is(ModTags.Items.SWORD_CAN_BLOCK);
    }

    public static boolean isBlockingItem(ItemStack stack) {
        return !stack.isEmpty()
                && !BrokenItemHelper.isBroken(stack)
                && (canSwordBlock(stack)
                || stack.canPerformAction(ItemAbilities.SHIELD_BLOCK)
                || stack.getUseAnimation() == UseAnim.BLOCK);
    }

    public static boolean isSwordBlocking(LivingEntity entity) {
        return entity.isUsingItem()
                && entity.getUseItemRemainingTicks() > 0
                && canSwordBlock(entity.getUseItem());
    }

    public static boolean isShieldBlocking(LivingEntity entity) {
        return entity.isBlocking();
    }

    public static boolean isBlocking(LivingEntity entity) {
        return entity.isUsingItem()
                && entity.getUseItemRemainingTicks() > 0
                && isBlockingItem(entity.getUseItem());
    }

    public static boolean isBlockingArm(LivingEntity entity, HumanoidArm arm) {
        if (!isSwordBlocking(entity)) {
            return false;
        }
        HumanoidArm usedArm = entity.getUsedItemHand() == InteractionHand.MAIN_HAND
                ? entity.getMainArm()
                : entity.getMainArm().getOpposite();
        return usedArm == arm;
    }

    public static boolean shouldYieldToOffhand(Player player, ItemStack offhand) {
        if (offhand.isEmpty() || canSwordBlock(offhand) || BrokenItemHelper.isBroken(offhand, player.level().isClientSide())) {
            return false;
        }
        if (offhand.canPerformAction(ItemAbilities.SHIELD_BLOCK)) {
            return true;
        }
        Item item = offhand.getItem();
        if (item instanceof BlockItem
                || item instanceof ProjectileItem
                || item instanceof BucketItem
                || item instanceof FishingRodItem
                || item instanceof FlintAndSteelItem
                || item instanceof BoneMealItem
                || item instanceof FireworkRocketItem
                || item instanceof EnderEyeItem) {
            return true;
        }
        FoodProperties food = offhand.getFoodProperties(player);
        if (food != null) {
            return player.canEat(food.canAlwaysEat());
        }
        return offhand.getUseDuration(player) > 0 || offhand.getUseAnimation() != UseAnim.NONE;
    }

    public static boolean isPiercingArrow(DamageSource source) {
        return source.getDirectEntity() instanceof AbstractArrow arrow && arrow.getPierceLevel() > 0;
    }

    public static boolean isBlockablePhysicalDamage(DamageSource source) {
        if (source.is(DamageTypeTags.BYPASSES_SHIELD)
                || source.is(DamageTypeTags.IS_FIRE)
                || source.is(DamageTypeTags.IS_EXPLOSION)
                || source.is(DamageTypeTags.IS_FALL)
                || source.is(DamageTypeTags.IS_LIGHTNING)
                || source.is(DamageTypeTags.IS_DROWNING)
                || source.is(DamageTypeTags.IS_FREEZING)
                || source.is(Tags.DamageTypes.IS_MAGIC)
                || source.is(Tags.DamageTypes.IS_TECHNICAL)) {
            return false;
        }
        if (source.getDirectEntity() == null && source.getEntity() == null) {
            return false;
        }
        return source.is(Tags.DamageTypes.IS_PHYSICAL)
                || source.is(DamageTypeTags.IS_PLAYER_ATTACK)
                || source.is(DamageTypes.SPIT);
    }

    public static void hurtBlockingItem(Player player, float blockedDamage) {
        int durabilityDamage = Mth.ceil(blockedDamage);
        if (durabilityDamage <= 0 || !(player.level() instanceof ServerLevel serverLevel)) {
            return;
        }

        InteractionHand hand = player.getUsedItemHand();
        ItemStack blockingItem = player.getUseItem();
        if (blockingItem.isEmpty()) {
            return;
        }
        ItemStack originalItem = blockingItem.copy();
        EquipmentSlot slot = LivingEntity.getSlotForHand(hand);

        if (originalItem.canPerformAction(ItemAbilities.SHIELD_BLOCK)) {
            player.awardStat(Stats.ITEM_USED.get(originalItem.getItem()));
        }

        blockingItem.hurtAndBreak(durabilityDamage, serverLevel, player, item -> {
            player.onEquippedItemBroken(item, slot);
            EventHooks.onPlayerDestroyItem(player, originalItem, hand);
            player.stopUsingItem();
        });

        if (blockingItem.isEmpty()) {
            player.setItemSlot(slot, ItemStack.EMPTY);
        }
    }

    public static void stopSprintingIfBlocking(Player player) {
        if (isBlocking(player) && player.isSprinting()) {
            player.setSprinting(false);
        }
    }
}
