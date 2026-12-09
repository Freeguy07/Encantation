package com.encantation.equipment;

import com.encantation.config.EncantationConfig;
import com.encantation.tag.ModTags;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.util.thread.EffectiveSide;
import org.jetbrains.annotations.Nullable;

/**
 * Elytra-style broken item state preventing eligible damageable items from being destroyed on break.
 * <p>
 * Eligible items freeze at {@code damageValue == maxDamage - 1} (1 durability remaining), lose their
 * tool/weapon/armor/usable functionality until repaired above 1 durability, and emit break sound and
 * action-bar feedback once on the transition into the broken state.
 */
public final class BrokenItemHelper {
    public static final boolean DEFAULT_PREVENT_ITEM_LOSS_ON_BREAK = true;

    public record DamageResolution(int clampedDamage, boolean alreadyBroken, boolean transitionedToBroken) {
    }

    private BrokenItemHelper() {
    }

    /**
     * Pure eligibility check for the broken-item freeze mechanic.
     */
    public static boolean isEligible(boolean enabled, boolean damageable, int maxDamage, boolean blacklisted) {
        return enabled && damageable && maxDamage > 1 && !blacklisted;
    }

    /**
     * Pure predicate returning whether {@code damageValue} represents the broken state (1 or fewer
     * durability remaining) for an item with {@code maxDamage > 1}.
     */
    public static boolean isBrokenDamage(int damageValue, int maxDamage) {
        return maxDamage > 1 && damageValue >= maxDamage - 1;
    }

    /**
     * Resolves durability damage against the broken-state freeze threshold ({@code maxDamage - 1})
     * using 64-bit arithmetic to avoid integer overflow on huge damage deltas.
     */
    public static DamageResolution resolveDurabilityDamage(int oldDamage, int delta, int maxDamage) {
        if (maxDamage <= 1 || delta <= 0) {
            return new DamageResolution(oldDamage + delta, false, false);
        }
        int brokenDamage = maxDamage - 1;
        if (oldDamage >= brokenDamage) {
            return new DamageResolution(brokenDamage, true, false);
        }
        long nextDamage = (long) oldDamage + (long) delta;
        if (nextDamage >= brokenDamage) {
            return new DamageResolution(brokenDamage, false, true);
        }
        return new DamageResolution((int) nextDamage, false, false);
    }

    public static boolean isEligible(@Nullable ItemStack stack, boolean isClientSide) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        if (!EncantationConfig.isPreventItemLossOnBreakEnabled(isClientSide)) {
            return false;
        }
        if (!stack.isDamageableItem()) {
            return false;
        }
        int maxDamage = stack.getMaxDamage();
        if (maxDamage <= 1) {
            return false;
        }
        return !stack.is(ModTags.Items.IGNORE_BROKEN_STATE);
    }

    public static boolean isEligible(@Nullable ItemStack stack) {
        return isEligible(stack, EffectiveSide.get().isClient());
    }

    public static boolean isBroken(@Nullable ItemStack stack, boolean isClientSide) {
        if (!isEligible(stack, isClientSide)) {
            return false;
        }
        return isBrokenDamage(stack.getDamageValue(), stack.getMaxDamage());
    }

    public static boolean isBroken(@Nullable ItemStack stack) {
        return isBroken(stack, EffectiveSide.get().isClient());
    }

    /**
     * Returns true for humanoid armor / elytra items whose right-click behavior only swaps equipment
     * into an armor slot (excluding offhand-slot {@link Equipable} items such as shields).
     */
    public static boolean isArmorEquipable(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        Equipable equipable = Equipable.get(stack);
        return equipable != null && equipable.getEquipmentSlot().getType() == EquipmentSlot.Type.HUMANOID_ARMOR;
    }

    /**
     * Plays the vanilla item break sound, shows a subtle action-bar notice to the owning player,
     * stops any active item-use gesture on the broken stack, and refreshes dynamic hand modifiers.
     */
    public static void notifyBrokenTransition(ItemStack stack, ServerLevel level, @Nullable LivingEntity entity) {
        if (entity != null) {
            if (!entity.isSilent()) {
                level.playSound(
                        null,
                        entity.getX(),
                        entity.getY(),
                        entity.getZ(),
                        stack.getBreakingSound(),
                        entity.getSoundSource(),
                        0.8F,
                        0.8F + level.random.nextFloat() * 0.4F
                );
            }
            if (entity.isUsingItem() && entity.getUseItem() == stack) {
                entity.stopUsingItem();
            }
            if (entity instanceof ServerPlayer player) {
                player.displayClientMessage(
                        Component.translatable("encantation.broken_item.broke", stack.getHoverName())
                                .withStyle(ChatFormatting.RED),
                        true
                );
            }
            if (entity instanceof Player player) {
                EquipmentHandlingHelper.syncHoeReachModifiers(player);
            }
        }
    }
}
