package com.encantation.client.render;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CloudCellAnimatorTest {
    private static final float EPS = 1.0e-5F;

    @Test
    void initialSyncSnapsImmediatelyWithoutAnimations() {
        int radius = 2;
        int span = radius * 2 + 3;
        CloudCellAnimator animator = new CloudCellAnimator(radius);

        boolean[] target = new boolean[span * span];
        int centerIdx = (radius + 1) * span + (radius + 1);
        target[centerIdx] = true;

        animator.syncTarget(10, -5, target, false);

        assertFalse(animator.hasAnimatingCells());
        assertTrue(animator.consumeSteadySetChanged());
        assertTrue(animator.isSteady(centerIdx));
        assertEquals(1.0F, animator.getProgress(centerIdx), EPS);
        assertEquals(0.0F, animator.getProgress(0), EPS);
        assertFalse(animator.step(0.1F));
    }

    @Test
    void appearingCellInflatesSmoothlyAndPromotesToSteady() {
        int radius = 2;
        int span = radius * 2 + 3;
        int centerIdx = (radius + 1) * span + (radius + 1);
        CloudCellAnimator animator = new CloudCellAnimator(radius);

        boolean[] empty = new boolean[span * span];
        animator.syncTarget(0, 0, empty, false);
        animator.consumeSteadySetChanged();

        boolean[] withCenter = new boolean[span * span];
        withCenter[centerIdx] = true;
        animator.syncTarget(0, 0, withCenter, false);

        assertTrue(animator.hasAnimatingCells());
        assertFalse(animator.isSteady(centerIdx));
        assertEquals(0.0F, animator.getProgress(centerIdx), EPS);

        // Mid-animation
        assertTrue(animator.step(0.5F));
        float midProgress = animator.getProgress(centerIdx);
        assertTrue(midProgress > 0.0F && midProgress < 1.0F, "Expected partial progress, got " + midProgress);
        assertFalse(animator.isSteady(centerIdx));

        // Finish animation
        for (int i = 0; i < 60; i++) {
            animator.step(0.05F);
        }
        assertFalse(animator.hasAnimatingCells());
        assertTrue(animator.isSteady(centerIdx));
        assertTrue(animator.consumeSteadySetChanged());
        assertEquals(1.0F, animator.getProgress(centerIdx), EPS);
    }

    @Test
    void disappearingCellExitsSteadyImmediatelyAndShrinksToZero() {
        int radius = 2;
        int span = radius * 2 + 3;
        int centerIdx = (radius + 1) * span + (radius + 1);
        CloudCellAnimator animator = new CloudCellAnimator(radius);

        boolean[] withCenter = new boolean[span * span];
        withCenter[centerIdx] = true;
        animator.syncTarget(0, 0, withCenter, false);
        animator.consumeSteadySetChanged();

        boolean[] empty = new boolean[span * span];
        animator.syncTarget(0, 0, empty, false);

        // Immediately leaves steady so adjacent steady cells seal their shared faces
        assertFalse(animator.isSteady(centerIdx));
        assertTrue(animator.consumeSteadySetChanged());
        assertTrue(animator.hasAnimatingCells());
        assertEquals(1.0F, animator.getProgress(centerIdx), EPS);

        assertTrue(animator.step(0.5F));
        float mid = animator.getProgress(centerIdx);
        assertTrue(mid > 0.0F && mid < 1.0F, "Expected shrinking progress, got " + mid);

        for (int i = 0; i < 60; i++) {
            animator.step(0.05F);
        }
        assertFalse(animator.hasAnimatingCells());
        assertEquals(0.0F, animator.getProgress(centerIdx), EPS);
        assertFalse(animator.isSteady(centerIdx));
    }

    @Test
    void midAnimationReversalContinuesFromCurrentProgressWithoutSnapping() {
        int radius = 2;
        int span = radius * 2 + 3;
        int centerIdx = (radius + 1) * span + (radius + 1);
        CloudCellAnimator animator = new CloudCellAnimator(radius);

        boolean[] empty = new boolean[span * span];
        animator.syncTarget(4, 7, empty, false);

        boolean[] withCenter = new boolean[span * span];
        withCenter[centerIdx] = true;
        animator.syncTarget(4, 7, withCenter, false);
        animator.step(0.60F);
        float risingProgress = animator.getProgress(centerIdx);
        assertTrue(risingProgress > 0.1F && risingProgress < 0.9F);

        // Reverse target back to empty mid-flight
        animator.syncTarget(4, 7, empty, false);
        assertEquals(risingProgress, animator.getProgress(centerIdx), EPS);
        assertTrue(animator.hasAnimatingCells());

        animator.step(0.15F);
        float fallingProgress = animator.getProgress(centerIdx);
        assertTrue(fallingProgress < risingProgress && fallingProgress > 0.0F);
    }

    @Test
    void gridShiftPreservesInFlightProgressAndSnapsNewlyEnteredBorderCells() {
        int radius = 2;
        int span = radius * 2 + 3;
        int offset = radius + 1;
        CloudCellAnimator animator = new CloudCellAnimator(radius);

        boolean[] empty = new boolean[span * span];
        animator.syncTarget(0, 0, empty, false);

        // Start animating world cell (0, 0) which is at local (offset, offset)
        boolean[] targetA = new boolean[span * span];
        int idx00 = offset * span + offset;
        targetA[idx00] = true;
        animator.syncTarget(0, 0, targetA, false);
        animator.step(0.18F);
        float progressBeforeShift = animator.getProgress(idx00);
        assertTrue(progressBeforeShift > 0.0F && progressBeforeShift < 1.0F);

        // Shift center to (1, 0): world cell (0, 0) now sits at local (offset - 1, offset),
        // and the rightmost column lx = span - 1 is newly entered at the horizon.
        boolean[] targetB = new boolean[span * span];
        int shiftedIdx00 = offset * span + (offset - 1);
        int newHorizonIdx = offset * span + (span - 1);
        targetB[shiftedIdx00] = true;
        targetB[newHorizonIdx] = true;

        animator.syncTarget(1, 0, targetB, false);

        assertEquals(progressBeforeShift, animator.getProgress(shiftedIdx00), EPS);
        assertEquals(1.0F, animator.getProgress(newHorizonIdx), EPS);
        assertTrue(animator.isSteady(newHorizonIdx));
    }

    @Test
    void easingCurvesAndSpeedMultipliersStayWithinExpectedBounds() {
        assertEquals(CloudCellAnimator.MIN_SCALE_XZ, CloudCellAnimator.horizontalScale(0.0F), EPS);
        assertEquals(CloudCellAnimator.MAX_ANIMATING_SCALE, CloudCellAnimator.horizontalScale(1.0F), EPS);
        assertEquals(CloudCellAnimator.MIN_SCALE_Y, CloudCellAnimator.verticalScale(0.0F), EPS);
        assertEquals(CloudCellAnimator.MAX_ANIMATING_SCALE, CloudCellAnimator.verticalScale(1.0F), EPS);
        assertEquals(0.0F, CloudCellAnimator.fadeAlpha(0.0F), EPS);
        assertEquals(0.5F, CloudCellAnimator.fadeAlpha(0.5F), EPS);
        assertEquals(1.0F, CloudCellAnimator.fadeAlpha(1.0F), EPS);

        // Monotonic increasing
        float prevScale = -1.0F;
        float prevAlpha = -1.0F;
        for (int i = 0; i <= 20; i++) {
            float p = i / 20.0F;
            float scale = CloudCellAnimator.horizontalScale(p);
            float alpha = CloudCellAnimator.fadeAlpha(p);
            assertTrue(scale >= prevScale);
            assertTrue(alpha >= prevAlpha);
            prevScale = scale;
            prevAlpha = alpha;
        }

        // Speed multipliers across positive and negative coordinates stay in bounds and deterministic
        for (int gx = -32; gx <= 32; gx += 5) {
            for (int gz = -32; gz <= 32; gz += 7) {
                float speed = CloudCellAnimator.cellSpeedMultiplier(gx, gz);
                assertTrue(speed >= CloudCellAnimator.MIN_SPEED_MULTIPLIER - EPS
                        && speed <= CloudCellAnimator.MAX_SPEED_MULTIPLIER + EPS,
                        "Speed out of bounds: " + speed);
                assertEquals(speed, CloudCellAnimator.cellSpeedMultiplier(gx, gz), EPS);
            }
        }
    }

    @Test
    void renderableAnimatingBoundsTrackInteriorCellsAndIgnoreBorderOnlyCells() {
        int radius = 4;
        int span = radius * 2 + 3;
        int offset = radius + 1;
        CloudCellAnimator animator = new CloudCellAnimator(radius);

        boolean[] empty = new boolean[span * span];
        animator.syncTarget(0, 0, empty, false);
        assertFalse(animator.hasRenderableAnimatingCells());

        // Animate only a neighbor-border cell outside [-radius, radius]: dx = -radius - 1, dz = 0
        boolean[] borderOnly = new boolean[span * span];
        borderOnly[offset * span] = true;
        animator.syncTarget(0, 0, borderOnly, false);
        assertTrue(animator.hasAnimatingCells());
        assertFalse(animator.hasRenderableAnimatingCells());

        // Animate two interior cells: (-2, 1) [dist=3] and (3, -2) [dist=5]
        boolean[] twoInterior = new boolean[span * span];
        twoInterior[(1 + offset) * span + (-2 + offset)] = true;
        twoInterior[(-2 + offset) * span + (3 + offset)] = true;
        animator.syncTarget(0, 0, twoInterior, false);

        assertTrue(animator.hasRenderableAnimatingCells());
        assertEquals(-2, animator.getRenderMinDx());
        assertEquals(3, animator.getRenderMaxDx());
        assertEquals(-2, animator.getRenderMinDz());
        assertEquals(1, animator.getRenderMaxDz());
        assertEquals(3, animator.getRenderMinDist());
        assertEquals(5, animator.getRenderMaxDist());

        // Stepping partway keeps bounds valid; completing animation clears bounds
        assertTrue(animator.step(0.1F));
        assertTrue(animator.hasRenderableAnimatingCells());
        assertEquals(2, animator.getActiveCount());
        assertFalse(animator.hasSteadyCells());
        for (int i = 0; i < 60; i++) {
            animator.step(0.05F);
        }
        assertFalse(animator.hasAnimatingCells());
        assertFalse(animator.hasRenderableAnimatingCells());
        assertEquals(0, animator.getActiveCount());
        assertTrue(animator.hasSteadyCells());

        // Shifting diagonally preserves steady count and snaps entering borders cleanly
        boolean[] allEmpty = new boolean[span * span];
        animator.syncTarget(-1, 2, allEmpty, false);
        assertFalse(animator.hasSteadyCells());
    }
}
