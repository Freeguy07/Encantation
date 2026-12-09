package com.encantation.spawning;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpawnAnimationMathTest {
    @Test
    void durationScalesProportionallyWithMobHeightAndClamps() {
        assertEquals(20, SpawnAnimationMath.computeDurationTicks(0.3F, Optional.empty()));
        assertEquals(20, SpawnAnimationMath.computeDurationTicks(0.5F, Optional.empty()));
        assertEquals(23, SpawnAnimationMath.computeDurationTicks(0.9F, Optional.empty()));
        assertEquals(31, SpawnAnimationMath.computeDurationTicks(1.7F, Optional.empty()));
        assertEquals(34, SpawnAnimationMath.computeDurationTicks(1.95F, Optional.empty()));
        assertEquals(43, SpawnAnimationMath.computeDurationTicks(2.9F, Optional.empty()));
        assertEquals(45, SpawnAnimationMath.computeDurationTicks(4.5F, Optional.empty()));
        assertEquals(24, SpawnAnimationMath.computeDurationTicks(Float.NaN, Optional.empty()));
    }

    @Test
    void durationHonorsDataMapOverrideAndClampsToSafeBounds() {
        assertEquals(10, SpawnAnimationMath.computeDurationTicks(2.0F, Optional.of(10)));
        assertEquals(80, SpawnAnimationMath.computeDurationTicks(0.5F, Optional.of(80)));
        assertEquals(SpawnAnimationMath.MIN_OVERRIDE_DURATION_TICKS, SpawnAnimationMath.computeDurationTicks(1.0F, Optional.of(-5)));
        assertEquals(SpawnAnimationMath.MAX_OVERRIDE_DURATION_TICKS, SpawnAnimationMath.computeDurationTicks(1.0F, Optional.of(999)));
    }

    @Test
    void randomizedDurationSpansOneToTwoTimesBaseAndKeepsOverridesExact() {
        // Silverfish (base 20): 20..40
        assertEquals(20, SpawnAnimationMath.computeRandomizedDurationTicks(0.3F, Optional.empty(), 0.0F));
        assertEquals(30, SpawnAnimationMath.computeRandomizedDurationTicks(0.3F, Optional.empty(), 0.5F));
        assertEquals(40, SpawnAnimationMath.computeRandomizedDurationTicks(0.3F, Optional.empty(), 1.0F));

        // Spider (base 23): 23..46
        assertEquals(23, SpawnAnimationMath.computeRandomizedDurationTicks(0.9F, Optional.empty(), 0.0F));
        assertEquals(46, SpawnAnimationMath.computeRandomizedDurationTicks(0.9F, Optional.empty(), 1.0F));

        // Zombie (base 34): 34..68
        assertEquals(34, SpawnAnimationMath.computeRandomizedDurationTicks(1.95F, Optional.empty(), 0.0F));
        assertEquals(51, SpawnAnimationMath.computeRandomizedDurationTicks(1.95F, Optional.empty(), 0.5F));
        assertEquals(68, SpawnAnimationMath.computeRandomizedDurationTicks(1.95F, Optional.empty(), 1.0F));

        // Enderman (base 43): 43..86
        assertEquals(43, SpawnAnimationMath.computeRandomizedDurationTicks(2.9F, Optional.empty(), 0.0F));
        assertEquals(86, SpawnAnimationMath.computeRandomizedDurationTicks(2.9F, Optional.empty(), 1.0F));

        // Tall mob (base 45): 45..90
        assertEquals(45, SpawnAnimationMath.computeRandomizedDurationTicks(4.5F, Optional.empty(), 0.0F));
        assertEquals(90, SpawnAnimationMath.computeRandomizedDurationTicks(4.5F, Optional.empty(), 1.0F));

        // Out-of-range and NaN unitRandom clamp safely
        assertEquals(34, SpawnAnimationMath.computeRandomizedDurationTicks(1.95F, Optional.empty(), -0.5F));
        assertEquals(68, SpawnAnimationMath.computeRandomizedDurationTicks(1.95F, Optional.empty(), 2.5F));
        assertEquals(34, SpawnAnimationMath.computeRandomizedDurationTicks(1.95F, Optional.empty(), Float.NaN));

        // Explicit DataMap override stays exact regardless of unitRandom
        assertEquals(25, SpawnAnimationMath.computeRandomizedDurationTicks(1.95F, Optional.of(25), 0.0F));
        assertEquals(25, SpawnAnimationMath.computeRandomizedDurationTicks(1.95F, Optional.of(25), 0.5F));
        assertEquals(25, SpawnAnimationMath.computeRandomizedDurationTicks(1.95F, Optional.of(25), 1.0F));
    }

    @Test
    void easeOutCubicIsMonotonicWithExactEndpoints() {
        assertEquals(0.0F, SpawnAnimationMath.easeOutCubic(0.0F), 1.0E-6F);
        assertEquals(1.0F, SpawnAnimationMath.easeOutCubic(1.0F), 1.0E-6F);
        assertEquals(0.875F, SpawnAnimationMath.easeOutCubic(0.5F), 1.0E-6F);

        float prev = 0.0F;
        for (int i = 1; i <= 20; i++) {
            float curr = SpawnAnimationMath.easeOutCubic(i / 20.0F);
            assertTrue(curr >= prev, "easeOutCubic must be monotonically non-decreasing");
            prev = curr;
        }
    }

    @Test
    void verticalOffsetStartsSubmergedAndReachesExactZeroAtCompletion() {
        float height = 1.95F;
        assertEquals(-(height + SpawnAnimationMath.EXTRA_BURIAL_MARGIN), SpawnAnimationMath.computeVerticalOffset(height, 0.0F), 1.0E-6F);
        assertTrue(SpawnAnimationMath.computeVerticalOffset(height, 0.5F) < 0.0F);
        assertEquals(0.0F, SpawnAnimationMath.computeVerticalOffset(height, 1.0F), 1.0E-6F);
        assertEquals(0.0F, SpawnAnimationMath.computeVerticalOffset(height, 1.5F), 1.0E-6F);
    }

    @Test
    void shudderDecaysToExactZeroAtCompletionAndVariesByEntitySeed() {
        assertEquals(0.0F, SpawnAnimationMath.computeShudderX(30, 0.0F, 1.0F, 42), 1.0E-6F);
        assertEquals(0.0F, SpawnAnimationMath.computeShudderZ(30, 0.0F, 1.0F, 42), 1.0E-6F);
        assertEquals(0.0F, SpawnAnimationMath.computeRollDegrees(30, 0.0F, 1.0F, 42), 1.0E-6F);
        assertEquals(0.0F, SpawnAnimationMath.computePitchDegrees(30, 0.0F, 1.0F, 42), 1.0E-6F);

        float xA = SpawnAnimationMath.computeShudderX(8, 0.25F, 0.3F, 101);
        float xB = SpawnAnimationMath.computeShudderX(8, 0.25F, 0.3F, 102);
        assertNotEquals(xA, xB, 1.0E-5F);
    }

    @Test
    void footprintRadiusAndParticleBandsMatchMobWidth() {
        assertEquals(SpawnAnimationMath.MIN_FOOTPRINT_RADIUS, SpawnAnimationMath.computeFootprintRadius(0.0F), 1.0E-6F);
        assertEquals(SpawnAnimationMath.MIN_FOOTPRINT_RADIUS, SpawnAnimationMath.computeFootprintRadius(0.2F), 1.0E-6F);
        assertEquals(0.3F, SpawnAnimationMath.computeFootprintRadius(0.6F), 1.0E-6F);
        assertEquals(0.7F, SpawnAnimationMath.computeFootprintRadius(1.4F), 1.0E-6F);
        assertEquals(1.0F, SpawnAnimationMath.computeFootprintRadius(2.0F), 1.0E-6F);

        float spiderWidth = 1.4F;
        float spiderRadius = 0.7F;
        assertEquals(spiderRadius * SpawnAnimationMath.PERIODIC_RING_MIN_FACTOR, SpawnAnimationMath.samplePeriodicRingRadius(spiderWidth, 0.0F), 1.0E-6F);
        assertEquals(spiderRadius * SpawnAnimationMath.PERIODIC_RING_MAX_FACTOR, SpawnAnimationMath.samplePeriodicRingRadius(spiderWidth, 1.0F), 1.0E-6F);
        assertEquals(spiderRadius * SpawnAnimationMath.COMPLETION_RING_MIN_FACTOR, SpawnAnimationMath.sampleCompletionBurstRadius(spiderWidth, 0.0F), 1.0E-6F);
        assertEquals(spiderRadius * SpawnAnimationMath.COMPLETION_RING_MAX_FACTOR, SpawnAnimationMath.sampleCompletionBurstRadius(spiderWidth, 1.0F), 1.0E-6F);
    }

    @Test
    void particleCountsScaleMonotonicallyWithMobWidthAndStayClamped() {
        int silverfishPeriodic = SpawnAnimationMath.computePeriodicParticleCount(0.4F);
        int zombiePeriodic = SpawnAnimationMath.computePeriodicParticleCount(0.6F);
        int spiderPeriodic = SpawnAnimationMath.computePeriodicParticleCount(1.4F);
        int giantPeriodic = SpawnAnimationMath.computePeriodicParticleCount(4.0F);
        assertTrue(silverfishPeriodic >= SpawnAnimationMath.MIN_PERIODIC_PARTICLE_COUNT);
        assertTrue(zombiePeriodic <= spiderPeriodic);
        assertTrue(spiderPeriodic <= giantPeriodic);
        assertEquals(SpawnAnimationMath.MAX_PERIODIC_PARTICLE_COUNT, giantPeriodic);

        int silverfishBurst = SpawnAnimationMath.computeCompletionParticleCount(0.4F);
        int spiderBurst = SpawnAnimationMath.computeCompletionParticleCount(1.4F);
        int giantBurst = SpawnAnimationMath.computeCompletionParticleCount(4.0F);
        assertTrue(silverfishBurst >= SpawnAnimationMath.MIN_COMPLETION_PARTICLE_COUNT);
        assertTrue(silverfishBurst < spiderBurst);
        assertTrue(spiderBurst < giantBurst);
        assertEquals(SpawnAnimationMath.MAX_COMPLETION_PARTICLE_COUNT, giantBurst);
    }

    @Test
    void soundAndParticleCadenceRespectIntervalsAndBounds() {
        assertFalse(SpawnAnimationMath.shouldPlayMidSound(0, 30));
        assertTrue(SpawnAnimationMath.shouldPlayMidSound(7, 30));
        assertTrue(SpawnAnimationMath.shouldPlayMidSound(14, 30));
        assertFalse(SpawnAnimationMath.shouldPlayMidSound(8, 30));
        assertFalse(SpawnAnimationMath.shouldPlayMidSound(28, 28));

        assertTrue(SpawnAnimationMath.shouldSpawnTickParticles(0, 30));
        assertFalse(SpawnAnimationMath.shouldSpawnTickParticles(1, 30));
        assertTrue(SpawnAnimationMath.shouldSpawnTickParticles(2, 30));
        assertFalse(SpawnAnimationMath.shouldSpawnTickParticles(30, 30));
    }
}
