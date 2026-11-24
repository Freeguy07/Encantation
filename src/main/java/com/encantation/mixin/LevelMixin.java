package com.encantation.mixin;

import com.encantation.weather.HighAltitudeWeatherHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Level.class)
public abstract class LevelMixin {
    @Inject(method = "isRainingAt", at = @At("HEAD"), cancellable = true)
    private void encantation$disableRainAboveClouds(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        Level self = (Level) (Object) this;
        if (HighAltitudeWeatherHelper.isEnabled(self)
                && HighAltitudeWeatherHelper.isAboveCloudLayer(self, pos.getY())) {
            cir.setReturnValue(false);
        }
    }
}
