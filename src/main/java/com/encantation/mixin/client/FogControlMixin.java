package com.encantation.mixin.client;

import com.encantation.client.render.FogControlManager;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * High-priority fog override that runs on every return path of {@link FogRenderer#setupFog}
 * and {@link FogRenderer#setupColor} — strictly after vanilla, NeoForge {@code ViewportEvent}
 * listeners (e.g. No Man's Land / biome fog mods), and default-priority mixins (e.g. Sodium Extra).
 */
@Mixin(value = FogRenderer.class, priority = 2000)
public abstract class FogControlMixin {
    @Shadow
    private static float fogRed;

    @Shadow
    private static float fogGreen;

    @Shadow
    private static float fogBlue;

    @Unique
    private static final float[] encantation$horizonBlendRgb = new float[3];

    @Unique
    private static boolean encantation$hasCapturedSkyColor;

    @Unique
    private static float encantation$capturedSkyR;

    @Unique
    private static float encantation$capturedSkyG;

    @Unique
    private static float encantation$capturedSkyB;

    @Inject(method = "setupFog", at = @At("RETURN"))
    private static void encantation$overrideFogDistances(
            Camera activeRenderInfo,
            FogRenderer.FogMode fogMode,
            float farPlaneDistance,
            boolean shouldCreateFog,
            float partialTick,
            CallbackInfo ci
    ) {
        FogControlManager.applyFogOverride(activeRenderInfo, fogMode, farPlaneDistance, partialTick);
    }

    @Inject(method = "setupColor", at = @At("HEAD"))
    private static void encantation$resetCapturedSkyColor(
            Camera activeRenderInfo,
            float partialTicks,
            ClientLevel level,
            int renderDistanceChunks,
            float bossColorModifier,
            CallbackInfo ci
    ) {
        encantation$hasCapturedSkyColor = false;
    }

    @WrapOperation(
            method = "setupColor",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/multiplayer/ClientLevel;getSkyColor(Lnet/minecraft/world/phys/Vec3;F)Lnet/minecraft/world/phys/Vec3;"
            )
    )
    private static Vec3 encantation$captureSkyColor(
            ClientLevel level,
            Vec3 pos,
            float partialTick,
            Operation<Vec3> original
    ) {
        Vec3 color = original.call(level, pos, partialTick);
        if (color != null) {
            encantation$capturedSkyR = (float) color.x;
            encantation$capturedSkyG = (float) color.y;
            encantation$capturedSkyB = (float) color.z;
            encantation$hasCapturedSkyColor = true;
        }
        return color;
    }

    @Inject(method = "setupColor", at = @At("RETURN"))
    private static void encantation$blendFogColorIntoHorizon(
            Camera activeRenderInfo,
            float partialTicks,
            ClientLevel level,
            int renderDistanceChunks,
            float bossColorModifier,
            CallbackInfo ci
    ) {
        if (FogControlManager.applyHorizonColorBlend(
                activeRenderInfo,
                partialTicks,
                level,
                renderDistanceChunks,
                bossColorModifier,
                fogRed,
                fogGreen,
                fogBlue,
                encantation$hasCapturedSkyColor,
                encantation$capturedSkyR,
                encantation$capturedSkyG,
                encantation$capturedSkyB,
                encantation$horizonBlendRgb
        )) {
            fogRed = encantation$horizonBlendRgb[0];
            fogGreen = encantation$horizonBlendRgb[1];
            fogBlue = encantation$horizonBlendRgb[2];
            RenderSystem.clearColor(fogRed, fogGreen, fogBlue, 0.0F);
        }
        FogControlManager.recordBaseFogColorSnapshot(
                activeRenderInfo,
                partialTicks,
                level,
                renderDistanceChunks,
                bossColorModifier,
                fogRed,
                fogGreen,
                fogBlue,
                encantation$hasCapturedSkyColor,
                encantation$capturedSkyR,
                encantation$capturedSkyG,
                encantation$capturedSkyB
        );
    }
}
