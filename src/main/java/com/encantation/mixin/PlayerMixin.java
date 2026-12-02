package com.encantation.mixin;

import com.encantation.config.EncantationConfig;
import com.encantation.equipment.EquipmentHandlingHelper;
import com.encantation.turtle.TurtleUpgradeHelper;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Player.class)
public abstract class PlayerMixin {
    @Inject(method = "turtleHelmetTick", at = @At("HEAD"), cancellable = true)
    private void encantation$replaceTurtleHelmetWaterBreathing(CallbackInfo ci) {
        if (TurtleUpgradeHelper.shouldReplaceVanillaWaterBreathing((Player) (Object) this)) {
            ci.cancel();
        }
    }

    @WrapOperation(
            method = "attack",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/LivingEntity;knockback(DDD)V"
            )
    )
    private void encantation$scaleShovelAttackKnockback(
            LivingEntity target,
            double strength,
            double x,
            double z,
            Operation<Void> original
    ) {
        Player self = (Player) (Object) this;
        boolean boost = EncantationConfig.isShovelExtraKnockbackEnabled(self.level().isClientSide())
                && EquipmentHandlingHelper.isShovel(self.getWeaponItem());
        original.call(target, EquipmentHandlingHelper.scaleShovelKnockback(strength, boost), x, z);
    }

    @WrapOperation(
            method = "attack",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/Entity;push(DDD)V"
            )
    )
    private void encantation$scaleShovelAttackPush(
            Entity target,
            double x,
            double y,
            double z,
            Operation<Void> original
    ) {
        Player self = (Player) (Object) this;
        boolean boost = EncantationConfig.isShovelExtraKnockbackEnabled(self.level().isClientSide())
                && EquipmentHandlingHelper.isShovel(self.getWeaponItem());
        if (boost) {
            original.call(
                    target,
                    x * EquipmentHandlingHelper.SHOVEL_KNOCKBACK_MULTIPLIER,
                    y,
                    z * EquipmentHandlingHelper.SHOVEL_KNOCKBACK_MULTIPLIER
            );
            return;
        }
        original.call(target, x, y, z);
    }
}
