package com.encantation.mixin.client;

import com.encantation.bloodmoon.BloodMoonHelper;
import com.encantation.bloodmoon.BloodMoonManager;
import com.encantation.client.render.DimensionLightingConfig;
import com.encantation.client.render.EndFlashManager;
import com.encantation.client.render.FogControlManager;
import com.encantation.client.render.MoonPhaseLightHelper;
import com.encantation.client.render.WaterLightFogTracker;
import com.encantation.fog.FogControlSettings;
import com.encantation.fog.WaterLightFogMath;
import com.encantation.lighting.DimensionLightingMath;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.util.CubicSampler;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import javax.annotation.Nullable;

@Mixin(FogRenderer.class)
public abstract class FogRendererMixin {
    @Shadow
    private static float fogRed;

    @Shadow
    private static float fogGreen;

    @Shadow
    private static float fogBlue;

    @Unique
    @Nullable
    private static Camera encantation$fogCamera;

    @Unique
    @Nullable
    private static ClientLevel encantation$fogLevel;

    @Unique
    private static float encantation$fogPartialTick;

    @Unique
    private static final float[] encantation$waterLightRgb = new float[3];

    @Inject(method = "setupColor", at = @At("HEAD"))
    private static void encantation$captureFogContext(
            Camera activeRenderInfo,
            float partialTicks,
            ClientLevel level,
            int renderDistanceChunks,
            float bossColorModifier,
            CallbackInfo ci
    ) {
        encantation$fogCamera = activeRenderInfo;
        encantation$fogLevel = level;
        encantation$fogPartialTick = partialTicks;
    }

    @Inject(method = "setupColor", at = @At("RETURN"))
    private static void encantation$clearFogContext(
            Camera activeRenderInfo,
            float partialTicks,
            ClientLevel level,
            int renderDistanceChunks,
            float bossColorModifier,
            CallbackInfo ci
    ) {
        encantation$fogCamera = null;
        encantation$fogLevel = null;
    }

    @WrapOperation(
            method = "setupColor",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/biome/Biome;getWaterFogColor()I"
            )
    )
    private static int encantation$tintWaterFogOnBloodMoon(Biome biome, Operation<Integer> original) {
        int baseColor = original.call(biome);
        float intensity = BloodMoonManager.getClientIntensity(encantation$fogLevel, encantation$fogPartialTick);
        return intensity > 0.0F ? BloodMoonHelper.applyWaterColorTint(baseColor, intensity) : baseColor;
    }

    @WrapOperation(
            method = "setupColor",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/util/CubicSampler;gaussianSampleVec3(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/util/CubicSampler$Vec3Fetcher;)Lnet/minecraft/world/phys/Vec3;"
            )
    )
    private static Vec3 encantation$dimNightFogByMoonPhase(
            Vec3 vec,
            CubicSampler.Vec3Fetcher fetcher,
            Operation<Vec3> original
    ) {
        Vec3 fogColor = original.call(vec, fetcher);
        float bloodMoonIntensity = BloodMoonManager.getClientIntensity(encantation$fogLevel, encantation$fogPartialTick);
        if (bloodMoonIntensity > 0.0F) {
            fogColor = BloodMoonHelper.applyFogColorTint(fogColor, bloodMoonIntensity);
        }
        float nightScale = MoonPhaseLightHelper.getClientNightScale(encantation$fogLevel, encantation$fogPartialTick, bloodMoonIntensity);
        if (nightScale >= 1.0F) {
            return fogColor;
        }
        float nightVision = encantation$sampleNightVision(encantation$fogCamera, encantation$fogPartialTick);
        float effectiveScale = MoonPhaseLightHelper.ambientFloorScale(nightScale, nightVision);
        return effectiveScale < 1.0F ? fogColor.scale(effectiveScale) : fogColor;
    }

    /**
     * Applies post-hook fog color adjustments strictly AFTER vanilla's {@code waterVision}
     * normalization and {@code ClientHooks.getFogColor}, updating both {@code RenderSystem.clearColor}
     * and {@link FogRenderer}'s static fog color fields in lockstep:
     * <ul>
     *     <li>Light-level underwater fog desaturation &amp; darkening</li>
     *     <li>Pitch-black End void fog darkening &amp; lavender End flash horizon glow</li>
     * </ul>
     */
    @WrapOperation(
            method = "setupColor",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/systems/RenderSystem;clearColor(FFFF)V"
            )
    )
    private static void encantation$applyWaterLightFogColor(
            float r,
            float g,
            float b,
            float a,
            Operation<Void> original
    ) {
        Camera camera = encantation$fogCamera;
        ClientLevel level = encantation$fogLevel;
        if (camera != null && level != null) {
            FogType fogType = camera.getFluidInCamera();
            if (fogType == FogType.WATER) {
                FogControlSettings settings = FogControlManager.getSettings();
                if (settings.isWaterLightActive()) {
                    double effectiveLight = WaterLightFogTracker.sampleEffectiveLight(camera, level, encantation$fogPartialTick);
                    WaterLightFogMath.applyLightTintInto(r, g, b, effectiveLight, settings.water().light(), encantation$waterLightRgb);
                    fogRed = encantation$waterLightRgb[0];
                    fogGreen = encantation$waterLightRgb[1];
                    fogBlue = encantation$waterLightRgb[2];
                    original.call(fogRed, fogGreen, fogBlue, a);
                    return;
                }
            } else if (fogType == FogType.NONE && level.dimension() == Level.END) {
                boolean pitchBlackEnd = DimensionLightingConfig.isPitchBlackEndEnabled();
                float flashIntensity = EndFlashManager.getClientWorldLightIntensity(level, encantation$fogPartialTick);
                if (pitchBlackEnd || flashIntensity > 0.0F) {
                    float nightVision = encantation$sampleNightVision(camera, encantation$fogPartialTick);
                    DimensionLightingMath.applyEndFogColor(
                            r, g, b, pitchBlackEnd, flashIntensity, nightVision, encantation$waterLightRgb
                    );
                    fogRed = encantation$waterLightRgb[0];
                    fogGreen = encantation$waterLightRgb[1];
                    fogBlue = encantation$waterLightRgb[2];
                    original.call(fogRed, fogGreen, fogBlue, a);
                    return;
                }
            }
        }
        original.call(r, g, b, a);
    }

    @Unique
    private static float encantation$sampleNightVision(@Nullable Camera camera, float partialTick) {
        if (camera != null) {
            Entity entity = camera.getEntity();
            if (entity instanceof LivingEntity living
                    && living.hasEffect(MobEffects.NIGHT_VISION)
                    && !living.hasEffect(MobEffects.DARKNESS)) {
                return GameRenderer.getNightVisionScale(living, partialTick);
            }
        }
        return 0.0F;
    }
}
