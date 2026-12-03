package com.encantation.rail;

import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Pure camera & passenger orientation math for riding minecarts along 3D spline rails.
 * <p>
 * Separates a track's full 3D orientation ({@code trackRot}, mapping local {@code +Z} to track
 * forward and local {@code +Y} to track up) into two orthogonal components:
 * <ol>
 *     <li><b>Incremental horizontal Minecraft yaw ({@code trackedMcYawRad})</b>: updated each tick
 *         from the world-{@code Y} twist of {@code currTrackRot * conj(prevTrackRot)} (plus gentle
 *         holonomy alignment when upright). Applied directly to the riding player's {@code yRot}
 *         so {@code getLookAngle()}, {@code W/S} throttle, crosshair aiming, and 3rd-person body
 *         facing stay 100% synchronized with the camera through any turn.</li>
 *     <li><b>Pure 3D tilt ({@code tiltRot = trackRot * RotY(+trackedMcYawRad)})</b>: equals
 *         {@code IDENTITY} on any flat horizontal track and isolates pure pitch, banking roll,
 *         vertical wall climb, and 360-degree upside-down loop inversion with zero gimbal lock.
 *         Applied to the camera and to 3rd-person passengers.</li>
 * </ol>
 */
public final class SplineCameraMath {
    private static final float HORIZONTAL_EPS_SQ = 1.0E-6F;
    private static final float TWIST_EPS_SQ = 1.0E-10F;
    private static final float HOLONOMY_UP_THRESHOLD = 0.35F;

    private SplineCameraMath() {
    }

    /**
     * Extracts the Minecraft horizontal yaw angle in radians ({@code atan2(-fwd.x, fwd.z)}) from a
     * track basis quaternion whose local {@code +Z} is forward and local {@code +Y} is track up.
     * Falls back smoothly to the track's horizontal up axis when traveling straight vertically.
     */
    public static float extractHorizontalYawRad(Quaternionf trackOrientation) {
        if (!isFinite(trackOrientation)) {
            return 0.0F;
        }
        Vector3f fwd = new Vector3f(0.0F, 0.0F, 1.0F).rotate(trackOrientation);
        float horizSq = fwd.x * fwd.x + fwd.z * fwd.z;
        if (horizSq > HORIZONTAL_EPS_SQ) {
            return (float) Math.atan2(-fwd.x, fwd.z);
        }
        Vector3f up = new Vector3f(0.0F, 1.0F, 0.0F).rotate(trackOrientation);
        float hx = fwd.y >= 0.0F ? -up.x : up.x;
        float hz = fwd.y >= 0.0F ? -up.z : up.z;
        if (hx * hx + hz * hz > HORIZONTAL_EPS_SQ) {
            return (float) Math.atan2(-hx, hz);
        }
        return 0.0F;
    }

    /**
     * Computes the incremental Minecraft yaw change in radians (clockwise around world {@code +Y})
     * produced by rotating from {@code prevTrackRot} to {@code currTrackRot}.
     * <p>
     * Uses the world-{@code Y} twist of {@code delta = curr * conj(prev)}:
     * <ul>
     *     <li>Exact horizontal yaw delta on flat curves and banked turns.</li>
     *     <li>Strictly {@code 0} through pure vertical 360-degree loops (zero gimbal flip at the apex).</li>
     * </ul>
     */
    public static float extractIncrementalMcYawDeltaRad(Quaternionf prevTrackRot, Quaternionf currTrackRot) {
        if (!isFinite(prevTrackRot) || !isFinite(currTrackRot)) {
            return 0.0F;
        }
        float dot = prevTrackRot.dot(currTrackRot);
        Quaternionf prevAligned = new Quaternionf(prevTrackRot);
        if (dot < 0.0F) {
            prevAligned.mul(-1.0F);
        }
        Quaternionf delta = new Quaternionf(currTrackRot).mul(prevAligned.conjugate());
        float twistNormSq = delta.y * delta.y + delta.w * delta.w;
        if (twistNormSq <= TWIST_EPS_SQ) {
            return 0.0F;
        }
        // Right-handed rotation around world +Y is +alpha; Minecraft yRot increases clockwise (-alpha).
        float alpha = 2.0F * (float) Math.atan2(delta.y, delta.w);
        return wrapRadians(-alpha);
    }

    /**
     * Advances {@code prevTrackedMcYawRad} from {@code prevTrackRot} to {@code currTrackRot},
     * including smooth spherical-holonomy correction when upright so returning from 3D spirals to
     * flat ground always converges to exact {@code tiltRot == IDENTITY} without ever disturbing
     * vertical wall climbs or upside-down loops.
     */
    public static float advanceTrackedMcYawRad(
            float prevTrackedMcYawRad,
            Quaternionf prevTrackRot,
            Quaternionf currTrackRot
    ) {
        if (!Float.isFinite(prevTrackedMcYawRad) || !isFinite(currTrackRot)) {
            return isFinite(currTrackRot) ? extractHorizontalYawRad(currTrackRot) : 0.0F;
        }
        float delta = isFinite(prevTrackRot)
                ? extractIncrementalMcYawDeltaRad(prevTrackRot, currTrackRot)
                : 0.0F;
        float updated = wrapRadians(prevTrackedMcYawRad + delta);

        // Gently bleed any residual spherical-holonomy yaw into trackedMcYawRad when upright.
        // Because shifting yaw between tiltRot and player.yRot cancels identically in the camera
        // view (RotY(+d) * RotY(-d) = I), this keeps tiltRot == IDENTITY on flat tracks with zero snap.
        Vector3f trackUp = new Vector3f(0.0F, 1.0F, 0.0F).rotate(currTrackRot);
        if (trackUp.y > HOLONOMY_UP_THRESHOLD) {
            float upWeight = Math.min(1.0F, (trackUp.y - HOLONOMY_UP_THRESHOLD) / (1.0F - HOLONOMY_UP_THRESHOLD));
            Quaternionf tilt = extractTiltQuaternion(currTrackRot, updated, new Quaternionf());
            float twistNormSq = tilt.y * tilt.y + tilt.w * tilt.w;
            if (twistNormSq > TWIST_EPS_SQ) {
                float residualMcYaw = wrapRadians(-2.0F * (float) Math.atan2(tilt.y, tilt.w));
                updated = wrapRadians(updated + residualMcYaw * upWeight);
            }
        }
        return updated;
    }

    /**
     * Extracts the pure 3D tilt rotation ({@code trackRot * RotY(+trackedMcYawRad)}) into {@code out}.
     * <p>
     * Equals {@code IDENTITY} on flat tracks of any heading, and isolates pitch, banking roll,
     * vertical wall climbs, and upside-down loop inversions without duplicating horizontal world yaw.
     */
    public static Quaternionf extractTiltQuaternion(
            Quaternionf trackRot,
            float trackedMcYawRad,
            Quaternionf out
    ) {
        if (!isFinite(trackRot) || !Float.isFinite(trackedMcYawRad)) {
            return out.identity();
        }
        Quaternionf tilt = new Quaternionf(trackRot).rotateY(trackedMcYawRad);
        tilt.normalize();
        return out.set(tilt);
    }

    /**
     * Composes {@code tiltRot * vanillaCameraRot} into {@code out}. Safe when {@code out} aliases
     * either input quaternion.
     */
    public static Quaternionf composeTiltCameraRotation(
            Quaternionf tiltRot,
            Quaternionf vanillaCameraRot,
            Quaternionf out
    ) {
        if (!isFinite(tiltRot) || !isFinite(vanillaCameraRot)) {
            return out.set(isFinite(vanillaCameraRot) ? vanillaCameraRot : new Quaternionf());
        }
        Quaternionf composed = new Quaternionf(tiltRot).mul(vanillaCameraRot).normalize();
        return out.set(composed);
    }

    /**
     * Interpolates shortest-arc angle in radians from {@code prevRad} to {@code currRad}.
     */
    public static float lerpAngleRad(float prevRad, float currRad, float alpha) {
        if (!Float.isFinite(prevRad) || !Float.isFinite(currRad)) {
            return Float.isFinite(currRad) ? currRad : 0.0F;
        }
        float clamped = Math.max(0.0F, Math.min(1.0F, alpha));
        float diff = wrapRadians(currRad - prevRad);
        return wrapRadians(prevRad + diff * clamped);
    }

    /**
     * Applies a local 180-degree rotation around the track's {@code +Y} up axis when {@code flip}
     * is {@code true}, keeping {@code up} invariant while reversing {@code forward} and {@code right}.
     */
    public static Quaternionf applyVisualFlip(Quaternionf rawOrientation, boolean flip, Quaternionf out) {
        if (!isFinite(rawOrientation)) {
            return out.identity();
        }
        out.set(rawOrientation);
        if (flip) {
            out.rotateY((float) Math.PI);
        }
        return out.normalize();
    }

    public static float wrapRadians(float radians) {
        if (!Float.isFinite(radians)) {
            return 0.0F;
        }
        float twoPi = (float) (Math.PI * 2.0D);
        float wrapped = radians % twoPi;
        if (wrapped >= (float) Math.PI) {
            wrapped -= twoPi;
        }
        if (wrapped < -(float) Math.PI) {
            wrapped += twoPi;
        }
        return wrapped;
    }

    public static float wrapDegrees(float degrees) {
        if (!Float.isFinite(degrees)) {
            return 0.0F;
        }
        float wrapped = degrees % 360.0F;
        if (wrapped >= 180.0F) {
            wrapped -= 360.0F;
        }
        if (wrapped < -180.0F) {
            wrapped += 360.0F;
        }
        return wrapped;
    }

    public static boolean isFinite(Quaternionf q) {
        return q != null
                && Float.isFinite(q.x)
                && Float.isFinite(q.y)
                && Float.isFinite(q.z)
                && Float.isFinite(q.w);
    }
}
