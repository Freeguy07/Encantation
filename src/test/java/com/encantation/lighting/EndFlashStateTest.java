package com.encantation.lighting;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EndFlashStateTest {
    private static final float EPS = 1.0E-4F;

    @Test
    void stateIsDeterministicAcrossClientsAndStaysWithinVanillaBounds() {
        EndFlashState clientA = new EndFlashState();
        EndFlashState clientB = new EndFlashState();

        for (long interval = 0; interval < 40; interval++) {
            long sampleTick = interval * EndFlashState.INTERVAL_TICKS;
            clientA.tick(sampleTick);
            clientB.tick(sampleTick);

            assertEquals(clientA.getFlashStartTick(), clientB.getFlashStartTick());
            assertEquals(clientA.getDurationTicks(), clientB.getDurationTicks());
            assertEquals(clientA.getXAngle(), clientB.getXAngle(), EPS);
            assertEquals(clientA.getYAngle(), clientB.getYAngle(), EPS);

            int duration = clientA.getDurationTicks();
            assertTrue(duration >= EndFlashState.MIN_DURATION_TICKS && duration <= EndFlashState.MAX_DURATION_TICKS,
                    "Duration out of 5-19s bounds: " + duration);
            long offset = clientA.getFlashStartTick() - sampleTick;
            assertTrue(offset >= 0 && offset <= EndFlashState.MAX_OFFSET_TICKS,
                    "Start offset out of bounds: " + offset);
            assertTrue(clientA.getXAngle() >= EndFlashState.MIN_X_ANGLE_DEG && clientA.getXAngle() <= EndFlashState.MAX_X_ANGLE_DEG);
            assertTrue(clientA.getYAngle() >= 0.0F && clientA.getYAngle() < 360.0F);
        }
    }

    @Test
    void flashEnvelopeRisesPeaksFadesAndTriggersSoundOnceAfterDelay() {
        EndFlashState state = new EndFlashState();
        // Advance through one full 600-tick interval starting from 0
        int soundCount = 0;
        long soundTick = -1L;
        float maxIntensity = 0.0F;

        for (long t = 0; t < EndFlashState.INTERVAL_TICKS; t++) {
            if (state.tick(t)) {
                soundCount++;
                soundTick = t;
            }
            float intensity = state.getIntensity(1.0F);
            assertTrue(intensity >= 0.0F && intensity <= 1.0F);
            if (intensity > maxIntensity) {
                maxIntensity = intensity;
            }
        }

        int scheduledInInterval0 = state.getScheduledCount();
        assertEquals(scheduledInInterval0, soundCount, "Each scheduled flash in an interval should play its sound once");
        assertEquals(30, EndFlashState.SOUND_DELAY_TICKS, "Expected 1.5-second (30-tick) delayed rumble matching 25w34a+");
        if (scheduledInInterval0 == 1) {
            assertEquals(state.getFlashStartTick() + EndFlashState.SOUND_DELAY_TICKS, soundTick,
                    "Flash sound should fire after the 1.5-second delay");
        }
        assertEquals(1.0F, maxIntensity, EPS, "Flash should reach full 1.0 peak intensity");

        // Just before flash start and at flash end should both be 0
        assertEquals(0.0F, EndFlashMath.computeIntensity(-1, 200), EPS);
        assertEquals(0.0F, EndFlashMath.computeIntensity(200, 200), EPS);

        // Smooth single cosmic pulse: monotonic rise, peak plateau, monotonic decay (no strobing)
        int duration = 200;
        float prev = 0.0F;
        boolean peaked = false;
        for (int t = 0; t < duration; t++) {
            float val = EndFlashMath.computeIntensity(t, duration);
            if (!peaked) {
                assertTrue(val >= prev - EPS, "Expected smooth monotonic rise before peak at t=" + t);
                if (val >= 1.0F - EPS) {
                    peaked = true;
                }
            } else {
                assertTrue(val <= prev + EPS, "Expected smooth monotonic decay after peak at t=" + t);
            }
            prev = val;
        }
        assertTrue(peaked, "Expected flash curve to reach zenith");
    }

    @Test
    void multiFlashIntervalsOccasionallySpawnOverlappingConcurrentFlashes() {
        EndFlashState stateA = new EndFlashState();
        EndFlashState stateB = new EndFlashState();
        int singleIntervals = 0;
        int doubleIntervals = 0;
        int tripleIntervals = 0;
        boolean sawSimultaneousOverlap = false;

        for (long interval = 0; interval < 150; interval++) {
            long startTick = interval * EndFlashState.INTERVAL_TICKS;
            stateA.tick(startTick);
            stateB.tick(startTick);
            assertEquals(stateA.getScheduledCount(), stateB.getScheduledCount(), "Multi-flash count must be deterministic");

            int count = stateA.getScheduledCount();
            if (count == 1) {
                singleIntervals++;
            } else if (count == 2) {
                doubleIntervals++;
            } else if (count == 3) {
                tripleIntervals++;
            }

            if (count >= 2 && !sawSimultaneousOverlap) {
                EndFlashState.FlashSlot s0 = stateA.getSlot(0);
                EndFlashState.FlashSlot s1 = stateA.getSlot(1);
                long overlapTick = Math.max(s0.getFlashStartTick(), s1.getFlashStartTick()) + 20L;
                stateA.tick(overlapTick);
                if (s0.getIntensity(1.0F) > 0.0F && s1.getIntensity(1.0F) > 0.0F) {
                    sawSimultaneousOverlap = true;
                    float combined = stateA.getIntensity(1.0F);
                    assertTrue(combined >= Math.max(s0.getIntensity(1.0F), s1.getIntensity(1.0F)) - EPS);
                    assertTrue(combined <= 1.0F + EPS);
                }
            }
        }

        assertTrue(singleIntervals > 70, "Most intervals should have a single flash, got " + singleIntervals);
        assertTrue(doubleIntervals > 15, "Occasionally two flashes should occur together, got " + doubleIntervals);
        assertTrue(tripleIntervals > 2, "Rarely three flashes should occur together, got " + tripleIntervals);
        assertTrue(sawSimultaneousOverlap, "Multi-flash slots should overlap in time");
    }

    @Test
    void explodingStarExpandsCreatesFadingHaloThenDisappearsAndEventuallyReappears() {
        // Core expands at peak and dissolves to 0 at flash end
        float peakScale = EndFlashMath.starExpansionScale(0.30F, 1.0F);
        assertTrue(peakScale > 3.0F, "Expected visible star expansion near peak, got " + peakScale);
        assertEquals(0.0F, EndFlashMath.starCoreAlpha(1.0F, 0.0F), EPS);
        assertTrue(EndFlashMath.haloHalfSize(0.30F, 1.0F) > 30.0F);
        assertEquals(0.0F, EndFlashMath.haloHalfSize(1.0F, 0.0F), EPS);

        // Core and halo peak together at 1.0 and fade out together without the core outlasting the halo
        assertEquals(1.0F, EndFlashMath.starCoreAlpha(0.36F, 1.0F), EPS);
        assertEquals(1.0F, EndFlashMath.haloAlpha(0.36F, 1.0F), EPS);
        float lateHalo = EndFlashMath.haloAlpha(0.85F, 0.08F);
        float lateCore = EndFlashMath.starCoreAlpha(0.85F, 0.08F);
        assertTrue(lateCore > 0.0F && lateCore <= lateHalo,
                "Star core should not outlast its additive halo during fadeout (core=" + lateCore + ", halo=" + lateHalo + ")");
        assertEquals(0.0F, EndFlashMath.haloAlpha(1.0F, 0.0F), EPS);
        assertEquals(0.0F, EndFlashMath.starCoreAlpha(1.0F, 0.0F), EPS);

        // Bind a catalog star to an active flash and tick past completion into dark window and reappearance
        EndFlashState state = new EndFlashState();
        state.tick(0L);
        EndFlashState.FlashSlot primary = state.getSlot(0);
        long start = primary.getFlashStartTick();
        int dur = primary.getDurationTicks();
        state.tick(start + 1L);
        primary.bindStar(42, 0.0F, 1.0F, 0.0F, 0.22F, 0.5F, 0.8F, 0.5F, 1.0F);
        assertTrue(state.isStarSuppressed(42));
        assertFalse(primary.isDeathRecorded());

        // Right before completion (even when intensity <= 0.001), star remains bound and unsuppressed-free
        state.tick(start + dur - 1L);
        assertTrue(primary.isStarBound() && !primary.isDeathRecorded());

        // After flash ends, star is recorded as dead and stays invisible during dark window
        state.tick(start + dur + 1L);
        assertTrue(primary.isDeathRecorded());
        assertEquals(1, state.getDeadStars().size());
        EndFlashState.DeadStar dead = state.getDeadStars().get(0);
        assertEquals(42, dead.starIndex());
        assertEquals(0.0F, dead.visibilityAt(start + dur + 500L, 0.0F), EPS);

        // Mid-reappearance fade-in should be smoothly between 0 and 1
        long midFadeTick = dead.deathTick() + dead.darkDurationTicks() + dead.fadeInTicks() / 2L;
        float midVis = dead.visibilityAt(midFadeTick, 0.0F);
        assertTrue(midVis > 0.35F && midVis < 0.65F, "Expected smooth mid fade-in, got " + midVis);

        // After dark window + fade-in completes, star is restored and pruned from dead list
        state.tick(dead.deathTick() + dead.darkDurationTicks() + dead.fadeInTicks() + 1L);
        assertTrue(state.getDeadStars().isEmpty(), "Restored star should be pruned so it reappears permanently");
    }

    @Test
    void bossFogAndHideSkyFlashesFollowMinecraft1219Rules() {
        // Exact vanilla 1.21.9 #E580FF lavender sky light color
        assertEquals(229.0F / 255.0F, EndFlashMath.LAVENDER_LIGHT_R, EPS);
        assertEquals(128.0F / 255.0F, EndFlashMath.LAVENDER_LIGHT_G, EPS);
        assertEquals(1.0F, EndFlashMath.LAVENDER_LIGHT_B, EPS);

        // Normal: full world light and full sky source
        assertEquals(0.8F, EndFlashMath.worldLightIntensity(0.8F, false, false), EPS);
        assertEquals(0.8F, EndFlashMath.skySourceIntensity(0.8F, false), EPS);

        // Ender Dragon boss fog: sky source hidden, world light reduced to one-third
        assertEquals(1.0F / 3.0F, EndFlashMath.BOSS_FOG_WORLD_LIGHT_SCALE, EPS);
        assertEquals(0.8F / 3.0F,
                EndFlashMath.worldLightIntensity(0.8F, true, false), EPS);
        assertEquals(0.0F, EndFlashMath.skySourceIntensity(0.8F, true), EPS);

        // Hide Sky Flashes accessibility option: world light disabled, sky source still visible
        assertEquals(0.0F, EndFlashMath.worldLightIntensity(0.8F, false, true), EPS);
        assertEquals(0.8F, EndFlashMath.skySourceIntensity(0.8F, false), EPS);
    }

    @Test
    void directionVectorIsNormalizedAndMatchesAxes() {
        Vector3f dir = new Vector3f();

        EndFlashMath.directionVector(0.0F, 0.0F, dir);
        assertEquals(0.0F, dir.x, EPS);
        assertEquals(0.0F, dir.y, EPS);
        assertEquals(-1.0F, dir.z, EPS);

        EndFlashMath.directionVector(90.0F, 0.0F, dir);
        assertEquals(0.0F, dir.x, EPS);
        assertEquals(1.0F, dir.y, EPS);
        assertEquals(0.0F, dir.z, EPS);

        EndFlashMath.directionVector(35.0F, 140.0F, dir);
        assertEquals(1.0F, dir.length(), EPS);
        assertTrue(dir.y > 0.0F);
    }

    @Test
    void skyboxTintMatchesVanillaWhenIdleAndShiftsLavenderWhenFlashing() {
        assertEquals(-14145496, EndFlashMath.endSkyboxTintArgb(0.0F));
        int flashArgb = EndFlashMath.endSkyboxTintArgb(1.0F);
        int r = (flashArgb >> 16) & 0xFF;
        int g = (flashArgb >> 8) & 0xFF;
        int b = flashArgb & 0xFF;
        assertTrue(b > r && r > g, "Expected lavender skybox tint during flash");
        assertFalse(flashArgb == -14145496);
    }

    @Test
    void cameraBillboardAxesFacePlayerDirectlyAcrossAllDirections() {
        float[][] viewPositions = {
                {0.0F, 0.0F, -100.0F},
                {100.0F, 0.0F, 0.0F},
                {-70.71F, 50.0F, -50.0F},
                {0.0F, 100.0F, 0.0F},
                {0.0F, -100.0F, 0.0F},
                {25.0F, 40.0F, 88.0F}
        };
        Vector3f right = new Vector3f();
        Vector3f up = new Vector3f();
        Vector3f normal = new Vector3f();
        Vector3f expectedToCam = new Vector3f();

        for (float[] pos : viewPositions) {
            EndFlashMath.buildCameraBillboardAxes(pos[0], pos[1], pos[2], right, up);
            expectedToCam.set(-pos[0], -pos[1], -pos[2]).normalize();

            assertEquals(1.0F, right.length(), EPS, "Billboard right axis must be unit length");
            assertEquals(1.0F, up.length(), EPS, "Billboard up axis must be unit length");
            assertEquals(0.0F, right.dot(up), EPS, "Billboard axes must be orthogonal");
            assertEquals(0.0F, right.dot(expectedToCam), EPS, "Right axis must be perpendicular to camera ray");
            assertEquals(0.0F, up.dot(expectedToCam), EPS, "Up axis must be perpendicular to camera ray");

            right.cross(up, normal);
            assertEquals(1.0F, normal.dot(expectedToCam), EPS, "Billboard front normal must point straight at the player");
        }
    }

    @Test
    void deadStarTreatsBackwardGameTimeAsRestoredAndSlotTracksCatalogBindAttempts() {
        EndFlashState.DeadStar dead = new EndFlashState.DeadStar(7, 0.0F, 1.0F, 0.0F, 1000L, 2400, 120);
        assertEquals(1.0F, dead.visibilityAt(999L, 0.0F), EPS,
                "Backward gameTime jump should restore dead star instead of sticking dark forever");
        assertEquals(0.0F, dead.visibilityAt(1000L, 0.0F), EPS);

        EndFlashState state = new EndFlashState();
        state.tick(0L);
        EndFlashState.FlashSlot slot = state.getSlot(0);
        assertFalse(slot.hasAttemptedBindForCatalog(1));
        slot.markBindAttemptedForCatalog(1);
        assertTrue(slot.hasAttemptedBindForCatalog(1));
        assertFalse(slot.hasAttemptedBindForCatalog(2));

        // Resetting/advancing to a new interval clears the bind-attempt flag
        state.tick(EndFlashState.INTERVAL_TICKS * 2L);
        assertFalse(slot.hasAttemptedBindForCatalog(1));
    }
}
