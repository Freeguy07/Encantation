package com.encantation.mixin;

import com.encantation.wetness.WetnessHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public abstract class EntityMixin {
    @Inject(method = "setRemainingFireTicks", at = @At("HEAD"), cancellable = true)
    private void encantation$extinguishWhenWet(int ticks, CallbackInfo ci) {
        if (ticks > 0
                && (Object) this instanceof LivingEntity living
                && !living.level().isClientSide()
                && WetnessHelper.isWet(living)) {
            WetnessHelper.extinguishFromWetness(living);
            ci.cancel();
        }
    }
}
