package com.encantation.mixin.client;

import com.encantation.bloodmoon.BloodMoonHelper;
import com.encantation.bloodmoon.BloodMoonManager;
import com.encantation.client.render.DimensionLightingConfig;
import com.encantation.client.render.EndFlashManager;
import com.encantation.client.render.MoonPhaseLightHelper;
import com.encantation.client.render.TwilightHorizonMath;
import com.encantation.client.render.TwilightHorizonRenderer;
import com.encantation.lighting.DimensionLightingMath;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.Level;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(LightTexture.class)
public abstract class LightTextureMixin {
    @Unique
    private static final float ENCANTATION$BASE_AMBIENT_FLOOR = DimensionLightingMath.VANILLA_AMBIENT_FLOOR;

    @Shadow
    @Final
    private Minecraft minecraft;

    @Shadow
    @Final
    private GameRenderer renderer;

    @Unique
    private float encantation$ambientFloor = ENCANTATION$BASE_AMBIENT_FLOOR;

    @Unique
    private float encantation$nightVisionScale;

    @Unique
    private float encantation$darkenWorldAmount;

    @Unique
    private boolean encantation$netherMaroonLighting;

    @Unique
    private boolean encantation$endPitchBlack;

    @Unique
    private float encantation$endFlashWorldIntensity;

    // 16 block-light entries (R, G, B) computed once per updateLightTexture when Nether/End lighting depends only on pixelX.
    @Unique
    private final float[] encantation$dimBlockLightRgb = new float[16 * 3];

    @Unique
    private boolean encantation$dimBlockLightCacheValid;

    @Unique
    private final TwilightHorizonMath.MutableTwilightState encantation$lightTwilightState =
            new TwilightHorizonMath.MutableTwilightState();

    @WrapOperation(
            method = "updateLightTexture",
            at = @At(
                    value = "INVOKE",
                    target = "Lorg/joml/Vector3f;lerp(Lorg/joml/Vector3fc;F)Lorg/joml/Vector3f;",
                    ordinal = 0
            )
    )
    private Vector3f encantation$adjustSkyLightColor(
            Vector3f instance,
            Vector3fc other,
            float t,
            Operation<Vector3f> original,
            @Local(argsOnly = true) float partialTicks
    ) {
        Vector3f skyLightColor = original.call(instance, other, t);
        ClientLevel level = this.minecraft.level;

        float nightVisionScale = 0.0F;
        LocalPlayer player = this.minecraft.player;
        if (player != null) {
            if (player.hasEffect(MobEffects.NIGHT_VISION)) {
                nightVisionScale = GameRenderer.getNightVisionScale(player, partialTicks);
            } else {
                float waterVision = player.getWaterVision();
                if (waterVision > 0.0F && player.hasEffect(MobEffects.CONDUIT_POWER)) {
                    nightVisionScale = waterVision;
                }
            }
        }
        this.encantation$nightVisionScale = nightVisionScale;
        this.encantation$darkenWorldAmount = this.renderer.getDarkenWorldAmount(partialTicks);
        this.encantation$dimBlockLightCacheValid = false;

        boolean isOverworld = level != null && level.dimension() == Level.OVERWORLD;
        boolean isNether = level != null && level.dimension() == Level.NETHER;
        boolean isEnd = level != null && level.dimension() == Level.END;

        boolean pitchBlackCaves = isOverworld && DimensionLightingConfig.isPitchBlackCavesEnabled();
        this.encantation$netherMaroonLighting = isNether && DimensionLightingConfig.isDarkMaroonNetherEnabled();
        this.encantation$endPitchBlack = isEnd && DimensionLightingConfig.isPitchBlackEndEnabled();
        this.encantation$endFlashWorldIntensity = isEnd
                ? EndFlashManager.getClientWorldLightIntensity(level, partialTicks)
                : 0.0F;

        float bloodMoonIntensity = BloodMoonManager.getClientIntensity(level, partialTicks);
        if (level != null && level.getSkyFlashTime() <= 0) {
            if (isOverworld
                    && TwilightHorizonRenderer.isGoldenHourLightmapEnabled()
                    && TwilightHorizonRenderer.sampleTwilightState(
                            level, partialTicks, bloodMoonIntensity, this.encantation$lightTwilightState
                    )) {
                float goldenStrength = TwilightHorizonMath.computeGoldenHourLightStrength(this.encantation$lightTwilightState);
                if (goldenStrength > 0.0F) {
                    DimensionLightingMath.applyGoldenHourSkyLightTint(
                            skyLightColor, goldenStrength, this.encantation$lightTwilightState.duskWeight
                    );
                }
            }
            float nightBlueTint = MoonPhaseLightHelper.getClientNightBlueTint(level, partialTicks, bloodMoonIntensity);
            if (nightBlueTint > 0.0F) {
                MoonPhaseLightHelper.applyNightBlueTint(skyLightColor, nightBlueTint);
            }
        }
        if (bloodMoonIntensity > 0.0F) {
            BloodMoonHelper.applySkyLightTint(skyLightColor, bloodMoonIntensity);
        }

        float nightScale = MoonPhaseLightHelper.getClientNightScale(level, partialTicks, bloodMoonIntensity);
        if (nightScale < 1.0F && level != null && level.getSkyFlashTime() <= 0) {
            // Preserve full flash brightness during lightning bolts.
            skyLightColor.mul(nightScale);
        }

        if (pitchBlackCaves) {
            this.encantation$ambientFloor = DimensionLightingMath.pitchBlackAmbientFloor(nightVisionScale);
        } else if (this.encantation$netherMaroonLighting || this.encantation$endPitchBlack) {
            this.encantation$ambientFloor = DimensionLightingMath.dimDimensionAmbientFloor(nightVisionScale);
        } else if (nightScale < 1.0F && level != null) {
            float ambientScale = MoonPhaseLightHelper.ambientFloorScale(nightScale, nightVisionScale);
            float scaledFloor = ambientScale < 1.0F
                    ? ENCANTATION$BASE_AMBIENT_FLOOR * ambientScale
                    : ENCANTATION$BASE_AMBIENT_FLOOR;
            this.encantation$ambientFloor = Math.max(
                    DimensionLightingMath.pitchBlackAmbientFloor(nightVisionScale),
                    scaledFloor
            );
        } else {
            this.encantation$ambientFloor = ENCANTATION$BASE_AMBIENT_FLOOR;
        }
        return skyLightColor;
    }

    @WrapOperation(
            method = "updateLightTexture",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/DimensionSpecialEffects;forceBrightLightmap()Z"
            )
    )
    private boolean encantation$disableForcedBrightEndLightmap(
            DimensionSpecialEffects effects,
            Operation<Boolean> original
    ) {
        if (this.encantation$endPitchBlack) {
            return false;
        }
        return original.call(effects);
    }

    @WrapOperation(
            method = "updateLightTexture",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/DimensionSpecialEffects;adjustLightmapColors(Lnet/minecraft/client/multiplayer/ClientLevel;FFFFIILorg/joml/Vector3f;)V"
            )
    )
    private void encantation$applyDimensionLighting(
            DimensionSpecialEffects effects,
            ClientLevel level,
            float partialTicks,
            float skyDarken,
            float blockLightRedFlicker,
            float skyLight,
            int pixelX,
            int pixelY,
            Vector3f colors,
            Operation<Void> original
    ) {
        original.call(effects, level, partialTicks, skyDarken, blockLightRedFlicker, skyLight, pixelX, pixelY, colors);
        if (this.encantation$netherMaroonLighting || this.encantation$endPitchBlack) {
            if (!this.encantation$dimBlockLightCacheValid) {
                encantation$populateDimBlockLightTable(blockLightRedFlicker, colors);
                this.encantation$dimBlockLightCacheValid = true;
            }
            int base = (pixelX & 15) * 3;
            colors.set(
                    this.encantation$dimBlockLightRgb[base],
                    this.encantation$dimBlockLightRgb[base + 1],
                    this.encantation$dimBlockLightRgb[base + 2]
            );
        } else if (this.encantation$endFlashWorldIntensity > 0.0F) {
            DimensionLightingMath.applyEndLighting(
                    colors,
                    pixelX,
                    blockLightRedFlicker,
                    this.encantation$darkenWorldAmount,
                    this.encantation$nightVisionScale,
                    false,
                    this.encantation$endFlashWorldIntensity
            );
        }
    }

    @Unique
    private void encantation$populateDimBlockLightTable(float blockLightRedFlicker, Vector3f scratch) {
        for (int x = 0; x < 16; x++) {
            if (this.encantation$netherMaroonLighting) {
                DimensionLightingMath.applyNetherMaroonLighting(
                        scratch,
                        x,
                        blockLightRedFlicker,
                        this.encantation$darkenWorldAmount,
                        this.encantation$nightVisionScale
                );
            } else {
                DimensionLightingMath.applyEndLighting(
                        scratch,
                        x,
                        blockLightRedFlicker,
                        this.encantation$darkenWorldAmount,
                        this.encantation$nightVisionScale,
                        true,
                        this.encantation$endFlashWorldIntensity
                );
            }
            int base = x * 3;
            this.encantation$dimBlockLightRgb[base] = scratch.x;
            this.encantation$dimBlockLightRgb[base + 1] = scratch.y;
            this.encantation$dimBlockLightRgb[base + 2] = scratch.z;
        }
    }

    @ModifyConstant(method = "updateLightTexture", constant = @Constant(floatValue = 0.04F))
    private float encantation$scaleAmbientLightFloor(float baseFloor) {
        return this.encantation$ambientFloor;
    }
}
