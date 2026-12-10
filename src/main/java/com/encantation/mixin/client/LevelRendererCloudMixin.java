package com.encantation.mixin.client;

import com.encantation.client.render.CaveSkyOcclusionMath;
import com.encantation.client.render.CaveSkyOcclusionTracker;
import com.encantation.client.render.CloudNoiseManager;
import com.encantation.client.render.GradientCloudRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Runs before Sodium's {@code LevelRenderer.renderClouds} mixin (default priority 1000)
 * at {@code DimensionSpecialEffects#getCloudHeight()} so Encantation's gradient/noise clouds
 * take precedence when enabled while letting Sodium render normal clouds when disabled.
 */
@Mixin(value = LevelRenderer.class, priority = 900)
public abstract class LevelRendererCloudMixin {
    @Shadow
    private ClientLevel level;

    @Shadow
    private int ticks;

    @Inject(
            method = "renderClouds",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/DimensionSpecialEffects;getCloudHeight()F"
            ),
            cancellable = true
    )
    private void encantation$renderGradientClouds(
            PoseStack poseStack,
            Matrix4f frustumMatrix,
            Matrix4f projectionMatrix,
            float partialTick,
            double camX,
            double camY,
            double camZ,
            CallbackInfo ci
    ) {
        if (this.level == null) {
            return;
        }
        float caveSkyVisibility = CaveSkyOcclusionTracker.sampleSkyVisibility(this.level, partialTick);
        if (CaveSkyOcclusionMath.isSkyFullyHidden(caveSkyVisibility)) {
            ci.cancel();
            return;
        }
        boolean useGradientClouds = CloudNoiseManager.isGradientCloudsEnabled();
        boolean useNoiseClouds = CloudNoiseManager.isNoiseCloudsEnabled();
        if (!useGradientClouds && !useNoiseClouds) {
            return;
        }
        if (GradientCloudRenderer.render(
                this.level,
                poseStack,
                frustumMatrix,
                projectionMatrix,
                this.ticks,
                partialTick,
                camX,
                camY,
                camZ,
                useGradientClouds,
                useNoiseClouds
        )) {
            ci.cancel();
        }
    }
}
