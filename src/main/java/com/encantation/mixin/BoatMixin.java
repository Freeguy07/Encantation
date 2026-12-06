package com.encantation.mixin;

import com.encantation.boat.BoatJumpAccess;
import com.encantation.boat.BoatJumpPhysics;
import com.encantation.config.EncantationConfig;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Extends horse-style charged jumping (up to 1.50 blocks) to vanilla and modded {@link Boat}
 * entities on water and land/ice, preserving horizontal momentum and suppressing vanilla's
 * 0.75x water-bobbing vertical damping during the brief ascent out of the water surface.
 */
@Mixin(Boat.class)
public abstract class BoatMixin implements BoatJumpAccess {
    @Shadow
    private Boat.Status status;

    @Shadow
    private Boat.Status oldStatus;

    @Unique
    private float encantation$pendingJumpScale;

    @Unique
    private int encantation$jumpCooldownTicks;

    @Unique
    private int encantation$waterExitGraceTicks;

    @Unique
    private boolean encantation$overrideWaterExitVy;

    @Unique
    private double encantation$savedWaterExitVy;

    @Override
    public void encantation$queuePendingJump(float jumpScale) {
        if (Float.isFinite(jumpScale) && jumpScale > 0.0F) {
            this.encantation$pendingJumpScale = Mth.clamp(jumpScale, 0.0F, 1.0F);
        }
    }

    @Override
    public int encantation$getJumpCooldownTicks() {
        return this.encantation$jumpCooldownTicks;
    }

    @Override
    public boolean encantation$canJumpFromCurrentStatus() {
        return BoatJumpPhysics.canJumpFromStatus(this.status);
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void encantation$tickBoatJumpCounters(CallbackInfo ci) {
        if (this.encantation$jumpCooldownTicks > 0) {
            this.encantation$jumpCooldownTicks--;
        }
        Boat self = (Boat) (Object) this;
        if (!self.isControlledByLocalInstance()) {
            this.encantation$pendingJumpScale = 0.0F;
            this.encantation$waterExitGraceTicks = 0;
            this.encantation$overrideWaterExitVy = false;
        }
    }

    @Inject(
            method = "tick",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/vehicle/Boat;floatBoat()V",
                    shift = At.Shift.AFTER
            )
    )
    private void encantation$applyQueuedBoatJump(CallbackInfo ci) {
        float pendingJump = this.encantation$pendingJumpScale;
        this.encantation$pendingJumpScale = 0.0F;
        if (pendingJump <= 0.0F) {
            return;
        }
        Boat self = (Boat) (Object) this;
        if (this.encantation$jumpCooldownTicks > 0
                || !BoatJumpPhysics.canJumpFromStatus(this.status)
                || !(self.getControllingPassenger() instanceof Player)
                || !EncantationConfig.isBoatJumpingEnabled(self.level().isClientSide)) {
            return;
        }
        double launchVy = BoatJumpPhysics.computeBoatJumpVelocity(pendingJump);
        if (launchVy <= 0.0D) {
            return;
        }
        Vec3 vel = self.getDeltaMovement();
        self.setDeltaMovement(vel.x, launchVy, vel.z);
        this.encantation$jumpCooldownTicks = BoatJumpPhysics.BOAT_JUMP_COOLDOWN_TICKS;
        this.encantation$waterExitGraceTicks = this.status == Boat.Status.IN_WATER
                ? BoatJumpPhysics.WATER_EXIT_GRACE_TICKS
                : 0;
    }

    @Inject(method = "floatBoat", at = @At("HEAD"))
    private void encantation$beginWaterExitJumpStep(CallbackInfo ci) {
        this.encantation$overrideWaterExitVy = false;
        if (this.encantation$waterExitGraceTicks <= 0) {
            return;
        }
        Boat self = (Boat) (Object) this;
        Vec3 vel = self.getDeltaMovement();
        if (this.status == Boat.Status.IN_WATER
                && this.oldStatus != Boat.Status.IN_AIR
                && vel.y > 0.0D) {
            this.encantation$savedWaterExitVy = vel.y - self.getGravity();
            this.encantation$overrideWaterExitVy = true;
            this.encantation$waterExitGraceTicks--;
        } else {
            this.encantation$waterExitGraceTicks = 0;
        }
    }

    @Inject(method = "floatBoat", at = @At("RETURN"))
    private void encantation$finishWaterExitJumpStep(CallbackInfo ci) {
        if (this.encantation$overrideWaterExitVy) {
            this.encantation$overrideWaterExitVy = false;
            Boat self = (Boat) (Object) this;
            Vec3 vel = self.getDeltaMovement();
            self.setDeltaMovement(vel.x, this.encantation$savedWaterExitVy, vel.z);
        }
    }
}
