package com.encantation.mixin.compat;

import com.encantation.compat.SodiumGammaCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "net.caffeinemc.mods.sodium.client.config.builder.IntegerOptionBuilderImpl", remap = false)
public abstract class SodiumIntegerOptionBuilderMixin {
    @Inject(
            method = "build()Lnet/caffeinemc/mods/sodium/client/config/structure/IntegerOption;",
            at = @At("HEAD"),
            remap = false
    )
    private void encantation$replaceBrightnessWithGamma(CallbackInfoReturnable<Object> cir) {
        SodiumGammaCompat.replaceBrightnessInSodium08Builder(this);
    }
}
