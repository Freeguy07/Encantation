package com.encantation.mixin.client;

import com.encantation.client.render.FogControlManager;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * High-priority fog distance/shape override that runs on every return path of
 * {@link FogRenderer#setupFog} — strictly after vanilla, {@code ViewportEvent.RenderFog}
 * listeners (e.g. No Man's Land / biome fog mods), and default-priority mixins (e.g. Sodium Extra).
 * Fog colors in {@link FogRenderer#setupColor} are intentionally untouched.
 */
@Mixin(value = FogRenderer.class, priority = 2000)
public abstract class FogControlMixin {
    @Inject(method = "setupFog", at = @At("RETURN"))
    private static void encantation$overrideFogDistances(
            Camera activeRenderInfo,
            FogRenderer.FogMode fogMode,
            float farPlaneDistance,
            boolean shouldCreateFog,
            float partialTick,
            CallbackInfo ci
    ) {
        FogControlManager.applyFogOverride(activeRenderInfo, fogMode, farPlaneDistance, shouldCreateFog, partialTick);
    }
}
