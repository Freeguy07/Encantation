package com.encantation.mixin.client;

import com.encantation.client.render.SpawnAnimationClientHandler;
import com.encantation.rail.MinecartEngine;
import com.encantation.rail.MinecartEngineState;
import com.encantation.rail.MinecartMomentumPhysics;
import com.encantation.rail.SplineCameraMath;
import com.encantation.rail.SplineCartAccess;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin {
    @WrapOperation(
            method = "render",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/entity/EntityRenderer;render(Lnet/minecraft/world/entity/Entity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"
            )
    )
    private <E extends Entity> void encantation$wrapRenderWithUnifiedOrientation(
            EntityRenderer<? super E> renderer,
            E entity,
            float entityYaw,
            float partialTicks,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            Operation<Void> original
    ) {
        AbstractMinecart cart = encantation$findManagedMinecart(entity);
        if (cart == null) {
            original.call(renderer, entity, entityYaw, partialTicks, poseStack, buffer, packedLight);
            return;
        }
        MinecartEngineState state = ((SplineCartAccess) cart).encantation$getEngineState();
        boolean isCart = (entity == cart);

        Quaternionf rot;
        boolean pivotAtCartCenter = false;
        Vec3 chordCorrection = Vec3.ZERO;

        if (isCart) {
            if (!state.isOrientationInitialized()) {
                original.call(renderer, entity, entityYaw, partialTicks, poseStack, buffer, packedLight);
                return;
            }
            rot = state.getInterpolatedOrientation(partialTicks, new Quaternionf());
            pivotAtCartCenter = state.isPivotAtCenter();
            if (state.isOnTrack()) {
                Vec3 curvePos = state.getInterpolatedTrackPosition(cart.level(), cart, partialTicks);
                if (curvePos != null) {
                    chordCorrection = curvePos.subtract(cart.getPosition(partialTicks));
                }
            }
        } else if (state.shouldTiltCamera()) {
            rot = state.getInterpolatedTilt(partialTicks, new Quaternionf());
            Vec3 curvePos = state.getInterpolatedTrackPosition(cart.level(), cart, partialTicks);
            if (curvePos != null) {
                chordCorrection = curvePos.subtract(cart.getPosition(partialTicks));
            }
        } else if (state.isExitTiltBlending()) {
            rot = state.getInterpolatedExitTilt(partialTicks, new Quaternionf());
            pivotAtCartCenter = state.isExitTiltCenterPivoted();
        } else {
            original.call(renderer, entity, entityYaw, partialTicks, poseStack, buffer, packedLight);
            return;
        }

        if (!SplineCameraMath.isFinite(rot)) {
            original.call(renderer, entity, entityYaw, partialTicks, poseStack, buffer, packedLight);
            return;
        }

        poseStack.pushPose();
        try {
            if (isCart) {
                if (chordCorrection.lengthSqr() > 1.0E-8D) {
                    poseStack.translate(chordCorrection.x, chordCorrection.y, chordCorrection.z);
                }
                if (pivotAtCartCenter) {
                    double halfH = MinecartMomentumPhysics.CART_HALF_HEIGHT;
                    poseStack.translate(0.0D, halfH, 0.0D);
                    poseStack.mulPose(rot);
                    poseStack.translate(0.0D, -halfH, 0.0D);
                } else {
                    poseStack.mulPose(rot);
                }
            } else {
                double pivotY = pivotAtCartCenter ? MinecartMomentumPhysics.CART_HALF_HEIGHT : 0.0D;
                Vec3 diff = entity.getPosition(partialTicks).subtract(cart.getPosition(partialTicks));
                poseStack.translate(
                        chordCorrection.x - diff.x,
                        chordCorrection.y - diff.y + pivotY,
                        chordCorrection.z - diff.z
                );
                poseStack.mulPose(rot);
                poseStack.translate(diff.x, diff.y - pivotY, diff.z);
            }
            original.call(renderer, entity, entityYaw, partialTicks, poseStack, buffer, packedLight);
        } finally {
            poseStack.popPose();
        }
    }

    @WrapOperation(
            method = "render",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/entity/EntityRenderDispatcher;renderShadow(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/world/entity/Entity;FFLnet/minecraft/world/level/LevelReader;F)V"
            )
    )
    private void encantation$fadeShadowWhileEmerging(
            PoseStack poseStack,
            MultiBufferSource buffer,
            Entity entity,
            float weight,
            float partialTicks,
            LevelReader level,
            float size,
            Operation<Void> original
    ) {
        float scale = SpawnAnimationClientHandler.computeShadowOpacityScale(entity, partialTicks);
        if (scale <= 0.01F) {
            return;
        }
        original.call(poseStack, buffer, entity, weight * scale, partialTicks, level, size);
    }

    @Unique
    private static AbstractMinecart encantation$findManagedMinecart(Entity entity) {
        Entity cursor = entity;
        while (cursor != null) {
            if (cursor instanceof AbstractMinecart cart) {
                MinecartEngineState state = ((SplineCartAccess) cart).encantation$getEngineState();
                boolean isCart = (cursor == entity);
                if (isCart) {
                    if (MinecartEngine.isEngineManagingCart(cart, state) && state.isOrientationInitialized()) {
                        return cart;
                    }
                } else if (state.shouldTiltCamera() || state.isExitTiltBlending()) {
                    return cart;
                }
            }
            cursor = cursor.getVehicle();
        }
        return null;
    }
}
