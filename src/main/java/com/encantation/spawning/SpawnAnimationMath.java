package com.encantation.spawning;

import java.util.Optional;

/**
 * Pure math and timing helpers for ground-emerging mob spawn animations.
 */
public final class SpawnAnimationMath {
    public static final boolean DEFAULT_ENABLED = true;
    public static final int DEFAULT_PLAYER_RANGE = 64;
    public static final int MIN_PLAYER_RANGE = 16;
    public static final int MAX_PLAYER_RANGE = 128;
    public static final boolean DEFAULT_INVULNERABLE = true;

    public static final int MIN_AUTO_DURATION_TICKS = 20;
    public static final int MAX_AUTO_DURATION_TICKS = 45;
    public static final float MIN_RANDOM_DURATION_MULTIPLIER = 1.0F;
    public static final float MAX_RANDOM_DURATION_MULTIPLIER = 2.0F;
    public static final int MIN_OVERRIDE_DURATION_TICKS = 1;
    public static final int MAX_OVERRIDE_DURATION_TICKS = 200;

    /** Small extra downward margin (in blocks) so hats/helmets remain hidden at t = 0. */
    public static final float EXTRA_BURIAL_MARGIN = 0.05F;

    /** Minimum footprint radius so degenerate widths still produce a visible ring. */
    public static final float MIN_FOOTPRINT_RADIUS = 0.15F;

    /** Periodic emergence particle ring radial band multipliers relative to footprint radius. */
    public static final float PERIODIC_RING_MIN_FACTOR = 0.65F;
    public static final float PERIODIC_RING_MAX_FACTOR = 1.10F;

    /** Final break-free burst radial band multipliers relative to footprint radius. */
    public static final float COMPLETION_RING_MIN_FACTOR = 0.25F;
    public static final float COMPLETION_RING_MAX_FACTOR = 1.15F;

    public static final int MIN_PERIODIC_PARTICLE_COUNT = 4;
    public static final int MAX_PERIODIC_PARTICLE_COUNT = 16;
    public static final int MIN_COMPLETION_PARTICLE_COUNT = 10;
    public static final int MAX_COMPLETION_PARTICLE_COUNT = 36;

    public static final int PARTICLE_INTERVAL_TICKS = 2;
    public static final int SOUND_INTERVAL_TICKS = 7;

    /** Maximum height gap between a mob's feet and the top of the supporting solid block. */
    public static final double MAX_GROUND_GAP = 0.25D;

    /** Client safety timeout past totalTicks before auto-clearing stale emergence state. */
    public static final int CLIENT_STALE_GRACE_TICKS = 20;

    private static final float SHUDDER_HORIZONTAL_AMPLITUDE = 0.045F;
    private static final float SHUDDER_ROLL_DEGREES = 4.5F;
    private static final float SHUDDER_PITCH_DEGREES = 2.5F;
    private static final float SHUDDER_ANGULAR_SPEED = 1.65F;

    private SpawnAnimationMath() {
    }

    /**
     * Computes base emergence duration in ticks, honoring an explicit DataMap override when present
     * and otherwise scaling proportionally with {@code bbHeight} clamped to {@code [20, 45]} ticks.
     */
    public static int computeDurationTicks(float bbHeight, Optional<Integer> overrideTicks) {
        if (overrideTicks != null && overrideTicks.isPresent()) {
            return clampInt(overrideTicks.get(), MIN_OVERRIDE_DURATION_TICKS, MAX_OVERRIDE_DURATION_TICKS);
        }
        float safeHeight = Float.isFinite(bbHeight) ? Math.max(0.0F, bbHeight) : 1.0F;
        int scaled = Math.round(14.0F + safeHeight * 10.0F);
        return clampInt(scaled, MIN_AUTO_DURATION_TICKS, MAX_AUTO_DURATION_TICKS);
    }

    /**
     * Computes randomized emergence duration in ticks between {@code 1.0x} (shortest/fastest) and
     * {@code 2.0x} (twice as long/slowest) of the height-scaled base duration. Explicit DataMap
     * {@code overrideTicks} are returned exact without randomization.
     */
    public static int computeRandomizedDurationTicks(
            float bbHeight,
            Optional<Integer> overrideTicks,
            float unitRandom
    ) {
        if (overrideTicks != null && overrideTicks.isPresent()) {
            return clampInt(overrideTicks.get(), MIN_OVERRIDE_DURATION_TICKS, MAX_OVERRIDE_DURATION_TICKS);
        }
        int baseTicks = computeDurationTicks(bbHeight, Optional.empty());
        float u = Float.isFinite(unitRandom) ? clampFloat(unitRandom, 0.0F, 1.0F) : 0.0F;
        float multiplier = MIN_RANDOM_DURATION_MULTIPLIER
                + (MAX_RANDOM_DURATION_MULTIPLIER - MIN_RANDOM_DURATION_MULTIPLIER) * u;
        return clampInt(Math.round(baseTicks * multiplier), baseTicks, baseTicks * 2);
    }

    /**
     * Computes normalized progress in {@code [0, 1]} from integer elapsed ticks and partial tick.
     */
    public static float computeProgress(int elapsedTicks, int totalTicks, float partialTick) {
        if (totalTicks <= 0) {
            return 1.0F;
        }
        float clampedPartial = Float.isFinite(partialTick) ? clampFloat(partialTick, 0.0F, 1.0F) : 0.0F;
        return clampFloat((elapsedTicks + clampedPartial) / (float) totalTicks, 0.0F, 1.0F);
    }

    /**
     * Cubic ease-out curve {@code 1 - (1 - t)^3} for smooth deceleration as the mob surfaces.
     */
    public static float easeOutCubic(float progress) {
        float t = clampFloat(progress, 0.0F, 1.0F);
        float inv = 1.0F - t;
        return 1.0F - inv * inv * inv;
    }

    /**
     * Computes downward Y translation in blocks (negative while emerging, exact {@code 0.0f} at {@code easedProgress >= 1}).
     */
    public static float computeVerticalOffset(float effectiveHeight, float easedProgress) {
        float safeHeight = Float.isFinite(effectiveHeight) ? Math.max(0.0F, effectiveHeight) : 0.0F;
        float remaining = 1.0F - clampFloat(easedProgress, 0.0F, 1.0F);
        if (remaining <= 0.0F) {
            return 0.0F;
        }
        return -(safeHeight + EXTRA_BURIAL_MARGIN) * remaining;
    }

    /**
     * Computes deterministic per-entity phase offset (radians) from entity ID so nearby mobs do not shudder in unison.
     */
    public static float phaseSeed(int entityId) {
        return (entityId * 1.6180339F) % (float) (Math.PI * 2.0D);
    }

    public static float computeShudderX(int elapsedTicks, float partialTick, float progress, int entityId) {
        float envelope = shudderEnvelope(progress);
        if (envelope <= 0.0F) {
            return 0.0F;
        }
        float phase = (elapsedTicks + clampFloat(partialTick, 0.0F, 1.0F)) * SHUDDER_ANGULAR_SPEED + phaseSeed(entityId);
        return (float) Math.sin(phase) * SHUDDER_HORIZONTAL_AMPLITUDE * envelope;
    }

    public static float computeShudderZ(int elapsedTicks, float partialTick, float progress, int entityId) {
        float envelope = shudderEnvelope(progress);
        if (envelope <= 0.0F) {
            return 0.0F;
        }
        float phase = (elapsedTicks + clampFloat(partialTick, 0.0F, 1.0F)) * SHUDDER_ANGULAR_SPEED + phaseSeed(entityId);
        return (float) Math.cos(phase * 1.3F) * SHUDDER_HORIZONTAL_AMPLITUDE * envelope;
    }

    public static float computeRollDegrees(int elapsedTicks, float partialTick, float progress, int entityId) {
        float envelope = shudderEnvelope(progress);
        if (envelope <= 0.0F) {
            return 0.0F;
        }
        float phase = (elapsedTicks + clampFloat(partialTick, 0.0F, 1.0F)) * SHUDDER_ANGULAR_SPEED + phaseSeed(entityId);
        return (float) Math.sin(phase * 0.9F) * SHUDDER_ROLL_DEGREES * envelope;
    }

    public static float computePitchDegrees(int elapsedTicks, float partialTick, float progress, int entityId) {
        float envelope = shudderEnvelope(progress);
        if (envelope <= 0.0F) {
            return 0.0F;
        }
        float phase = (elapsedTicks + clampFloat(partialTick, 0.0F, 1.0F)) * SHUDDER_ANGULAR_SPEED + phaseSeed(entityId);
        return (float) Math.cos(phase * 1.1F) * SHUDDER_PITCH_DEGREES * envelope;
    }

    private static float shudderEnvelope(float progress) {
        float t = clampFloat(progress, 0.0F, 1.0F);
        float remaining = 1.0F - t;
        return remaining <= 0.0F ? 0.0F : remaining;
    }

    /**
     * Computes the ground footprint radius matching the mob's bounding-box half-width.
     */
    public static float computeFootprintRadius(float bbWidth) {
        if (!Float.isFinite(bbWidth) || bbWidth <= 0.0F) {
            return MIN_FOOTPRINT_RADIUS;
        }
        return Math.max(MIN_FOOTPRINT_RADIUS, bbWidth * 0.5F);
    }

    /**
     * Scales periodic particle count proportionally to the mob's footprint width.
     */
    public static int computePeriodicParticleCount(float bbWidth) {
        float safeWidth = Float.isFinite(bbWidth) ? Math.max(0.0F, bbWidth) : 0.6F;
        return clampInt(Math.round(3.0F + safeWidth * 4.0F), MIN_PERIODIC_PARTICLE_COUNT, MAX_PERIODIC_PARTICLE_COUNT);
    }

    /**
     * Scales completion debris burst particle count proportionally to the mob's footprint width.
     */
    public static int computeCompletionParticleCount(float bbWidth) {
        float safeWidth = Float.isFinite(bbWidth) ? Math.max(0.0F, bbWidth) : 0.6F;
        return clampInt(Math.round(8.0F + safeWidth * 10.0F), MIN_COMPLETION_PARTICLE_COUNT, MAX_COMPLETION_PARTICLE_COUNT);
    }

    /**
     * Samples a radial distance within the mob's periodic emergence ring band {@code [0.65r, 1.10r]}.
     */
    public static float samplePeriodicRingRadius(float bbWidth, float unitRandom) {
        float radius = computeFootprintRadius(bbWidth);
        float u = clampFloat(unitRandom, 0.0F, 1.0F);
        return radius * (PERIODIC_RING_MIN_FACTOR + (PERIODIC_RING_MAX_FACTOR - PERIODIC_RING_MIN_FACTOR) * u);
    }

    /**
     * Samples a radial distance within the mob's break-free completion footprint band {@code [0.25r, 1.15r]}.
     */
    public static float sampleCompletionBurstRadius(float bbWidth, float unitRandom) {
        float radius = computeFootprintRadius(bbWidth);
        float u = clampFloat(unitRandom, 0.0F, 1.0F);
        return radius * (COMPLETION_RING_MIN_FACTOR + (COMPLETION_RING_MAX_FACTOR - COMPLETION_RING_MIN_FACTOR) * u);
    }

    /**
     * Returns {@code true} when a periodic mid-emergence digging sound should play on this tick.
     */
    public static boolean shouldPlayMidSound(int elapsedTicks, int totalTicks) {
        return elapsedTicks > 0 && elapsedTicks < totalTicks && elapsedTicks % SOUND_INTERVAL_TICKS == 0;
    }

    /**
     * Returns {@code true} when a periodic emergence particle ring should be emitted on this tick.
     */
    public static boolean shouldSpawnTickParticles(int elapsedTicks, int totalTicks) {
        return elapsedTicks >= 0 && elapsedTicks < totalTicks && elapsedTicks % PARTICLE_INTERVAL_TICKS == 0;
    }

    public static int clampInt(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    public static float clampFloat(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
