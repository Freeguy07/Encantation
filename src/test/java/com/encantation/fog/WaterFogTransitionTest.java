package com.encantation.fog;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WaterFogTransitionTest {
    private static final float EPS = 1.0E-4F;

    @Test
    void submergingContractsStartAndEndMonotonicallyAndNeverMovesAway() {
        WaterFogTransition transition = new WaterFogTransition();
        // Clear daytime air fog at 12 chunks (192m): 55% start = 105.6m, 100% end = 192m
        transition.recordNonWaterFog(105.6F, 192.0F);
        assertFalse(transition.isSubmerged());

        float targetStart = -8.0F;
        float targetEnd = 40.0F;

        float prevStart = 105.6F;
        float prevEnd = 192.0F;
        for (int tick = 0; tick < 60; tick++) {
            transition.stepUnderwaterTick(targetStart, targetEnd, 192.0F);
            assertTrue(transition.isSubmerged());

            float midStart = transition.sampleStart(0.5F);
            float midEnd = transition.sampleEnd(0.5F);
            float endOfTickStart = transition.sampleStart(1.0F);
            float endOfTickEnd = transition.sampleEnd(1.0F);

            assertTrue(endOfTickStart <= prevStart + EPS, "Water fog start must approach inward, never move away");
            assertTrue(endOfTickEnd <= prevEnd + EPS, "Water fog end must approach inward, never move away");
            assertTrue(midStart <= prevStart + EPS && midStart >= endOfTickStart - EPS);
            assertTrue(midEnd <= prevEnd + EPS && midEnd >= endOfTickEnd - EPS);
            assertTrue(endOfTickEnd >= endOfTickStart + FogControlMath.MIN_FOG_SPAN - EPS);

            prevStart = endOfTickStart;
            prevEnd = endOfTickEnd;
        }

        // Settled cleanly at target distances after ~3 seconds
        assertEquals(targetStart, transition.sampleStart(1.0F), EPS);
        assertEquals(targetEnd, transition.sampleEnd(1.0F), EPS);

        // Spending 600+ more ticks underwater (vanilla waterVision ramp duration) keeps fog steady
        for (int tick = 0; tick < 600; tick++) {
            transition.stepUnderwaterTick(targetStart, targetEnd, 192.0F);
        }
        assertEquals(targetStart, transition.sampleStart(1.0F), EPS);
        assertEquals(targetEnd, transition.sampleEnd(1.0F), EPS);
    }

    @Test
    void midTickSubmersionSeedsAtAirFogWithoutOneFrameSnap() {
        WaterFogTransition transition = new WaterFogTransition();
        transition.recordNonWaterFog(100.0F, 192.0F);

        transition.ensureSubmergedForFrame(-8.0F, 40.0F, 192.0F);
        assertTrue(transition.isSubmerged());
        assertEquals(100.0F, transition.sampleStart(0.5F), EPS);
        assertEquals(192.0F, transition.sampleEnd(0.5F), EPS);

        // Next tick begins approaching inward
        transition.stepUnderwaterTick(-8.0F, 40.0F, 192.0F);
        assertTrue(transition.sampleStart(1.0F) < 100.0F);
        assertTrue(transition.sampleEnd(1.0F) < 192.0F);
    }

    @Test
    void joiningWorldAlreadyUnderwaterSeedsDirectlyAtTarget() {
        WaterFogTransition transition = new WaterFogTransition();
        transition.stepUnderwaterTick(-8.0F, 40.0F, 192.0F);
        assertEquals(-8.0F, transition.sampleStart(0.0F), EPS);
        assertEquals(40.0F, transition.sampleEnd(0.0F), EPS);
        assertEquals(-8.0F, transition.sampleStart(1.0F), EPS);
        assertEquals(40.0F, transition.sampleEnd(1.0F), EPS);
    }

    @Test
    void swimmingIntoCloserWaterFogBiomeGlidesSmoothlyToNewTarget() {
        WaterFogTransition transition = new WaterFogTransition();
        transition.stepUnderwaterTick(-8.0F, 40.0F, 192.0F);
        assertEquals(40.0F, transition.sampleEnd(1.0F), EPS);

        // Enter swamp (15m target)
        transition.stepUnderwaterTick(-8.0F, 15.0F, 192.0F);
        float afterOneTick = transition.sampleEnd(1.0F);
        assertTrue(afterOneTick < 40.0F && afterOneTick > 15.0F);

        for (int i = 0; i < 60; i++) {
            transition.stepUnderwaterTick(-8.0F, 15.0F, 192.0F);
        }
        assertEquals(15.0F, transition.sampleEnd(1.0F), EPS);
    }

    @Test
    void surfacingClearsSubmergedStateAndReenteringContractsAgain() {
        WaterFogTransition transition = new WaterFogTransition();
        transition.recordNonWaterFog(90.0F, 180.0F);
        for (int i = 0; i < 60; i++) {
            transition.stepUnderwaterTick(-8.0F, 40.0F, 192.0F);
        }
        assertEquals(40.0F, transition.sampleEnd(1.0F), EPS);

        transition.recordNonWaterFog(95.0F, 185.0F);
        assertFalse(transition.isSubmerged());

        transition.stepUnderwaterTick(-8.0F, 40.0F, 192.0F);
        assertEquals(95.0F, transition.sampleStart(0.0F), EPS);
        assertEquals(185.0F, transition.sampleEnd(0.0F), EPS);
        assertTrue(transition.sampleEnd(1.0F) < 185.0F && transition.sampleEnd(1.0F) > 40.0F);
    }

    @Test
    void airFogCloserThanWaterTargetNeverExpandsOutwardOnEntry() {
        WaterFogTransition transition = new WaterFogTransition();
        // Extreme custom air fog closer than water fog
        transition.recordNonWaterFog(-16.0F, 10.0F);
        transition.stepUnderwaterTick(-8.0F, 40.0F, 192.0F);
        // Entry clamps to at least target so it stays at target without sweeping backward
        assertEquals(-8.0F, transition.sampleStart(1.0F), EPS);
        assertEquals(40.0F, transition.sampleEnd(1.0F), EPS);
    }
}
