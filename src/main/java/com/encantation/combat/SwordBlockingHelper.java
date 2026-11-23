package com.encantation.combat;

import com.encantation.Encantation;
import com.encantation.tag.ModTags;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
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
    public static final double SLOWDOWN_AMOUNT = -0.25D;

    public static final ResourceLocation SWORD_BLOCKING_SLOWDOWN_ID =
            ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "sword_blocking_slowdown");

    public static final AttributeModifier SWORD_BLOCKING_SLOWDOWN = new AttributeModifier(
            SWORD_BLOCKING_SLOWDOWN_ID,
            SLOWDOWN_AMOUNT,
            AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL
    );

    private SwordBlockingHelper() {
    }

    public static boolean canSwordBlock(ItemStack stack) {
        return !stack.isEmpty() && stack.is(ModTags.Items.SWORD_CAN_BLOCK);
    }

    public static boolean isSwordBlocking(LivingEntity entity) {
        return entity.isUsingItem()
                && entity.getUseItemRemainingTicks() > 0
                && canSwordBlock(entity.getUseItem());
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
        if (offhand.isEmpty() || canSwordBlock(offhand)) {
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

    public static void hurtBlockingSword(Player player, float blockedDamage) {
        int durabilityDamage = Mth.ceil(blockedDamage);
        if (durabilityDamage <= 0 || !(player.level() instanceof ServerLevel serverLevel)) {
            return;
        }

        InteractionHand hand = player.getUsedItemHand();
        ItemStack blockingSword = player.getUseItem();
        ItemStack originalSword = blockingSword.copy();
        EquipmentSlot slot = LivingEntity.getSlotForHand(hand);

        blockingSword.hurtAndBreak(durabilityDamage, serverLevel, player, item -> {
            player.onEquippedItemBroken(item, slot);
            EventHooks.onPlayerDestroyItem(player, originalSword, hand);
            player.stopUsingItem();
        });

        if (blockingSword.isEmpty()) {
            player.setItemSlot(slot, ItemStack.EMPTY);
            updateSlowdownModifier(player);
        }
    }

    public static void updateSlowdownModifier(Player player) {
        AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) {
            return;
        }

        boolean blocking = isSwordBlocking(player);
        if (blocking) {
            if (!speed.hasModifier(SWORD_BLOCKING_SLOWDOWN_ID)) {
                speed.addTransientModifier(SWORD_BLOCKING_SLOWDOWN);
            }
            if (player.isSprinting()) {
                player.setSprinting(false);
            }
        } else if (speed.hasModifier(SWORD_BLOCKING_SLOWDOWN_ID)) {
            speed.removeModifier(SWORD_BLOCKING_SLOWDOWN_ID);
        }
    }
}
