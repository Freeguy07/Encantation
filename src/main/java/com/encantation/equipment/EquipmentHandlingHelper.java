package com.encantation.equipment;

import com.encantation.Encantation;
import com.encantation.config.EncantationConfig;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.HoeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.ShovelItem;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.Tags;
import org.jetbrains.annotations.Nullable;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class EquipmentHandlingHelper {
    public static final boolean DEFAULT_NO_EXTRA_WEAPON_DURABILITY_LOSS = true;
    public static final boolean DEFAULT_SHOVEL_EXTRA_KNOCKBACK = true;
    public static final double SHOVEL_KNOCKBACK_MULTIPLIER = 1.5D;
    public static final boolean DEFAULT_HOE_EXTRA_REACH = true;
    public static final double DEFAULT_HOE_ADDITIONAL_REACH = 3.0D;
    public static final double MIN_HOE_ADDITIONAL_REACH = 0.0D;
    public static final double MAX_HOE_ADDITIONAL_REACH = 16.0D;
    public static final boolean DEFAULT_PICKAXE_IGNORES_ARMOR = true;

    public static final ResourceLocation HOE_ENTITY_REACH_MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "hoe_entity_reach");
    public static final ResourceLocation HOE_BLOCK_REACH_MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "hoe_block_reach");

    private static final ThreadLocal<Integer> ENEMY_HIT_DEPTH = ThreadLocal.withInitial(() -> 0);

    private EquipmentHandlingHelper() {
    }

    public static void enterEnemyHit() {
        ENEMY_HIT_DEPTH.set(ENEMY_HIT_DEPTH.get() + 1);
    }

    public static void exitEnemyHit() {
        int next = ENEMY_HIT_DEPTH.get() - 1;
        if (next <= 0) {
            ENEMY_HIT_DEPTH.remove();
        } else {
            ENEMY_HIT_DEPTH.set(next);
        }
    }

    public static boolean isInEnemyHit() {
        return ENEMY_HIT_DEPTH.get() > 0;
    }

    public static double sanitizeHoeAdditionalReach(double value) {
        if (!Double.isFinite(value)) {
            return DEFAULT_HOE_ADDITIONAL_REACH;
        }
        return Math.max(MIN_HOE_ADDITIONAL_REACH, Math.min(MAX_HOE_ADDITIONAL_REACH, value));
    }

    public static String formatReachValue(double value) {
        double sanitized = sanitizeHoeAdditionalReach(value);
        BigDecimal bd = BigDecimal.valueOf(sanitized)
                .setScale(2, RoundingMode.HALF_UP)
                .stripTrailingZeros();
        if (bd.compareTo(BigDecimal.ZERO) == 0) {
            return "0";
        }
        return bd.toPlainString();
    }

    /**
     * Suppresses vanilla's 2x durability penalty when non-weapons (axes, pickaxes, shovels, hoes,
     * and modded tools) are used to attack entities while leaving 1-point and custom multi-point costs intact.
     */
    public static int resolveEnemyHitDurabilityDamage(int amount, boolean enabled) {
        if (enabled && amount == 2) {
            return 1;
        }
        return amount;
    }

    public static double scaleShovelKnockback(double strength, boolean enabled) {
        if (!enabled || strength <= 0.0D) {
            return strength;
        }
        return strength * SHOVEL_KNOCKBACK_MULTIPLIER;
    }

    public static boolean isShovel(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty() || BrokenItemHelper.isBroken(stack)) {
            return false;
        }
        return stack.is(ItemTags.SHOVELS)
                || stack.getItem() instanceof ShovelItem
                || stack.canPerformAction(ItemAbilities.SHOVEL_DIG);
    }

    public static boolean isHoe(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty() || BrokenItemHelper.isBroken(stack)) {
            return false;
        }
        return stack.is(ItemTags.HOES)
                || stack.getItem() instanceof HoeItem
                || stack.canPerformAction(ItemAbilities.HOE_DIG);
    }

    public static boolean isPickaxe(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty() || BrokenItemHelper.isBroken(stack)) {
            return false;
        }
        return stack.is(ItemTags.PICKAXES)
                || stack.getItem() instanceof PickaxeItem
                || stack.canPerformAction(ItemAbilities.PICKAXE_DIG);
    }

    public static boolean isDirectMeleeWeaponDamage(@Nullable DamageSource source) {
        if (source == null || !source.isDirect()) {
            return false;
        }
        return !source.is(DamageTypes.THORNS)
                && !source.is(DamageTypeTags.IS_PROJECTILE)
                && !source.is(DamageTypeTags.IS_EXPLOSION)
                && !source.is(DamageTypeTags.IS_FIRE)
                && !source.is(DamageTypeTags.IS_LIGHTNING)
                && !source.is(DamageTypeTags.IS_FALL)
                && !source.is(DamageTypeTags.IS_DROWNING)
                && !source.is(DamageTypeTags.IS_FREEZING)
                && !source.is(Tags.DamageTypes.IS_MAGIC)
                && !source.is(Tags.DamageTypes.IS_TECHNICAL);
    }

    public static boolean isShovelMeleeAttack(@Nullable DamageSource source, boolean isClientSide) {
        if (!EncantationConfig.isShovelExtraKnockbackEnabled(isClientSide) || !isDirectMeleeWeaponDamage(source)) {
            return false;
        }
        return isShovel(source.getWeaponItem());
    }

    public static boolean shouldIgnoreArmor(@Nullable DamageSource source, boolean isClientSide) {
        if (!EncantationConfig.isPickaxeIgnoresArmorEnabled(isClientSide) || !isDirectMeleeWeaponDamage(source)) {
            return false;
        }
        return isPickaxe(source.getWeaponItem());
    }

    public static void syncHoeReachModifiers(Player player) {
        boolean isClient = player.level().isClientSide();
        boolean active = EncantationConfig.isHoeExtraReachEnabled(isClient) && isHoe(player.getMainHandItem());
        double bonus = active ? EncantationConfig.getHoeAdditionalReach(isClient) : 0.0D;
        syncReachModifier(player.getAttribute(Attributes.ENTITY_INTERACTION_RANGE), HOE_ENTITY_REACH_MODIFIER_ID, bonus);
        syncReachModifier(player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE), HOE_BLOCK_REACH_MODIFIER_ID, bonus);
    }

    private static void syncReachModifier(@Nullable AttributeInstance instance, ResourceLocation id, double bonus) {
        if (instance == null) {
            return;
        }
        AttributeModifier existing = instance.getModifier(id);
        if (bonus <= 1.0E-6D) {
            if (existing != null) {
                instance.removeModifier(id);
            }
            return;
        }
        if (existing != null && Math.abs(existing.amount() - bonus) <= 1.0E-6D) {
            return;
        }
        if (existing != null) {
            instance.removeModifier(id);
        }
        instance.addTransientModifier(new AttributeModifier(id, bonus, AttributeModifier.Operation.ADD_VALUE));
    }
}
