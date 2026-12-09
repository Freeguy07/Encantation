package com.encantation.soil;

import com.mojang.serialization.DataResult;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.FarmBlock;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PersistentSoilHelperTest {
    @Test
    void hydrationDurationIsOneEighthOfStandardDay() {
        assertEquals(3000L, PersistentSoilHelper.HYDRATION_DURATION_TICKS);
        assertEquals(4200L, PersistentSoilHelper.computeHydrationExpiry(1200L, PersistentSoilHelper.HYDRATION_DURATION_TICKS));
    }

    @Test
    void nearWaterOrRainRefreshesExpiryAndRestoresMoistureToMax() {
        PersistentSoilHelper.HydrationTickResult fromDry = PersistentSoilHelper.evaluateRandomTick(
                0, true, null, 1000L, PersistentSoilHelper.HYDRATION_DURATION_TICKS
        );
        assertEquals(PersistentSoilHelper.MapAction.SET_EXPIRY, fromDry.mapAction());
        assertEquals(4000L, fromDry.newExpiry());
        assertTrue(fromDry.setMoistureToMax());
        assertTrue(fromDry.cancelVanilla());

        PersistentSoilHelper.HydrationTickResult alreadyMax = PersistentSoilHelper.evaluateRandomTick(
                FarmBlock.MAX_MOISTURE, true, 2500L, 1200L, PersistentSoilHelper.HYDRATION_DURATION_TICKS
        );
        assertEquals(PersistentSoilHelper.MapAction.SET_EXPIRY, alreadyMax.mapAction());
        assertEquals(4200L, alreadyMax.newExpiry());
        assertFalse(alreadyMax.setMoistureToMax());
        assertTrue(alreadyMax.cancelVanilla());
    }

    @Test
    void trackedFarmlandStaysHydratedBeforeExpiryWithoutExtendingTimestamp() {
        long expiry = 5000L;

        // Exact last tick before expiry stays hydrated and does not overwrite expiry
        PersistentSoilHelper.HydrationTickResult beforeExpiry = PersistentSoilHelper.evaluateRandomTick(
                FarmBlock.MAX_MOISTURE, false, expiry, 4999L, PersistentSoilHelper.HYDRATION_DURATION_TICKS
        );
        assertEquals(PersistentSoilHelper.MapAction.NONE, beforeExpiry.mapAction());
        assertEquals(expiry, beforeExpiry.newExpiry());
        assertFalse(beforeExpiry.setMoistureToMax());
        assertTrue(beforeExpiry.cancelVanilla());

        // If moisture was somehow lowered while still within window, restore it to MAX_MOISTURE
        PersistentSoilHelper.HydrationTickResult loweredMoisture = PersistentSoilHelper.evaluateRandomTick(
                4, false, expiry, 4500L, PersistentSoilHelper.HYDRATION_DURATION_TICKS
        );
        assertEquals(PersistentSoilHelper.MapAction.NONE, loweredMoisture.mapAction());
        assertTrue(loweredMoisture.setMoistureToMax());
        assertTrue(loweredMoisture.cancelVanilla());
    }

    @Test
    void trackedFarmlandExpiresAtOrAfterExpiryAndResumesVanillaDrying() {
        PersistentSoilHelper.HydrationTickResult atExpiry = PersistentSoilHelper.evaluateRandomTick(
                FarmBlock.MAX_MOISTURE, false, 5000L, 5000L, PersistentSoilHelper.HYDRATION_DURATION_TICKS
        );
        assertEquals(PersistentSoilHelper.MapAction.REMOVE_EXPIRY, atExpiry.mapAction());
        assertFalse(atExpiry.setMoistureToMax());
        assertFalse(atExpiry.cancelVanilla());

        PersistentSoilHelper.HydrationTickResult pastExpiry = PersistentSoilHelper.evaluateRandomTick(
                FarmBlock.MAX_MOISTURE, false, 5000L, 9000L, PersistentSoilHelper.HYDRATION_DURATION_TICKS
        );
        assertEquals(PersistentSoilHelper.MapAction.REMOVE_EXPIRY, pastExpiry.mapAction());
        assertFalse(pastExpiry.setMoistureToMax());
        assertFalse(pastExpiry.cancelVanilla());
    }

    @Test
    void untrackedMaxMoistureInitializesExpiryForExternalWatering() {
        PersistentSoilHelper.HydrationTickResult externalWater = PersistentSoilHelper.evaluateRandomTick(
                FarmBlock.MAX_MOISTURE, false, null, 2000L, PersistentSoilHelper.HYDRATION_DURATION_TICKS
        );
        assertEquals(PersistentSoilHelper.MapAction.SET_EXPIRY, externalWater.mapAction());
        assertEquals(5000L, externalWater.newExpiry());
        assertFalse(externalWater.setMoistureToMax());
        assertTrue(externalWater.cancelVanilla());
    }

    @Test
    void untrackedPartialOrDryFarmlandFollowsVanillaDrying() {
        for (int moisture = 0; moisture < FarmBlock.MAX_MOISTURE; moisture++) {
            PersistentSoilHelper.HydrationTickResult drying = PersistentSoilHelper.evaluateRandomTick(
                    moisture, false, null, 6000L, PersistentSoilHelper.HYDRATION_DURATION_TICKS
            );
            assertEquals(PersistentSoilHelper.MapAction.NONE, drying.mapAction());
            assertFalse(drying.setMoistureToMax());
            assertFalse(drying.cancelVanilla());
        }
    }

    @Test
    void farmlandHydrationDataRoundTripsThroughNbtOpsAndRemainsMutable() {
        FarmlandHydrationData original = new FarmlandHydrationData();
        BlockPos posA = new BlockPos(12, 64, -34);
        BlockPos posB = new BlockPos(-1024, -60, 2048);
        BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos(1, 2, 3);

        assertTrue(original.setExpiry(posA, 3500L));
        assertFalse(original.setExpiry(posA, 3500L));
        assertTrue(original.setExpiry(posB, 9876543210L));
        assertTrue(original.setExpiry(mutable, 4000L));
        mutable.set(99, 99, 99);
        assertEquals(4000L, original.getExpiry(new BlockPos(1, 2, 3)));
        assertNull(original.getExpiry(mutable));

        DataResult<Tag> encoded = FarmlandHydrationData.CODEC.encodeStart(NbtOps.INSTANCE, original);
        Tag tag = encoded.getOrThrow();
        assertNotNull(tag);

        DataResult<FarmlandHydrationData> decodedResult = FarmlandHydrationData.CODEC.parse(NbtOps.INSTANCE, tag);
        FarmlandHydrationData decoded = decodedResult.getOrThrow();
        assertEquals(3, decoded.size());
        assertEquals(3500L, decoded.getExpiry(posA));
        assertEquals(9876543210L, decoded.getExpiry(posB));
        assertEquals(4000L, decoded.getExpiry(new BlockPos(1, 2, 3)));

        // Decoded attachment data must remain mutable for subsequent ticks and cleanup
        assertTrue(decoded.setExpiry(posA, 7000L));
        assertEquals(7000L, decoded.getExpiry(posA));
        assertTrue(decoded.remove(posB));
        assertFalse(decoded.remove(posB));
        assertEquals(2, decoded.size());
    }

    @Test
    void farmlandHydrationCodecRejectsMalformedPosKeyGracefully() {
        CompoundTag malformed = new CompoundTag();
        malformed.putLong("not_a_packed_long", 1234L);

        DataResult<FarmlandHydrationData> result = FarmlandHydrationData.CODEC.parse(NbtOps.INSTANCE, malformed);
        assertTrue(result.isError());
    }

    @Test
    void adjacentWaterHydrationRangeMatchesThreeByTwoByThreeBox() {
        assertEquals(1, PersistentSoilHelper.WATER_HYDRATION_HORIZONTAL_RADIUS);
        assertEquals(1, PersistentSoilHelper.WATER_HYDRATION_VERTICAL_UP);

        BlockPos origin = new BlockPos(10, 64, -20);
        int inRangeCount = 0;
        for (int dx = -4; dx <= 4; dx++) {
            for (int dy = -1; dy <= 2; dy++) {
                for (int dz = -4; dz <= 4; dz++) {
                    boolean expected = Math.abs(dx) <= 1 && Math.abs(dz) <= 1 && dy >= 0 && dy <= 1;
                    assertEquals(expected, PersistentSoilHelper.isWithinAdjacentWaterRange(dx, dy, dz));
                    assertEquals(expected, PersistentSoilHelper.isWithinAdjacentWaterRange(origin, origin.offset(dx, dy, dz)));
                    if (expected) {
                        inRangeCount++;
                    }
                }
            }
        }

        // 3 (X) * 2 (Y: 0, +1) * 3 (Z) = 18 positions
        assertEquals(18, inRangeCount);

        // Explicitly verify vanilla 2-4 block distances, below, and 2 blocks above are excluded
        assertFalse(PersistentSoilHelper.isWithinAdjacentWaterRange(2, 0, 0));
        assertFalse(PersistentSoilHelper.isWithinAdjacentWaterRange(-4, 0, 0));
        assertFalse(PersistentSoilHelper.isWithinAdjacentWaterRange(0, 1, 2));
        assertFalse(PersistentSoilHelper.isWithinAdjacentWaterRange(0, -1, 0));
        assertFalse(PersistentSoilHelper.isWithinAdjacentWaterRange(0, 2, 0));
    }
}
