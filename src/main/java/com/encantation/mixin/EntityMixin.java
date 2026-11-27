package com.encantation.mixin;

import com.encantation.turtle.TurtleUpgradeHelper;
import com.encantation.wetness.WetnessHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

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

    @Inject(method = "getMaxAirSupply", at = @At("RETURN"), cancellable = true)
    private void encantation$doubleMaxAirWithTurtleShell(CallbackInfoReturnable<Integer> cir) {
        if ((Object) this instanceof Player player) {
            int upgraded = TurtleUpgradeHelper.computePlayerMaxAirSupply(player, cir.getReturnValue());
            if (upgraded != cir.getReturnValue()) {
                cir.setReturnValue(upgraded);
            }
        }
    }
}
