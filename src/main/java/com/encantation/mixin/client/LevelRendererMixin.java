package com.encantation.mixin.client;

import com.encantation.client.render.CloudNoiseManager;
import com.encantation.client.render.GradientCloudRenderer;
import com.encantation.client.render.HighAltitudeWeatherRenderer;
import com.encantation.config.EncantationConfig;
import com.encantation.registry.ModParticles;
import com.encantation.weather.HighAltitudeWeatherHelper;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
    @Shadow
    @Final
    private static ResourceLocation RAIN_LOCATION;

    @Shadow
    @Final
    private static ResourceLocation SNOW_LOCATION;

    @Shadow
    @Final
    private Minecraft minecraft;

    @Shadow
    private ClientLevel level;

    @Shadow
    private int ticks;

    @Shadow
    @Final
    private float[] rainSizeX;

    @Shadow
    @Final
    private float[] rainSizeZ;

    @Inject(
            method = "renderSnowAndRain",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/multiplayer/ClientLevel;getRainLevel(F)F"
            ),
            cancellable = true
    )
    private void encantation$renderHighAltitudeWeather(
            LightTexture lightTexture,
            float partialTick,
            double camX,
            double camY,
            double camZ,
            CallbackInfo ci
    ) {
        ClientLevel level = this.minecraft.level;
        if (level == null) {
            return;
        }
        float cloudHeight = level.effects().getCloudHeight();
        boolean useHighAltitudeSnow = HighAltitudeWeatherHelper.isEnabled(level) && !Float.isNaN(cloudHeight);
        boolean useBiomeRainColor = EncantationConfig.getLocalBiomeColoredRainEnabled();
        if (!useHighAltitudeSnow && !useBiomeRainColor) {
            return;
        }
        HighAltitudeWeatherRenderer.render(
                level,
                lightTexture,
                this.ticks,
                partialTick,
                camX,
                camY,
                camZ,
                this.rainSizeX,
                this.rainSizeZ,
                RAIN_LOCATION,
                SNOW_LOCATION,
                useHighAltitudeSnow,
                cloudHeight,
                useBiomeRainColor
        );
        ci.cancel();
    }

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

    @Inject(method = "close", at = @At("TAIL"))
    private void encantation$closeGradientCloudBuffer(CallbackInfo ci) {
        GradientCloudRenderer.closeBuffer();
    }

    @WrapOperation(
            method = "tickRain",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/biome/Biome;getPrecipitationAt(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/biome/Biome$Precipitation;"
            )
    )
    private Biome.Precipitation encantation$resolveClientTickRainPrecipitation(
            Biome biome,
            BlockPos pos,
            Operation<Biome.Precipitation> original
    ) {
        Biome.Precipitation basePrecipitation = original.call(biome, pos);
        ClientLevel level = this.minecraft.level;
        if (level == null || !HighAltitudeWeatherHelper.isEnabled(level)) {
            return basePrecipitation;
        }
        return HighAltitudeWeatherHelper.resolvePrecipitation(level, pos, basePrecipitation);
    }

    @WrapOperation(
            method = "tickRain",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/multiplayer/ClientLevel;addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V"
            )
    )
    private void encantation$useBiomeColoredRainSplash(
            ClientLevel level,
            ParticleOptions particleData,
            double x,
            double y,
            double z,
            double xSpeed,
            double ySpeed,
            double zSpeed,
            Operation<Void> original
    ) {
        ParticleOptions effectiveParticle = particleData;
        if (particleData == ParticleTypes.RAIN && EncantationConfig.getLocalBiomeColoredRainEnabled()) {
            effectiveParticle = ModParticles.RAIN_SPLASH.get();
        }
        original.call(level, effectiveParticle, x, y, z, xSpeed, ySpeed, zSpeed);
    }
}
