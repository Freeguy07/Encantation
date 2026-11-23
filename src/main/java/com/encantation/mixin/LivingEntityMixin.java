package com.encantation.mixin;

import com.encantation.combat.SwordBlockingHelper;
import com.encantation.config.EncantationConfig;
import com.encantation.wetness.WetnessHelper;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.entity.LivingEntity;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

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
}
