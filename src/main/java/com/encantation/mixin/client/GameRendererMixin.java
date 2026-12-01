package com.encantation.mixin.client;

import com.encantation.client.render.DarknessVisionTracker;
import com.encantation.client.render.GameplayGammaRenderer;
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
        float darknessSuppression = DarknessVisionTracker.updateAndGetSuppression(
                this.minecraft,
                renderLevel,
                deltaTracker.getGameTimeDeltaPartialTick(true)
        );
        GameplayGammaRenderer.applyGameplayGamma(this.minecraft, renderLevel, darknessSuppression);
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void encantation$closeGameplayGamma(CallbackInfo ci) {
        DarknessVisionTracker.reset();
        GameplayGammaRenderer.close();
    }
}
