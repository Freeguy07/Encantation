package com.encantation.mixin.client;

import com.encantation.client.render.EncantationGammaOptions;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.options.VideoSettingsScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(VideoSettingsScreen.class)
public abstract class VideoSettingsScreenMixin {
    @Inject(method = "options", at = @At("RETURN"))
    private static void encantation$replaceBrightnessWithGamma(
            Options options,
            CallbackInfoReturnable<OptionInstance<?>[]> cir
    ) {
        OptionInstance<?>[] list = cir.getReturnValue();
        if (list == null || !(options instanceof EncantationGammaOptions gammaOptions)) {
            return;
        }
        OptionInstance<Double> vanillaBrightness = options.gamma();
        OptionInstance<Integer> displayGamma = gammaOptions.encantation$displayGamma();
        for (int i = 0; i < list.length; i++) {
            if (list[i] == vanillaBrightness) {
                list[i] = displayGamma;
                break;
            }
        }
    }
}
