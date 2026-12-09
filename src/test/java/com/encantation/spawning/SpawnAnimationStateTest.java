package com.encantation.spawning;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpawnAnimationStateTest {
    @Test
    void codecRoundTripsActiveState() {
        SpawnAnimationState state = new SpawnAnimationState();
        BlockPos ground = new BlockPos(12, 63, -44);
        state.start(34, ground);
        state.incrementElapsed();
        state.incrementElapsed();

        JsonElement encoded = SpawnAnimationState.CODEC.encodeStart(JsonOps.INSTANCE, state).getOrThrow();
        SpawnAnimationState decoded = SpawnAnimationState.CODEC.parse(JsonOps.INSTANCE, encoded).getOrThrow();

        assertTrue(decoded.isActive());
        assertEquals(2, decoded.elapsedTicks());
        assertEquals(34, decoded.totalTicks());
        assertEquals(ground, decoded.groundPos());
    }

    @Test
    void deserializationClampsOutOfRangeValuesAndNeverFreezesCompletedMobs() {
        SpawnAnimationState finishedOnReload = SpawnAnimationState.fromSerialized(50, 30, BlockPos.ZERO);
        assertFalse(finishedOnReload.isActive());

        SpawnAnimationState clamped = SpawnAnimationState.fromSerialized(-10, 9999, new BlockPos(1, 2, 3));
        assertTrue(clamped.isActive());
        assertEquals(0, clamped.elapsedTicks());
        assertEquals(SpawnAnimationMath.MAX_OVERRIDE_DURATION_TICKS, clamped.totalTicks());
    }

    @Test
    void pendingFlagIsConsumedOnceAndClearedOnStart() {
        SpawnAnimationState state = new SpawnAnimationState();
        assertFalse(state.consumePendingNaturalSpawn());

        state.markPendingNaturalSpawn();
        assertTrue(state.hasPendingNaturalSpawn());
        assertTrue(state.consumePendingNaturalSpawn());
        assertFalse(state.consumePendingNaturalSpawn());
    }
}
