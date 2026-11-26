package com.encantation.mixin.client;

import com.encantation.bloodmoon.BloodMoonHelper;
import com.encantation.bloodmoon.BloodMoonManager;
import com.encantation.client.render.MoonPhaseLightHelper;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.effect.MobEffects;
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
    private static final float ENCANTATION$BASE_AMBIENT_FLOOR = 0.04F;

    @Shadow
    @Final
    private Minecraft minecraft;

    @Unique
    private float encantation$ambientFloor = ENCANTATION$BASE_AMBIENT_FLOOR;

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
        float bloodMoonIntensity = BloodMoonManager.getClientIntensity(level, partialTicks);
        if (bloodMoonIntensity > 0.0F) {
            BloodMoonHelper.applySkyLightTint(skyLightColor, bloodMoonIntensity);
        }

        if (level != null && level.getSkyFlashTime() <= 0) {
            float nightDesaturation = MoonPhaseLightHelper.getClientNightDesaturation(level, partialTicks, bloodMoonIntensity);
            if (nightDesaturation > 0.0F) {
                MoonPhaseLightHelper.applyNightDesaturation(skyLightColor, nightDesaturation);
            }
        }

        float nightScale = MoonPhaseLightHelper.getClientNightScale(level, partialTicks, bloodMoonIntensity);
        if (nightScale >= 1.0F || level == null) {
            this.encantation$ambientFloor = ENCANTATION$BASE_AMBIENT_FLOOR;
            return skyLightColor;
        }

        // Preserve full flash brightness during lightning bolts.
        if (level.getSkyFlashTime() <= 0) {
            skyLightColor.mul(nightScale);
        }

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
        float ambientScale = MoonPhaseLightHelper.ambientFloorScale(nightScale, nightVisionScale);
        this.encantation$ambientFloor = ambientScale < 1.0F
                ? ENCANTATION$BASE_AMBIENT_FLOOR * ambientScale
                : ENCANTATION$BASE_AMBIENT_FLOOR;
        return skyLightColor;
    }

    @ModifyConstant(method = "updateLightTexture", constant = @Constant(floatValue = 0.04F))
    private float encantation$scaleAmbientLightFloor(float baseFloor) {
        return this.encantation$ambientFloor;
    }
}
