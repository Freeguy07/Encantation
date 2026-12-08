package com.encantation.mixin;

import com.encantation.boat.BoatAirPhysics;
import com.encantation.boat.BoatJumpAccess;
import com.encantation.boat.BoatJumpPhysics;
import com.encantation.boat.BoatTiltAccess;
import com.encantation.config.EncantationConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Extends {@link Boat} entities with:
 * <ul>
 *     <li>Horse-style charged jumping (up to 1.50 blocks) on water and land/ice.</li>
 *     <li>Client-side ballistic airborne tilting into the movement direction, matching airborne minecarts.</li>
 *     <li>Server-side fall-impact damage ({@code hurt(fall, 1.0F)}, like a single bare-hand player hit)
 *         when landing on land after dropping {@code > 3} blocks or entering water after dropping
 *         {@code > 8} blocks, replacing vanilla's plank/stick shattering.</li>
 * </ul>
 */
@Mixin(Boat.class)
public abstract class BoatMixin extends VehicleEntity implements BoatJumpAccess, BoatTiltAccess {
    @Shadow
    private Boat.Status status;

    @Shadow
    private Boat.Status oldStatus;

    @Shadow
    private double lastYd;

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

    @Unique
    private final Quaternionf encantation$prevAirTilt = new Quaternionf();

    @Unique
    private final Quaternionf encantation$currAirTilt = new Quaternionf();

    @Unique
    private final Quaternionf encantation$scratchAirTilt = new Quaternionf();

    @Unique
    private boolean encantation$airTiltActive;

    @Unique
    private double encantation$airbornePeakY = Double.NaN;

    @Unique
    private double encantation$prevServerY;

    @Unique
    private boolean encantation$hasPrevServerY;

    protected BoatMixin(EntityType<?> entityType, Level level) {
        super(entityType, level);
    }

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

    @Override
    public boolean encantation$hasActiveAirTilt() {
        return this.encantation$airTiltActive;
    }

    @Override
    public Quaternionf encantation$getInterpolatedAirTilt(float partialTick, Quaternionf out) {
        if (!this.encantation$airTiltActive) {
            return out.identity();
        }
        return this.encantation$prevAirTilt.slerp(
                this.encantation$currAirTilt,
                Mth.clamp(partialTick, 0.0F, 1.0F),
                out
        );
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
                    value = "FIELD",
                    target = "Lnet/minecraft/world/entity/vehicle/Boat;status:Lnet/minecraft/world/entity/vehicle/Boat$Status;",
                    opcode = Opcodes.PUTFIELD,
                    ordinal = 0,
                    shift = At.Shift.AFTER
            )
    )
    private void encantation$trackServerAirborneDrop(CallbackInfo ci) {
        Boat self = (Boat) (Object) this;
        if (self.level().isClientSide) {
            return;
        }
        double currentY = self.getY();
        if (!EncantationConfig.getLocalBoatFallImpactDamageEnabled()
                || !self.isAlive()
                || self.isPassenger()) {
            this.encantation$airbornePeakY = Double.NaN;
            this.encantation$prevServerY = currentY;
            this.encantation$hasPrevServerY = true;
            return;
        }
        if (this.encantation$hasPrevServerY
                && Math.abs(currentY - this.encantation$prevServerY) > BoatAirPhysics.TELEPORT_RESET_DELTA_Y) {
            this.encantation$airbornePeakY = Double.NaN;
        }
        if (this.stuckSpeedMultiplier.lengthSqr() > 1.0E-7D) {
            this.encantation$airbornePeakY = this.status == Boat.Status.IN_AIR ? currentY : Double.NaN;
            this.encantation$prevServerY = currentY;
            this.encantation$hasPrevServerY = true;
            return;
        }
        if (this.status == Boat.Status.IN_AIR) {
            if (Double.isNaN(this.encantation$airbornePeakY)) {
                this.encantation$airbornePeakY = this.encantation$hasPrevServerY
                        ? Math.max(this.encantation$prevServerY, currentY)
                        : currentY;
            } else {
                this.encantation$airbornePeakY = Math.max(this.encantation$airbornePeakY, currentY);
            }
        } else if (!Double.isNaN(this.encantation$airbornePeakY)) {
            this.encantation$resolveFallImpactIfAirborne(self);
        }
        this.encantation$prevServerY = currentY;
        this.encantation$hasPrevServerY = true;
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

    @Inject(method = "tick", at = @At("TAIL"))
    private void encantation$tickClientAirborneTilt(CallbackInfo ci) {
        Boat self = (Boat) (Object) this;
        if (!self.level().isClientSide) {
            return;
        }
        if (!EncantationConfig.getLocalBoatAirborneTiltEnabled()) {
            if (this.encantation$airTiltActive) {
                this.encantation$prevAirTilt.identity();
                this.encantation$currAirTilt.identity();
                this.encantation$airTiltActive = false;
            }
            return;
        }
        this.encantation$prevAirTilt.set(this.encantation$currAirTilt);
        Vec3 observedVel;
        if (self.isControlledByLocalInstance()) {
            observedVel = self.getDeltaMovement();
        } else {
            observedVel = new Vec3(self.getX() - self.xo, self.getY() - self.yo, self.getZ() - self.zo);
            if (observedVel.lengthSqr() > BoatAirPhysics.TELEPORT_MAX_DISP_SQ) {
                observedVel = Vec3.ZERO;
            }
        }
        boolean airborne = this.status == Boat.Status.IN_AIR
                || (self.isControlledByLocalInstance()
                        && !self.onGround()
                        && observedVel.y > 0.15D
                        && this.encantation$jumpCooldownTicks > 0);
        if (airborne) {
            Quaternionf target = BoatAirPhysics.computeBallisticTilt(
                    observedVel, self.getYRot(), this.encantation$scratchAirTilt
            );
            BoatAirPhysics.stepTiltQuaternion(this.encantation$currAirTilt, target, true);
        } else if (this.encantation$airTiltActive) {
            BoatAirPhysics.stepTiltQuaternion(this.encantation$currAirTilt, null, false);
        }
        this.encantation$airTiltActive = !BoatAirPhysics.isEffectivelyIdentity(this.encantation$prevAirTilt)
                || !BoatAirPhysics.isEffectivelyIdentity(this.encantation$currAirTilt);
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

    @Inject(method = "checkFallDamage", at = @At("HEAD"), cancellable = true)
    private void encantation$replaceVanillaFallDamage(
            double y, boolean onGround, BlockState state, BlockPos pos, CallbackInfo ci
    ) {
        Boat self = (Boat) (Object) this;
        if (!onGround
                || self.isPassenger()
                || self.level().isClientSide
                || !EncantationConfig.getLocalBoatFallImpactDamageEnabled()) {
            return;
        }
        this.lastYd = self.getDeltaMovement().y;
        if (!Double.isNaN(this.encantation$airbornePeakY)) {
            this.encantation$resolveFallImpactIfAirborne(self);
        }
        self.resetFallDistance();
        ci.cancel();
    }

    @Unique
    private void encantation$resolveFallImpactIfAirborne(Boat self) {
        double peakY = this.encantation$airbornePeakY;
        this.encantation$airbornePeakY = Double.NaN;
        if (!Double.isFinite(peakY) || !self.isAlive()) {
            return;
        }
        double dropHeight = peakY - self.getY();
        boolean waterLanding = BoatAirPhysics.isWaterStatus(this.status)
                || self.isInWater()
                || self.canBoatInFluid(self.level().getFluidState(self.blockPosition()));
        if (BoatAirPhysics.shouldTriggerFallImpact(dropHeight, waterLanding)) {
            self.hurt(self.damageSources().fall(), BoatAirPhysics.IMPACT_HURT_AMOUNT);
        }
    }
}
