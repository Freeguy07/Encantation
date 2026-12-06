package com.encantation.boat;

import com.encantation.config.EncantationConfig;
import com.encantation.rail.MinecartMomentumPhysics;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.Boat;

import javax.annotation.Nullable;

/**
 * Pure physics calibration and eligibility checks for horse-style charged boat jumping.
 *
 * <p>Unlike minecarts (which apply {@code AIR_DRAG = 0.98} vertically), vanilla {@link Boat}
 * subtracts {@code getGravity()} ({@code 0.04} on Overworld/Nether) each tick with no vertical
 * air drag. Calibrating directly against {@code Boat}'s discrete tick loop ensures a full-charge
 * jump peaks at {@link #MAX_BOAT_JUMP_HEIGHT} ({@code 1.50} blocks) on both water and land/ice.
 */
public final class BoatJumpPhysics {
    public static final boolean DEFAULT_ENABLED = true;

    public static final double MAX_BOAT_JUMP_HEIGHT = MinecartMomentumPhysics.MAX_MINECART_JUMP_HEIGHT;
    public static final double DEFAULT_BOAT_GRAVITY = 0.04D;
    public static final int BOAT_JUMP_COOLDOWN_TICKS = MinecartMomentumPhysics.MINECART_JUMP_COOLDOWN_TICKS;
    public static final int WATER_EXIT_GRACE_TICKS = 10;

    public static final double MAX_BOAT_JUMP_VERTICAL_VELOCITY = solveBoatLaunchVelocityForHeight(
            MAX_BOAT_JUMP_HEIGHT, DEFAULT_BOAT_GRAVITY
    );

    private BoatJumpPhysics() {
    }

    /**
     * Returns whether a boat in the given vanilla {@link Boat.Status} is supported on a jumpable
     * surface (floating on water/fluid or resting on land/ice). Airborne and submerged states
     * cannot initiate a jump.
     */
    public static boolean canJumpFromStatus(@Nullable Boat.Status status) {
        return status == Boat.Status.IN_WATER || status == Boat.Status.ON_LAND;
    }

    /**
     * Returns whether {@code player} is the active driver of {@code boat} and eligible to charge
     * a jump right now.
     */
    public static boolean canPlayerChargeJump(@Nullable Player player, @Nullable Boat boat) {
        if (player == null
                || boat == null
                || !boat.isAlive()
                || boat.getControllingPassenger() != player) {
            return false;
        }
        boolean clientSide = boat.level().isClientSide;
        if (!EncantationConfig.isBoatJumpingEnabled(clientSide)) {
            return false;
        }
        BoatJumpAccess access = (BoatJumpAccess) boat;
        return access.encantation$canJumpFromCurrentStatus()
                && access.encantation$getJumpCooldownTicks() <= 0;
    }

    /**
     * Simulates the exact discrete-tick vertical apex height reached by a {@link Boat} when
     * {@code initialVy} is applied after {@code floatBoat()} on the launch tick and reduced by
     * {@code gravity} each subsequent tick with no vertical air drag.
     */
    public static double simulateDiscreteBoatJumpApex(double initialVy, double gravity) {
        if (initialVy <= 0.0D || gravity <= 0.0D) {
            return 0.0D;
        }
        double y = 0.0D;
        double vy = initialVy;
        for (int tick = 0; tick < 256 && vy > 0.0D; tick++) {
            y += vy;
            vy -= gravity;
        }
        return y;
    }

    /**
     * Solves for the exact launch velocity {@code v0} whose discrete {@link Boat} trajectory peaks
     * at {@code targetHeight} blocks under per-tick {@code gravity}.
     */
    public static double solveBoatLaunchVelocityForHeight(double targetHeight, double gravity) {
        if (targetHeight <= 0.0D || gravity <= 0.0D) {
            return 0.0D;
        }
        double lo = 0.0D;
        double hi = Math.max(gravity * 2.0D, Math.sqrt(2.0D * gravity * targetHeight) * 2.0D + gravity);
        while (simulateDiscreteBoatJumpApex(hi, gravity) < targetHeight && hi < 16.0D) {
            hi *= 2.0D;
        }
        for (int i = 0; i < 60; i++) {
            double mid = 0.5D * (lo + hi);
            if (simulateDiscreteBoatJumpApex(mid, gravity) < targetHeight) {
                lo = mid;
            } else {
                hi = mid;
            }
        }
        return 0.5D * (lo + hi);
    }

    /**
     * Maps a normalized horse jump charge {@code jumpScale} in {@code (0, 1]} to an upward launch
     * velocity calibrated so {@code jumpScale == 1.0} peaks at {@link #MAX_BOAT_JUMP_HEIGHT}
     * ({@code 1.50} blocks) and partial charges scale jump height proportionally.
     */
    public static double computeBoatJumpVelocity(float jumpScale) {
        if (!Float.isFinite(jumpScale) || jumpScale <= 0.0F) {
            return 0.0D;
        }
        double clampedScale = Mth.clamp(jumpScale, 0.0F, 1.0F);
        if (clampedScale >= 0.999D) {
            return MAX_BOAT_JUMP_VERTICAL_VELOCITY;
        }
        return solveBoatLaunchVelocityForHeight(
                MAX_BOAT_JUMP_HEIGHT * clampedScale,
                DEFAULT_BOAT_GRAVITY
        );
    }
}
