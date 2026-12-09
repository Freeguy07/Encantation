package com.encantation.spawning;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpawnAnimationConfigTest {
    @Test
    void codecRoundTripsFullPartialAndEmptyEntries() {
        SpawnAnimationConfig full = new SpawnAnimationConfig(
                Optional.of(true),
                Optional.of(32),
                Optional.of(SpawnAnimationStyle.EMERGE)
        );
        JsonElement encoded = SpawnAnimationConfig.CODEC.encodeStart(JsonOps.INSTANCE, full).getOrThrow();
        SpawnAnimationConfig decoded = SpawnAnimationConfig.CODEC.parse(JsonOps.INSTANCE, encoded).getOrThrow();
        assertEquals(full, decoded);

        JsonElement partialJson = JsonParser.parseString("{\"duration_ticks\": 40}");
        SpawnAnimationConfig partial = SpawnAnimationConfig.CODEC.parse(JsonOps.INSTANCE, partialJson).getOrThrow();
        assertEquals(Optional.empty(), partial.enabled());
        assertEquals(Optional.of(40), partial.durationTicks());
        assertEquals(Optional.empty(), partial.animationStyle());

        JsonElement emptyJson = JsonParser.parseString("{}");
        SpawnAnimationConfig empty = SpawnAnimationConfig.CODEC.parse(JsonOps.INSTANCE, emptyJson).getOrThrow();
        assertEquals(new SpawnAnimationConfig(Optional.empty(), Optional.empty(), Optional.empty()), empty);
    }

    @Test
    void codecRejectsOutOfRangeDurationAndUnknownStyle() {
        DataResult<SpawnAnimationConfig> zeroDuration = SpawnAnimationConfig.CODEC.parse(
                JsonOps.INSTANCE,
                JsonParser.parseString("{\"duration_ticks\": 0}")
        );
        assertTrue(zeroDuration.isError());

        DataResult<SpawnAnimationConfig> hugeDuration = SpawnAnimationConfig.CODEC.parse(
                JsonOps.INSTANCE,
                JsonParser.parseString("{\"duration_ticks\": 500}")
        );
        assertTrue(hugeDuration.isError());

        DataResult<SpawnAnimationConfig> badStyle = SpawnAnimationConfig.CODEC.parse(
                JsonOps.INSTANCE,
                JsonParser.parseString("{\"animation_style\": \"teleport\"}")
        );
        assertTrue(badStyle.isError());
    }

    @Test
    void eligibilityFollowsStrictPrecedence() {
        // Default ground mob: allowed
        assertTrue(SpawnAnimationEligibility.isEligible(null, false, false, false));
        // Flying or water mob: excluded by default
        assertFalse(SpawnAnimationEligibility.isEligible(null, false, false, true));
        // Blacklisted ground mob: excluded
        assertFalse(SpawnAnimationEligibility.isEligible(null, false, true, false));
        // Whitelist overrides blacklist and flying/water class checks
        assertTrue(SpawnAnimationEligibility.isEligible(null, true, true, true));

        // DataMap enabled=false beats whitelist
        SpawnAnimationConfig disabled = new SpawnAnimationConfig(Optional.of(false), Optional.empty(), Optional.empty());
        assertFalse(SpawnAnimationEligibility.isEligible(disabled, true, false, false));

        // DataMap animation_style=none beats whitelist
        SpawnAnimationConfig styleNone = new SpawnAnimationConfig(Optional.empty(), Optional.empty(), Optional.of(SpawnAnimationStyle.NONE));
        assertFalse(SpawnAnimationEligibility.isEligible(styleNone, true, false, false));

        // DataMap enabled=true beats blacklist and flying/water
        SpawnAnimationConfig forceEnable = new SpawnAnimationConfig(Optional.of(true), Optional.of(30), Optional.of(SpawnAnimationStyle.EMERGE));
        assertTrue(SpawnAnimationEligibility.isEligible(forceEnable, false, true, true));

        // DataMap with only duration_ticks does not bypass blacklist
        SpawnAnimationConfig durationOnly = new SpawnAnimationConfig(Optional.empty(), Optional.of(30), Optional.empty());
        assertFalse(SpawnAnimationEligibility.isEligible(durationOnly, false, true, false));
        assertTrue(SpawnAnimationEligibility.isEligible(durationOnly, false, false, false));
    }
}
