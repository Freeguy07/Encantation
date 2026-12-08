package com.encantation.mixin.client;

import com.encantation.boat.BoatAirPhysics;
import com.encantation.boat.BoatTiltAccess;
import com.encantation.config.EncantationConfig;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.BoatRenderer;
import net.minecraft.world.entity.vehicle.Boat;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Applies smooth world-space airborne ballistic tilting to rendered {@link Boat} entities
 * (including chest boats, bamboo rafts, and modded {@link Boat.Type} boats) around the boat's
 * {@code (0, 0.375, 0)} center pivot, leaving nametags and leashes unaffected.
 */
@Mixin(BoatRenderer.class)
public abstract class BoatRendererMixin {
    @Unique
    private final Quaternionf encantation$scratchAirTilt = new Quaternionf();

    @Inject(
            method = "render(Lnet/minecraft/world/entity/vehicle/Boat;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(FFF)V",
                    ordinal = 0,
                    shift = At.Shift.AFTER
            )
    )
    private void encantation$applyAirborneBoatTilt(
            Boat entity,
            float entityYaw,
            float partialTicks,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            CallbackInfo ci
    ) {
        if (!EncantationConfig.getLocalBoatAirborneTiltEnabled()) {
            return;
        }
        BoatTiltAccess access = (BoatTiltAccess) entity;
        if (!access.encantation$hasActiveAirTilt()) {
            return;
        }
        Quaternionf tilt = access.encantation$getInterpolatedAirTilt(partialTicks, this.encantation$scratchAirTilt);
        if (BoatAirPhysics.isFinite(tilt) && !BoatAirPhysics.isEffectivelyIdentity(tilt)) {
            poseStack.mulPose(tilt);
        }
    }
}
