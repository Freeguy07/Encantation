package com.encantation.mixin;

import com.encantation.config.EncantationConfig;
import com.encantation.equipment.EquipmentHandlingHelper;
import com.encantation.spawning.SpawnAnimationHelper;
import com.encantation.stealth.MobNoticeAccess;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Mob.class)
public abstract class MobMixin implements MobNoticeAccess {
    @Unique
    private long encantation$lastNoticeSoundTick = Long.MIN_VALUE;

    @Override
    public long encantation$getLastNoticeSoundTick() {
        return this.encantation$lastNoticeSoundTick;
    }

    @Override
    public void encantation$setLastNoticeSoundTick(long gameTime) {
        this.encantation$lastNoticeSoundTick = gameTime;
    }

    @Inject(method = "serverAiStep", at = @At("HEAD"), cancellable = true)
    private void encantation$freezeAiWhileEmerging(CallbackInfo ci) {
        Mob self = (Mob) (Object) this;
        if (SpawnAnimationHelper.isEmergingOrRidingEmerging(self)) {
            ci.cancel();
        }
    }

    @Inject(method = "playAmbientSound", at = @At("HEAD"), cancellable = true)
    private void encantation$muteAmbientWhileEmerging(CallbackInfo ci) {
        Mob self = (Mob) (Object) this;
        if (SpawnAnimationHelper.isEmergingOrRidingEmerging(self)) {
            ci.cancel();
        }
    }

    @Inject(method = "doHurtTarget", at = @At("HEAD"), cancellable = true)
    private void encantation$preventAttackWhileEmerging(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        Mob self = (Mob) (Object) this;
        if (SpawnAnimationHelper.isEmergingOrRidingEmerging(self)) {
            cir.setReturnValue(false);
        }
    }

    @WrapOperation(
            method = "doHurtTarget",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/LivingEntity;knockback(DDD)V"
            )
    )
    private void encantation$scaleMobShovelKnockback(
            LivingEntity target,
            double strength,
            double x,
            double z,
            Operation<Void> original
    ) {
        Mob self = (Mob) (Object) this;
        boolean boost = EncantationConfig.isShovelExtraKnockbackEnabled(self.level().isClientSide())
                && EquipmentHandlingHelper.isShovel(self.getWeaponItem());
        original.call(target, EquipmentHandlingHelper.scaleShovelKnockback(strength, boost), x, z);
    }
}
