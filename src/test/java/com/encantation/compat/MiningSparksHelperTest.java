package com.encantation.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MiningSparksHelperTest {

    @Test
    void emitsForUnbreakableBlockWithTool() {
        assertTrue(MiningSparksHelper.shouldEmitMiningSparks(
                true,
                true,
                false,
                false,
                true,
                -1.0F,
                true
        ));
    }

    @Test
    void emitsForWrongToolOrInsufficientTierWithTool() {
        assertTrue(MiningSparksHelper.shouldEmitMiningSparks(
                true,
                true,
                false,
                false,
                true,
                50.0F,
                false
        ));
    }

    @Test
    void doesNotEmitForHarvestableBlock() {
        assertFalse(MiningSparksHelper.shouldEmitMiningSparks(
                true,
                true,
                false,
                false,
                true,
                1.5F,
                true
        ));
    }

    @Test
    void doesNotEmitWhenHoldingBareHandOrNonTool() {
        assertFalse(MiningSparksHelper.shouldEmitMiningSparks(
                true,
                true,
                false,
                false,
                false,
                -1.0F,
                false
        ));
        assertFalse(MiningSparksHelper.shouldEmitMiningSparks(
                true,
                true,
                false,
                false,
                false,
                50.0F,
                false
        ));
    }

    @Test
    void doesNotEmitWhenDisabledOrModAbsentOrCreativeOrAir() {
        // Config disabled
        assertFalse(MiningSparksHelper.shouldEmitMiningSparks(
                false, true, false, false, true, -1.0F, false
        ));
        // Caverns & Chasms not loaded
        assertFalse(MiningSparksHelper.shouldEmitMiningSparks(
                true, false, false, false, true, -1.0F, false
        ));
        // Creative or spectator
        assertFalse(MiningSparksHelper.shouldEmitMiningSparks(
                true, true, true, false, true, -1.0F, false
        ));
        // Air block
        assertFalse(MiningSparksHelper.shouldEmitMiningSparks(
                true, true, false, true, true, -1.0F, false
        ));
    }

    @Test
    void computeFaceImpactOriginCentersAndNudgesOutwardWhenHitLocationNull() {
        BlockPos pos = new BlockPos(10, 64, -5);
        for (Direction face : Direction.values()) {
            Vec3 origin = MiningSparksHelper.computeFaceImpactOrigin(pos, face, null);
            double expectedX = 10.5D + face.getStepX() * 0.53D;
            double expectedY = 64.5D + face.getStepY() * 0.53D;
            double expectedZ = -4.5D + face.getStepZ() * 0.53D;
            assertEquals(expectedX, origin.x, 1.0E-9D, "X mismatch for face " + face);
            assertEquals(expectedY, origin.y, 1.0E-9D, "Y mismatch for face " + face);
            assertEquals(expectedZ, origin.z, 1.0E-9D, "Z mismatch for face " + face);
        }
    }

    @Test
    void computeFaceImpactOriginPreservesExactHitLocationWithOutwardNudge() {
        BlockPos pos = new BlockPos(10, 64, -5);
        Vec3 exactHit = new Vec3(10.25D, 64.75D, -5.0D);
        for (Direction face : Direction.values()) {
            Vec3 origin = MiningSparksHelper.computeFaceImpactOrigin(pos, face, exactHit);
            assertEquals(exactHit.x + face.getStepX() * 0.03D, origin.x, 1.0E-9D, "X mismatch for face " + face);
            assertEquals(exactHit.y + face.getStepY() * 0.03D, origin.y, 1.0E-9D, "Y mismatch for face " + face);
            assertEquals(exactHit.z + face.getStepZ() * 0.03D, origin.z, 1.0E-9D, "Z mismatch for face " + face);
        }
    }

    @Test
    void computeSparkVelocityAlwaysMovesOutwardAndStaysBounded() {
        RandomSource random = RandomSource.create(123456789L);
        for (Direction face : Direction.values()) {
            Vec3 normal = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
            for (int i = 0; i < 200; i++) {
                Vec3 vel = MiningSparksHelper.computeSparkVelocity(face, random);
                assertTrue(Double.isFinite(vel.x) && Double.isFinite(vel.y) && Double.isFinite(vel.z));
                double outward = vel.dot(normal);
                assertTrue(outward >= 0.05D - 1.0E-9D, "Outward speed too low for face " + face + ": " + outward);
                assertTrue(vel.length() <= 0.6D, "Velocity unexpectedly large for face " + face + ": " + vel);
                if (face == Direction.DOWN) {
                    assertTrue(vel.y <= -0.05D + 1.0E-9D, "Ceiling spark should not move upward: " + vel);
                }
            }
        }
    }
}
