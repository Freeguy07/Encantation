package com.encantation.mixin;

import com.encantation.config.EncantationConfig;
import com.encantation.equipment.EquipmentHandlingHelper;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(DiggerItem.class)
public abstract class DiggerItemMixin {
    @WrapOperation(
            method = "postHurtEnemy",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/item/ItemStack;hurtAndBreak(ILnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/EquipmentSlot;)V"
            )
    )
    private void encantation$suppressExtraWeaponDurabilityLoss(
            ItemStack stack,
            int amount,
            LivingEntity attacker,
            EquipmentSlot slot,
            Operation<Void> original
    ) {
        boolean enabled = EncantationConfig.isNoExtraWeaponDurabilityLossEnabled(attacker.level().isClientSide());
        original.call(stack, EquipmentHandlingHelper.resolveEnemyHitDurabilityDamage(amount, enabled), attacker, slot);
    }
}
