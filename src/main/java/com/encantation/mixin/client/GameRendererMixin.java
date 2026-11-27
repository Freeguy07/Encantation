package com.encantation.mixin.client;

import com.encantation.client.render.GameplayGammaRenderer;
import com.encantation.client.render.UnderwaterBlurRenderer;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Shadow
    @Final
    Minecraft minecraft;

    @Inject(
            method = "render",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/pipeline/RenderTarget;bindWrite(Z)V",
                    ordinal = 0,
                    shift = At.Shift.AFTER
            )
    )
    private void encantation$applyGameplayGamma(DeltaTracker deltaTracker, boolean renderLevel, CallbackInfo ci) {
        if (!UnderwaterBlurRenderer.applyUnderwaterBlur(this.minecraft, renderLevel)) {
            GameplayGammaRenderer.applyGameplayGamma(this.minecraft);
        }
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void encantation$closeGameplayGamma(CallbackInfo ci) {
        UnderwaterBlurRenderer.close();
        GameplayGammaRenderer.close();
    }
}
