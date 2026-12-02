package com.encantation.stealth;

/**
 * Pure, allocation-free geometry and timing helpers for Encantation's crouch-stealth
 * perception cone and mob notice alert sound pitch/cooldown calculations.
 */
public final class StealthMath {
    public static final boolean DEFAULT_ENABLED = true;
    public static final boolean DEFAULT_NOTICE_SOUND_ENABLED = true;
    public static final double DEFAULT_FOV_DEGREES = 120.0D;
    public static final double MIN_FOV_DEGREES = 30.0D;
    public static final double MAX_FOV_DEGREES = 180.0D;

    public static final long NOTICE_SOUND_COOLDOWN_TICKS = 100L;
    public static final long AVOID_CHASE_RESET_TICKS = 40L;
    public static final float NOTICE_PITCH_VOICE_BASELINE = 0.8F;
    public static final float NOTICE_PITCH_VOICE_SCALE = 0.45F;
    public static final float NOTICE_PITCH_JITTER = 0.25F;
    public static final float MIN_NOTICE_PITCH = 1.45F;
    public static final float MAX_NOTICE_PITCH = 2.0F;
    public static final float MIN_NOTICE_VOLUME = 0.65F;
    public static final float MAX_NOTICE_VOLUME = 1.5F;

    private static final double COINCIDENT_DIST_SQ = 1.0E-4D;
    private static final double DEG_TO_RAD = Math.PI / 180.0D;

    private StealthMath() {
    }

    /**
     * Sanitizes a configured mob field-of-vision angle (in degrees) into
     * [{@value #MIN_FOV_DEGREES}, {@value #MAX_FOV_DEGREES}].
     */
    public static double sanitizeFovDegrees(double fovDegrees) {
        if (!Double.isFinite(fovDegrees)) {
            return DEFAULT_FOV_DEGREES;
        }
        return Math.max(MIN_FOV_DEGREES, Math.min(MAX_FOV_DEGREES, fovDegrees));
    }

    /**
     * Precomputes {@code cos(halfFov)} for a full FOV angle in degrees.
     */
    public static double cosHalfFov(double fovDegrees) {
        double clamped = sanitizeFovDegrees(fovDegrees);
        return Math.cos((clamped * 0.5D) * DEG_TO_RAD);
    }

    /**
     * Clamps {@code observerEyeY} into the target's vertical body span {@code [targetMinY, targetMaxY]}
     * so tall mobs can spot a player's head and short mobs can spot a player's feet directly in front
     * of them without creating close-range vertical blind zones.
     */
    public static double clampTargetY(double observerEyeY, double targetMinY, double targetMaxY) {
        if (!Double.isFinite(observerEyeY) || !Double.isFinite(targetMinY) || !Double.isFinite(targetMaxY)) {
            return Double.isFinite(targetMaxY) ? targetMaxY : observerEyeY;
        }
        double lo = Math.min(targetMinY, targetMaxY);
        double hi = Math.max(targetMinY, targetMaxY);
        return Math.max(lo, Math.min(hi, observerEyeY));
    }

    /**
     * Tests whether the relative target vector {@code (dx, dy, dz)} lies inside the 3D viewing cone
     * defined by Minecraft's {@code (lookYawDeg, lookPitchDeg)} head orientation and {@code cosHalfFov}.
     *
     * <p>The look vector formula matches {@code Entity.calculateViewVector(pitch, yaw)}:
     * {@code (-sin(yaw) * cos(pitch), -sin(pitch), cos(yaw) * cos(pitch))}.
     */
    public static boolean isWithinFieldOfVision(
            float lookYawDeg,
            float lookPitchDeg,
            double dx,
            double dy,
            double dz,
            double cosHalfFov
    ) {
        if (!Float.isFinite(lookYawDeg)
                || !Float.isFinite(lookPitchDeg)
                || !Double.isFinite(dx)
                || !Double.isFinite(dy)
                || !Double.isFinite(dz)
                || !Double.isFinite(cosHalfFov)) {
            return true;
        }
        double distSq = dx * dx + dy * dy + dz * dz;
        if (distSq <= COINCIDENT_DIST_SQ) {
            return true;
        }

        double yawRad = -lookYawDeg * DEG_TO_RAD;
        double dot;
        if (lookPitchDeg == 0.0F) {
            dot = Math.sin(yawRad) * dx + Math.cos(yawRad) * dz;
        } else {
            double pitchRad = lookPitchDeg * DEG_TO_RAD;
            double cosPitch = Math.cos(pitchRad);
            double lookX = Math.sin(yawRad) * cosPitch;
            double lookY = -Math.sin(pitchRad);
            double lookZ = Math.cos(yawRad) * cosPitch;
            dot = lookX * dx + lookY * dy + lookZ * dz;
        }

        double thresholdSq = (cosHalfFov * cosHalfFov) * distSq;
        if (cosHalfFov >= 0.0D) {
            return dot >= 0.0D && (dot * dot) >= thresholdSq;
        }
        return dot >= 0.0D || (dot * dot) <= thresholdSq;
    }

    /**
     * Computes a crisp high-pitched notice alert pitch from a mob's normal voice pitch and a
     * uniform random sample in {@code [0, 1)}, clamped to [{@value #MIN_NOTICE_PITCH}, {@value #MAX_NOTICE_PITCH}].
     *
     * <p>Maps adult voice pitches (~0.8..1.2) and baby voice pitches (~1.3..1.7) smoothly across
     * the high-pitched band without piling up at either clamp bound.
     */
    public static float computeNoticeSoundPitch(float baseVoicePitch, float randomUnit) {
        float safeBase = Float.isFinite(baseVoicePitch) && baseVoicePitch > 0.0F
                ? baseVoicePitch
                : NOTICE_PITCH_VOICE_BASELINE;
        float safeRand = Float.isFinite(randomUnit) ? Math.max(0.0F, Math.min(1.0F, randomUnit)) : 0.0F;
        float voiceOffset = Math.max(0.0F, safeBase - NOTICE_PITCH_VOICE_BASELINE) * NOTICE_PITCH_VOICE_SCALE;
        float raw = MIN_NOTICE_PITCH + voiceOffset + safeRand * NOTICE_PITCH_JITTER;
        return Math.max(MIN_NOTICE_PITCH, Math.min(MAX_NOTICE_PITCH, raw));
    }

    /**
     * Clamps a mob's natural sound volume into [{@value #MIN_NOTICE_VOLUME}, {@value #MAX_NOTICE_VOLUME}]
     * so quiet mobs remain audible without doubling their volume and loud mobs (such as Ghasts) do not
     * broadcast notice chirps across several chunks.
     */
    public static float computeNoticeSoundVolume(float mobSoundVolume) {
        if (!Float.isFinite(mobSoundVolume) || mobSoundVolume <= 0.0F) {
            return MIN_NOTICE_VOLUME;
        }
        return Math.max(MIN_NOTICE_VOLUME, Math.min(MAX_NOTICE_VOLUME, mobSoundVolume));
    }

    /**
     * Returns {@code true} if enough ticks have elapsed since {@code lastNoticeTick} to allow
     * another notice sound.
     */
    public static boolean isNoticeCooldownElapsed(long lastNoticeTick, long currentGameTime) {
        if (lastNoticeTick == Long.MIN_VALUE) {
            return true;
        }
        long elapsed = currentGameTime - lastNoticeTick;
        return elapsed < 0L || elapsed >= NOTICE_SOUND_COOLDOWN_TICKS;
    }

    /**
     * Returns {@code true} if enough time has passed since a fleeing mob last stopped avoiding the
     * same player for a new flee start to count as a fresh sighting rather than a continuation of
     * the same chase.
     */
    public static boolean isAvoidChaseReset(long lastAvoidStopTick, long currentGameTime) {
        if (lastAvoidStopTick == Long.MIN_VALUE) {
            return true;
        }
        long elapsed = currentGameTime - lastAvoidStopTick;
        return elapsed < 0L || elapsed >= AVOID_CHASE_RESET_TICKS;
    }
}
