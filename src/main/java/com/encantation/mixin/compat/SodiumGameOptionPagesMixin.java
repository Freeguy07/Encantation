package com.encantation.mixin.compat;

import com.encantation.compat.SodiumGammaCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "net.caffeinemc.mods.sodium.client.gui.SodiumGameOptionPages", remap = false)
public abstract class SodiumGameOptionPagesMixin {
    @Inject(method = "general", at = @At("RETURN"), cancellable = true, remap = false)
    private static void encantation$replaceBrightnessWithGamma(CallbackInfoReturnable<Object> cir) {
        Object replaced = SodiumGammaCompat.replaceBrightnessInSodium06GeneralPage(cir.getReturnValue());
        if (replaced != null) {
            cir.setReturnValue(replaced);
        }
    }
}
