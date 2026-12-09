package com.encantation.mixin;

import com.encantation.combat.SwordBlockingHelper;
import com.encantation.config.EncantationConfig;
import com.encantation.equipment.EquipmentHandlingHelper;
import com.encantation.spawning.SpawnAnimationHelper;
import com.encantation.wetness.WetnessHelper;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    @ModifyVariable(method = "setSprinting", at = @At("HEAD"), argsOnly = true)
    private boolean encantation$preventSprintWhileBlocking(boolean sprinting) {
        if (sprinting && SwordBlockingHelper.isBlocking((LivingEntity) (Object) this)) {
            return false;
        }
        return sprinting;
    }

    @ModifyConstant(method = "isBlocking", constant = @Constant(intValue = 5))
    private int encantation$removeShieldBlockDelay(int originalDelay) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (EncantationConfig.isRemoveShieldBlockDelayEnabled(self.level().isClientSide())) {
            return 0;
        }
        return originalDelay;
    }

    @ModifyExpressionValue(
            method = "aiStep",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/world/entity/LivingEntity;isInPowderSnow:Z",
                    opcode = Opcodes.GETFIELD
            )
    )
    private boolean encantation$freezeWhenWetInColdBiome(boolean original) {
        if (original) {
            return true;
        }
        return WetnessHelper.isFreezingFromWetness((LivingEntity) (Object) this);
    }

    @WrapOperation(
            method = "hurt",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/LivingEntity;knockback(DDD)V"
            )
    )
    private void encantation$scaleShovelBaseKnockback(
            LivingEntity self,
            double strength,
            double x,
            double z,
            Operation<Void> original,
            @Local(argsOnly = true) DamageSource source
    ) {
        boolean boost = EquipmentHandlingHelper.isShovelMeleeAttack(source, self.level().isClientSide());
        original.call(self, EquipmentHandlingHelper.scaleShovelKnockback(strength, boost), x, z);
    }

    @Inject(method = "getDamageAfterArmorAbsorb", at = @At("HEAD"), cancellable = true)
    private void encantation$pickaxeIgnoresArmor(
            DamageSource damageSource,
            float damageAmount,
            CallbackInfoReturnable<Float> cir
    ) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (EquipmentHandlingHelper.shouldIgnoreArmor(damageSource, self.level().isClientSide())) {
            cir.setReturnValue(damageAmount);
        }
    }

    @Inject(method = "isPushable", at = @At("HEAD"), cancellable = true)
    private void encantation$preventBeingPushedWhileEmerging(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof Mob mob && SpawnAnimationHelper.isEmergingOrRidingEmerging(mob)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "pushEntities", at = @At("HEAD"), cancellable = true)
    private void encantation$preventPushingOthersWhileEmerging(CallbackInfo ci) {
        if ((Object) this instanceof Mob mob && SpawnAnimationHelper.isEmergingOrRidingEmerging(mob)) {
            ci.cancel();
        }
    }
}
