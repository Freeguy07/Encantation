package com.encantation.spawning;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpawnExclusionHelperTest {
    @Test
    void playerExclusionBoxBlocksExactly27BlocksCenteredOnPlayer() {
        int px = 12;
        int py = -30;
        int pz = 45;
        int blockedCount = 0;

        for (int dx = -3; dx <= 3; dx++) {
            for (int dy = -3; dy <= 3; dy++) {
                for (int dz = -3; dz <= 3; dz++) {
                    boolean blocked = SpawnExclusionHelper.isInsidePlayerExclusionBox(
                            px + dx, py + dy, pz + dz,
                            px, py, pz
                    );
                    boolean expected = Math.abs(dx) <= 1 && Math.abs(dy) <= 1 && Math.abs(dz) <= 1;
                    assertEquals(expected, blocked, "Mismatch at offset (" + dx + ", " + dy + ", " + dz + ")");
                    if (blocked) {
                        blockedCount++;
                    }
                }
            }
        }

        assertEquals(27, blockedCount);
    }

    @Test
    void fastSkipThresholdStrictlyExceedsWorstCaseSubBlockDistanceInsideBox() {
        // Worst case: player near upper corner (px + 0.999, py + 0.999, pz + 0.999)
        // and candidate at opposite lower corner (px - 1 + 0.5, py - 1, pz - 1 + 0.5).
        double worstDx = 1.5D;
        double worstDy = 2.0D;
        double worstDz = 1.5D;
        double worstDistSqr = worstDx * worstDx + worstDy * worstDy + worstDz * worstDz;

        assertTrue(worstDistSqr < SpawnExclusionHelper.PLAYER_BOX_FAST_SKIP_DISTANCE_SQR,
                "Fast-skip threshold must strictly exceed worst-case distance inside 3x3x3 box: " + worstDistSqr);
    }

    @Test
    void fastSkipCheckIncludesBoundaryAndSkipsGreaterDistances() {
        assertTrue(SpawnExclusionHelper.shouldCheckPlayerExclusionBox(0.0D));
        assertTrue(SpawnExclusionHelper.shouldCheckPlayerExclusionBox(8.5D));
        assertTrue(SpawnExclusionHelper.shouldCheckPlayerExclusionBox(16.0D));
        assertFalse(SpawnExclusionHelper.shouldCheckPlayerExclusionBox(16.0001D));
        assertFalse(SpawnExclusionHelper.shouldCheckPlayerExclusionBox(576.0D));
        assertFalse(SpawnExclusionHelper.shouldCheckPlayerExclusionBox(Double.NaN));
    }

    @Test
    void resolvedThresholdMatchesVanillaLessThanOrEqualCheckSemantics() {
        double blockedThreshold = SpawnExclusionHelper.resolveExclusionThresholdSqr(true);
        double allowedThreshold = SpawnExclusionHelper.resolveExclusionThresholdSqr(false);

        assertTrue(0.0D <= blockedThreshold);
        assertTrue(16.0D <= blockedThreshold);
        assertTrue(576.0D <= blockedThreshold);

        assertFalse(0.0D <= allowedThreshold);
        assertFalse(16.0D <= allowedThreshold);
        assertFalse(576.0D <= allowedThreshold);
        assertFalse(Double.NaN <= allowedThreshold);
    }
}
