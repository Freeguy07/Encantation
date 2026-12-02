package com.encantation.mixin;

import com.encantation.combat.SwordBlockingHelper;
import com.encantation.config.EncantationConfig;
import com.encantation.equipment.EquipmentHandlingHelper;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ItemStack.class)
public abstract class ItemStackMixin {
    @Inject(method = "getUseAnimation", at = @At("RETURN"), cancellable = true)
    private void encantation$getSwordBlockUseAnimation(CallbackInfoReturnable<UseAnim> cir) {
        if (cir.getReturnValue() == UseAnim.NONE
                && SwordBlockingHelper.canSwordBlock((ItemStack) (Object) this)) {
            cir.setReturnValue(UseAnim.BLOCK);
        }
    }

    @Inject(method = "getUseDuration", at = @At("RETURN"), cancellable = true)
    private void encantation$getSwordBlockUseDuration(LivingEntity entity, CallbackInfoReturnable<Integer> cir) {
        if (cir.getReturnValueI() <= 0
                && SwordBlockingHelper.canSwordBlock((ItemStack) (Object) this)) {
            cir.setReturnValue(SwordBlockingHelper.SWORD_BLOCK_DURATION);
        }
    }

    @WrapOperation(
            method = "hurtEnemy",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/item/Item;hurtEnemy(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;)Z"
            )
    )
    private boolean encantation$trackEnemyHitDuringHurtEnemy(
            Item item,
            ItemStack stack,
            LivingEntity target,
            LivingEntity attacker,
            Operation<Boolean> original
    ) {
        EquipmentHandlingHelper.enterEnemyHit();
        try {
            return original.call(item, stack, target, attacker);
        } finally {
            EquipmentHandlingHelper.exitEnemyHit();
        }
    }

    @WrapOperation(
            method = "postHurtEnemy",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/item/Item;postHurtEnemy(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;)V"
            )
    )
    private void encantation$trackEnemyHitDuringPostHurtEnemy(
            Item item,
            ItemStack stack,
            LivingEntity target,
            LivingEntity attacker,
            Operation<Void> original
    ) {
        EquipmentHandlingHelper.enterEnemyHit();
        try {
            original.call(item, stack, target, attacker);
        } finally {
            EquipmentHandlingHelper.exitEnemyHit();
        }
    }

    @ModifyVariable(
            method = "hurtAndBreak(ILnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/EquipmentSlot;)V",
            at = @At("HEAD"),
            argsOnly = true,
            ordinal = 0
    )
    private int encantation$suppressExtraEnemyHitDurability(
            int amount,
            @Local(argsOnly = true) LivingEntity entity
    ) {
        if (!EquipmentHandlingHelper.isInEnemyHit()) {
            return amount;
        }
        boolean enabled = EncantationConfig.isNoExtraWeaponDurabilityLossEnabled(entity.level().isClientSide());
        return EquipmentHandlingHelper.resolveEnemyHitDurabilityDamage(amount, enabled);
    }
}
