package com.encantation.mixin.client;

import com.encantation.config.EncantationConfig;
import com.encantation.rail.MinecartEngineState;
import com.encantation.rail.MinecartMomentumPhysics;
import com.encantation.rail.SplineCameraMath;
import com.encantation.rail.SplineCartAccess;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow
    private Entity entity;

    @Shadow
    private float partialTickTime;

    @Shadow
    private float eyeHeight;

    @Shadow
    private float eyeHeightOld;

    @Shadow
    @Final
    private Quaternionf rotation;

    @Shadow
    @Final
    private Vector3f forwards;

    @Shadow
    @Final
    private Vector3f up;

    @Shadow
    @Final
    private Vector3f left;

    @Unique
    private static final Vector3f ENCANTATION_FORWARDS = new Vector3f(0.0F, 0.0F, -1.0F);

    @Unique
    private static final Vector3f ENCANTATION_UP = new Vector3f(0.0F, 1.0F, 0.0F);

    @Unique
    private static final Vector3f ENCANTATION_LEFT = new Vector3f(-1.0F, 0.0F, 0.0F);

    @Unique
    private static final Quaternionf ENCANTATION_IDENTITY = new Quaternionf();

    @Unique
    private static final float ENCANTATION_EXIT_BLEND_MS = 300.0F;

    @Unique
    private int encantation$ridingCartId = -1;

    @Unique
    private float encantation$lastAppliedMcYawRad;

    @Unique
    private boolean encantation$hasAppliedYaw;

    @Unique
    private final Quaternionf encantation$lastTiltRot = new Quaternionf();

    @Unique
    private final Quaternionf encantation$exitTiltRot = new Quaternionf();

    @Unique
    private long encantation$exitStartMillis;

    @Unique
    private boolean encantation$exitingTilt;

    @Unique
    private final Quaternionf encantation$scratchRot = new Quaternionf();

    @Unique
    private final Vector3d encantation$scratchOffset = new Vector3d();

    @Shadow
    protected abstract void setPosition(Vec3 pos);

    @Inject(method = "setup", at = @At("HEAD"))
    private void encantation$trackSplineCameraLifecycle(
            BlockGetter level,
            Entity focusedEntity,
            boolean detached,
            boolean thirdPersonReverse,
            float partialTick,
            CallbackInfo ci
    ) {
        AbstractMinecart splineCart = encantation$findRidingSplineCart(focusedEntity);
        if (splineCart == null) {
            if (this.encantation$hasAppliedYaw) {
                if (SplineCameraMath.isFinite(this.encantation$lastTiltRot)
                        && Math.abs(this.encantation$lastTiltRot.w) < 0.99995F) {
                    this.encantation$exitTiltRot.set(this.encantation$lastTiltRot);
                    this.encantation$exitStartMillis = Util.getMillis();
                    this.encantation$exitingTilt = true;
                }
                this.encantation$ridingCartId = -1;
                this.encantation$hasAppliedYaw = false;
                this.encantation$lastTiltRot.identity();
            }
            return;
        }

        this.encantation$exitingTilt = false;

        MinecartEngineState state = ((SplineCartAccess) splineCart).encantation$getEngineState();
        if (!state.isOrientationInitialized()) {
            return;
        }
        float currentMcYawRad = state.getInterpolatedTrackedMcYawRad(partialTick);
        Quaternionf currentTilt = state.getInterpolatedTilt(partialTick, this.encantation$scratchRot);
        if (!Float.isFinite(currentMcYawRad) || !SplineCameraMath.isFinite(currentTilt)) {
            return;
        }

        int cartId = splineCart.getId();
        if (!this.encantation$hasAppliedYaw || this.encantation$ridingCartId != cartId) {
            this.encantation$ridingCartId = cartId;
            this.encantation$lastAppliedMcYawRad = currentMcYawRad;
            this.encantation$hasAppliedYaw = true;
        } else if (EncantationConfig.getLocalRotateCameraOnSplinesEnabled()
                && focusedEntity instanceof LocalPlayer localPlayer) {
            float deltaRad = SplineCameraMath.wrapRadians(currentMcYawRad - this.encantation$lastAppliedMcYawRad);
            float deltaDeg = (float) Math.toDegrees(deltaRad);
            if (Math.abs(deltaDeg) > 1.0E-6F) {
                localPlayer.setYRot(localPlayer.getYRot() + deltaDeg);
                localPlayer.yRotO += deltaDeg;
                localPlayer.yHeadRot += deltaDeg;
                localPlayer.yHeadRotO += deltaDeg;
                localPlayer.yBodyRot += deltaDeg;
                localPlayer.yBodyRotO += deltaDeg;
                this.encantation$lastAppliedMcYawRad = currentMcYawRad;
            }
        } else {
            this.encantation$lastAppliedMcYawRad = currentMcYawRad;
        }
        this.encantation$lastTiltRot.set(currentTilt);
    }

    @Inject(
            method = "setup",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/Camera;setPosition(DDD)V",
                    shift = At.Shift.AFTER
            )
    )
    private void encantation$rotateCameraPositionOnSpline(
            BlockGetter level,
            Entity focusedEntity,
            boolean detached,
            boolean thirdPersonReverse,
            float partialTick,
            CallbackInfo ci
    ) {
        if (focusedEntity == null) {
            return;
        }
        AbstractMinecart splineCart = encantation$findRidingSplineCart(focusedEntity);
        if (splineCart != null) {
            MinecartEngineState state = ((SplineCartAccess) splineCart).encantation$getEngineState();
            if (!state.isOrientationInitialized()) {
                return;
            }
            Quaternionf tiltRot = state.getInterpolatedTilt(partialTick, this.encantation$scratchRot);
            if (!SplineCameraMath.isFinite(tiltRot)) {
                return;
            }
            Vec3 curvePos = state.getInterpolatedTrackPosition(splineCart.level(), splineCart, partialTick);
            Vec3 cartPos = curvePos != null ? curvePos : splineCart.getPosition(partialTick);
            double localEyeY = encantation$computeLocalEyeHeight(splineCart, focusedEntity, partialTick);
            encantation$applyTiltedCameraPosition(cartPos, localEyeY, tiltRot, false);
            return;
        }

        if (focusedEntity.getVehicle() instanceof AbstractMinecart exitCart) {
            MinecartEngineState state = ((SplineCartAccess) exitCart).encantation$getEngineState();
            if (state.isExitTiltBlending()) {
                Quaternionf blendedTilt = state.getInterpolatedExitTilt(partialTick, this.encantation$scratchRot);
                if (SplineCameraMath.isFinite(blendedTilt)) {
                    Vec3 cartPos = exitCart.getPosition(partialTick);
                    double localEyeY = encantation$computeLocalEyeHeight(exitCart, focusedEntity, partialTick);
                    encantation$applyTiltedCameraPosition(cartPos, localEyeY, blendedTilt, state.isExitTiltCenterPivoted());
                }
            }
        }
    }

    @Inject(method = "setRotation(FFF)V", at = @At("TAIL"))
    private void encantation$rotateCameraAnglesOnSpline(float yRot, float xRot, float roll, CallbackInfo ci) {
        if (this.entity == null || !EncantationConfig.getLocalRotateCameraOnSplinesEnabled()) {
            return;
        }
        AbstractMinecart splineCart = encantation$findRidingSplineCart(this.entity);
        if (splineCart != null) {
            MinecartEngineState state = ((SplineCartAccess) splineCart).encantation$getEngineState();
            if (!state.isOrientationInitialized()) {
                return;
            }
            Quaternionf tiltRot = state.getInterpolatedTilt(this.partialTickTime, this.encantation$scratchRot);
            if (!SplineCameraMath.isFinite(tiltRot)) {
                return;
            }
            encantation$applyTiltToCamera(tiltRot);
            return;
        }

        if (this.entity.getVehicle() instanceof AbstractMinecart exitCart) {
            MinecartEngineState state = ((SplineCartAccess) exitCart).encantation$getEngineState();
            if (state.isExitTiltBlending()) {
                Quaternionf blendedTilt = state.getInterpolatedExitTilt(this.partialTickTime, this.encantation$scratchRot);
                if (SplineCameraMath.isFinite(blendedTilt)) {
                    encantation$applyTiltToCamera(blendedTilt);
                }
            }
            return;
        }

        // Dismounted mid-spline: smoothly roll camera back to level via local dismount timer.
        Quaternionf dismountTilt = encantation$computeExitBlendTilt(this.encantation$scratchRot);
        if (dismountTilt != null) {
            encantation$applyTiltToCamera(dismountTilt);
        }
    }

    @Unique
    private double encantation$computeLocalEyeHeight(AbstractMinecart cart, Entity focusedEntity, float partialTick) {
        double seatOffsetY = cart.getPassengerRidingPosition(focusedEntity).y
                - cart.getY()
                - focusedEntity.getVehicleAttachmentPoint(cart).y;
        return seatOffsetY + Mth.lerp(partialTick, this.eyeHeightOld, this.eyeHeight);
    }

    @Unique
    private void encantation$applyTiltedCameraPosition(
            Vec3 cartPos, double localEyeY, Quaternionf tiltRot, boolean centerPivoted
    ) {
        if (centerPivoted) {
            Vec3 eye = MinecartMomentumPhysics.computeCenterPivotedEyePosition(cartPos, localEyeY, tiltRot);
            if (Double.isFinite(eye.x) && Double.isFinite(eye.y) && Double.isFinite(eye.z)) {
                this.setPosition(eye);
            }
            return;
        }
        this.encantation$scratchOffset.set(0.0D, localEyeY, 0.0D);
        tiltRot.transform(this.encantation$scratchOffset);
        if (Double.isFinite(this.encantation$scratchOffset.x)
                && Double.isFinite(this.encantation$scratchOffset.y)
                && Double.isFinite(this.encantation$scratchOffset.z)) {
            this.setPosition(cartPos.add(
                    this.encantation$scratchOffset.x,
                    this.encantation$scratchOffset.y,
                    this.encantation$scratchOffset.z
            ));
        }
    }

    @Unique
    private Quaternionf encantation$computeExitBlendTilt(Quaternionf out) {
        if (!this.encantation$exitingTilt) {
            return null;
        }
        float elapsed = (float) (Util.getMillis() - this.encantation$exitStartMillis);
        float progress = Mth.clamp(elapsed / ENCANTATION_EXIT_BLEND_MS, 0.0F, 1.0F);
        if (progress >= 1.0F) {
            this.encantation$exitingTilt = false;
            return null;
        }
        float easeOut = 1.0F - (1.0F - progress) * (1.0F - progress);
        Quaternionf blended = this.encantation$exitTiltRot.slerp(ENCANTATION_IDENTITY, easeOut, out);
        return SplineCameraMath.isFinite(blended) ? blended : null;
    }

    @Unique
    private void encantation$applyTiltToCamera(Quaternionf tiltRot) {
        SplineCameraMath.composeTiltCameraRotation(tiltRot, this.rotation, this.rotation);
        ENCANTATION_FORWARDS.rotate(this.rotation, this.forwards);
        ENCANTATION_UP.rotate(this.rotation, this.up);
        ENCANTATION_LEFT.rotate(this.rotation, this.left);
    }

    @Unique
    private static AbstractMinecart encantation$findRidingSplineCart(Entity focused) {
        if (focused == null) {
            return null;
        }
        Entity vehicle = focused.getVehicle();
        if (vehicle instanceof AbstractMinecart cart
                && ((SplineCartAccess) cart).encantation$getEngineState().shouldTiltCamera()) {
            return cart;
        }
        return null;
    }
}
