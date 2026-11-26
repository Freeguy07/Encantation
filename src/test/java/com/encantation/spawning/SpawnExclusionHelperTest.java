package com.encantation.spawning;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
}
