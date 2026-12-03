package com.encantation.mixin;

import com.encantation.config.EncantationConfig;
import com.encantation.rail.MinecartEngine;
import com.encantation.rail.MinecartEngineState;
import com.encantation.rail.MinecartMomentumPhysics;
import com.encantation.rail.SplineCartAccess;
import com.encantation.turtle.TurtleUpgradeHelper;
import com.encantation.wetness.WetnessHelper;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public abstract class EntityMixin {
    @Inject(method = "push(Lnet/minecraft/world/entity/Entity;)V", at = @At("HEAD"), cancellable = true)
    private void encantation$capPlayerPushingMinecart(Entity entity, CallbackInfo ci) {
        if ((Object) this instanceof Player player
                && entity instanceof AbstractMinecart cart
                && !player.level().isClientSide
                && !cart.hasPassenger(player)
                && !player.noPhysics
                && !cart.noPhysics
                && EncantationConfig.isMinecartMomentumPhysicsEnabled(false)) {
            MinecartEngine.applyPlayerBodyPush(cart, player);
            ci.cancel();
        }
    }

    @Inject(method = "setRemainingFireTicks", at = @At("HEAD"), cancellable = true)
    private void encantation$extinguishWhenWet(int ticks, CallbackInfo ci) {
        if (ticks > 0
                && (Object) this instanceof LivingEntity living
                && !living.level().isClientSide()
                && WetnessHelper.isWet(living)) {
            WetnessHelper.extinguishFromWetness(living);
            ci.cancel();
        }
    }

    @ModifyReturnValue(method = "getMaxAirSupply", at = @At("RETURN"))
    private int encantation$doubleMaxAirWithTurtleShell(int originalMaxAir) {
        if ((Object) this instanceof Player player) {
            return TurtleUpgradeHelper.computePlayerMaxAirSupply(player, originalMaxAir);
        }
        return originalMaxAir;
    }

    /**
     * Offsets light sampling for engine-managed minecarts along their surface up normal (open air
     * side) so upside-down ceiling carts and wall carts never probe inside the solid supporting
     * block and turn pitch black.
     */
    @ModifyReturnValue(method = "getLightProbePosition(F)Lnet/minecraft/world/phys/Vec3;", at = @At("RETURN"))
    private Vec3 encantation$offsetMinecartLightProbe(Vec3 originalProbe, float partialTicks) {
        if ((Object) this instanceof AbstractMinecart cart) {
            MinecartEngineState state = ((SplineCartAccess) cart).encantation$getEngineState();
            if (MinecartEngine.isEngineManagingCart(cart, state)) {
                Level level = cart.level();
                Vec3 curvePos = state.isOnTrack()
                        ? state.getInterpolatedTrackPosition(level, cart, partialTicks)
                        : null;
                Vec3 cartPos = curvePos != null ? curvePos : cart.getPosition(partialTicks);
                if (state.isOnTrack()) {
                    Vec3 trackUp = state.getInterpolatedTrackUp(partialTicks);
                    Vec3 probe = MinecartMomentumPhysics.computeLightProbePoint(
                            cartPos, trackUp, MinecartMomentumPhysics.CART_HALF_HEIGHT
                    );
                    BlockPos probeBlock = BlockPos.containing(probe);
                    if (level.isLoaded(probeBlock) && level.getBlockState(probeBlock).isSolidRender(level, probeBlock)) {
                        probe = MinecartMomentumPhysics.computeLightProbePoint(cartPos, trackUp, 0.65D);
                    }
                    return probe;
                }
                return cartPos.add(0.0D, MinecartMomentumPhysics.CART_HALF_HEIGHT, 0.0D);
            }
        }
        return originalProbe;
    }

    @ModifyReturnValue(method = "getEyePosition()Lnet/minecraft/world/phys/Vec3;", at = @At("RETURN"))
    private Vec3 encantation$rotateEyePositionOnSplineCart(Vec3 originalEyePos) {
        Entity self = (Entity) (Object) this;
        Entity vehicle = self.getVehicle();
        if (vehicle instanceof AbstractMinecart cart) {
            MinecartEngineState state = ((SplineCartAccess) cart).encantation$getEngineState();
            Quaternionf rot = null;
            boolean centerPivoted = false;
            if (state.shouldTiltCamera()) {
                rot = state.getInterpolatedTilt(1.0F, new Quaternionf());
            } else if (state.isExitTiltBlending()) {
                rot = state.getInterpolatedExitTilt(1.0F, new Quaternionf());
                centerPivoted = state.isExitTiltCenterPivoted();
            }
            if (rot != null) {
                Vec3 cartPos = cart.position();
                double localEyeY = (cart.getPassengerRidingPosition(self).y
                        - cart.getY()
                        - self.getVehicleAttachmentPoint(cart).y) + self.getEyeHeight();
                Vec3 eye = centerPivoted
                        ? MinecartMomentumPhysics.computeCenterPivotedEyePosition(cartPos, localEyeY, rot)
                        : encantation$rotateFootPivotedEye(cartPos, localEyeY, rot);
                if (eye != null) {
                    return eye;
                }
            }
        }
        return originalEyePos;
    }

    @ModifyReturnValue(method = "getEyePosition(F)Lnet/minecraft/world/phys/Vec3;", at = @At("RETURN"))
    private Vec3 encantation$rotateInterpolatedEyePositionOnSplineCart(Vec3 originalEyePos, float partialTicks) {
        Entity self = (Entity) (Object) this;
        Entity vehicle = self.getVehicle();
        if (vehicle instanceof AbstractMinecart cart) {
            MinecartEngineState state = ((SplineCartAccess) cart).encantation$getEngineState();
            Quaternionf rot = null;
            boolean centerPivoted = false;
            if (state.shouldTiltCamera()) {
                rot = state.getInterpolatedTilt(partialTicks, new Quaternionf());
            } else if (state.isExitTiltBlending()) {
                rot = state.getInterpolatedExitTilt(partialTicks, new Quaternionf());
                centerPivoted = state.isExitTiltCenterPivoted();
            }
            if (rot != null) {
                Vec3 curvePos = state.shouldTiltCamera()
                        ? state.getInterpolatedTrackPosition(cart.level(), cart, partialTicks)
                        : null;
                Vec3 cartPos = curvePos != null ? curvePos : cart.getPosition(partialTicks);
                double localEyeY = (cart.getPassengerRidingPosition(self).y
                        - cart.getY()
                        - self.getVehicleAttachmentPoint(cart).y) + self.getEyeHeight();
                Vec3 eye = centerPivoted
                        ? MinecartMomentumPhysics.computeCenterPivotedEyePosition(cartPos, localEyeY, rot)
                        : encantation$rotateFootPivotedEye(cartPos, localEyeY, rot);
                if (eye != null) {
                    return eye;
                }
            }
        }
        return originalEyePos;
    }

    private static Vec3 encantation$rotateFootPivotedEye(Vec3 cartPos, double localEyeY, Quaternionf rot) {
        Vector3d rotated = new Vector3d(0.0D, localEyeY, 0.0D);
        rot.transform(rotated);
        if (Double.isFinite(rotated.x) && Double.isFinite(rotated.y) && Double.isFinite(rotated.z)) {
            return cartPos.add(rotated.x, rotated.y, rotated.z);
        }
        return null;
    }
}
