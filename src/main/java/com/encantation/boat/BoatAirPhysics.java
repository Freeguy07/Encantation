package com.encantation.boat;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

import javax.annotation.Nullable;

/**
 * Pure ballistic tilt orientation math and fall-impact policy for airborne {@link Boat} entities.
 *
 * <p>Uses the same ballistic pitch curve ({@code atan2(vy, max(horizSpeed, 0.14))} clamped to
 * {@code ±70°}) and slerp cadence ({@code 0.35} in air, {@code 0.50} leveling on water/land) as
 * airborne minecarts in {@link com.encantation.rail.MinecartMomentumPhysics}, while emitting a pure
 * world-space tilt quaternion so the boat's own yaw steering, paddles, and passenger clamping stay
 * untouched.
 */
public final class BoatAirPhysics {
    public static final boolean DEFAULT_AIRBORNE_TILT_ENABLED = true;
    public static final boolean DEFAULT_FALL_IMPACT_DAMAGE_ENABLED = true;

    public static final double PITCH_HORIZ_FLOOR = 0.14D;
    public static final double MAX_AIRBORNE_PITCH_DEG = 70.0D;
    public static final float AIRBORNE_TILT_SLERP_ALPHA = 0.35F;
    public static final float LEVEL_RECOVERY_SLERP_ALPHA = 0.50F;
    public static final float IDENTITY_SNAP_W_THRESHOLD = 0.99999F;

    public static final double LAND_IMPACT_DROP_THRESHOLD = 3.0D;
    public static final double WATER_IMPACT_DROP_THRESHOLD = 8.0D;
    public static final float IMPACT_HURT_AMOUNT = 1.0F;
    public static final double TELEPORT_RESET_DELTA_Y = 16.0D;
    public static final double TELEPORT_MAX_DISP_SQ = TELEPORT_RESET_DELTA_Y * TELEPORT_RESET_DELTA_Y;

    private static final double MIN_HORIZ_VEL_SQ = 1.0E-4D;
    private static final double MIN_SPEED_SQ_FOR_TILT = 1.0E-6D;
    private static final Quaternionf IDENTITY = new Quaternionf();

    private BoatAirPhysics() {
    }

    /**
     * Computes a pure world-space ballistic tilt quaternion aligning the boat with its 3D movement
     * velocity {@code velocity}, without modifying horizontal yaw.
     *
     * <p>When moving horizontally ({@code horizLenSq > 1e-4}), the tilt axis is perpendicular to the
     * horizontal velocity direction {@code (hz, 0, -hx)} so the boat tilts directly into its flight
     * direction (nose/side pitched up when ascending, down when falling). When moving purely
     * vertically, the tilt axis falls back to the boat's current heading from {@code boatYRotDeg}.
     */
    public static Quaternionf computeBallisticTilt(Vec3 velocity, float boatYRotDeg, Quaternionf out) {
        if (velocity == null
                || !Double.isFinite(velocity.x)
                || !Double.isFinite(velocity.y)
                || !Double.isFinite(velocity.z)
                || velocity.lengthSqr() <= MIN_SPEED_SQ_FOR_TILT) {
            return out.identity();
        }
        double horizLenSq = velocity.x * velocity.x + velocity.z * velocity.z;
        double hx;
        double hz;
        double horizSpeed;
        if (horizLenSq > MIN_HORIZ_VEL_SQ) {
            horizSpeed = Math.sqrt(horizLenSq);
            hx = velocity.x / horizSpeed;
            hz = velocity.z / horizSpeed;
        } else {
            double yawRad = Float.isFinite(boatYRotDeg) ? Math.toRadians(boatYRotDeg) : 0.0D;
            hx = -Math.sin(yawRad);
            hz = Math.cos(yawRad);
            horizSpeed = 0.0D;
        }
        double pitchRad = Mth.clamp(
                Math.atan2(velocity.y, Math.max(horizSpeed, PITCH_HORIZ_FLOOR)),
                Math.toRadians(-MAX_AIRBORNE_PITCH_DEG),
                Math.toRadians(MAX_AIRBORNE_PITCH_DEG)
        );
        if (Math.abs(pitchRad) < 1.0E-5D) {
            return out.identity();
        }
        // Horizontal right axis is (0, 1, 0) x (hx, 0, hz) = (hz, 0, -hx).
        // Rotating by -pitchRad around right pitches +forward up for pitchRad > 0 and down for pitchRad < 0.
        return out.fromAxisAngleRad((float) hz, 0.0F, (float) -hx, (float) -pitchRad).normalize();
    }

    /**
     * Advances {@code current} one tick toward {@code target} along the shortest arc. When
     * {@code airborne} is {@code false}, smoothly recovers toward identity and snaps cleanly once
     * within {@link #IDENTITY_SNAP_W_THRESHOLD}.
     */
    public static void stepTiltQuaternion(Quaternionf current, @Nullable Quaternionf target, boolean airborne) {
        Quaternionf goal = (airborne && target != null && isFinite(target))
                ? new Quaternionf(target)
                : new Quaternionf(IDENTITY);
        if (!isFinite(current)) {
            current.identity();
        }
        if (current.dot(goal) < 0.0F) {
            goal.mul(-1.0F);
        }
        float alpha = airborne ? AIRBORNE_TILT_SLERP_ALPHA : LEVEL_RECOVERY_SLERP_ALPHA;
        current.slerp(goal, alpha).normalize();
        if (!airborne && Math.abs(current.w) >= IDENTITY_SNAP_W_THRESHOLD) {
            current.identity();
        }
    }

    /**
     * Returns whether {@code q} is close enough to identity that rendering can skip applying it.
     */
    public static boolean isEffectivelyIdentity(@Nullable Quaternionf q) {
        return q == null || !isFinite(q) || Math.abs(q.w) >= IDENTITY_SNAP_W_THRESHOLD;
    }

    public static boolean isFinite(@Nullable Quaternionf q) {
        return q != null
                && Float.isFinite(q.x)
                && Float.isFinite(q.y)
                && Float.isFinite(q.z)
                && Float.isFinite(q.w);
    }

    /**
     * Returns whether a {@link Boat.Status} represents water support/immersion rather than air or land.
     */
    public static boolean isWaterStatus(@Nullable Boat.Status status) {
        return status == Boat.Status.IN_WATER
                || status == Boat.Status.UNDER_WATER
                || status == Boat.Status.UNDER_FLOWING_WATER;
    }

    /**
     * Returns whether a boat landing after falling {@code dropHeight} blocks onto water or land
     * should take a player-hit-equivalent impact.
     */
    public static boolean shouldTriggerFallImpact(double dropHeight, boolean waterLanding) {
        if (!Double.isFinite(dropHeight) || dropHeight <= 0.0D) {
            return false;
        }
        double threshold = waterLanding ? WATER_IMPACT_DROP_THRESHOLD : LAND_IMPACT_DROP_THRESHOLD;
        return dropHeight > threshold;
    }
}
