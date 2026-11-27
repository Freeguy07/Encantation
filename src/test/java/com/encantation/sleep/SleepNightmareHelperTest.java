package com.encantation.sleep;

import com.encantation.config.EncantationConfig;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SleepNightmareHelperTest {
    @Test
    void lightAboveThresholdNeverTriggersNightmare() {
        assertEquals(0.0D, SleepNightmareHelper.nightmareChance(15), 1.0E-9D);
        assertEquals(0.0D, SleepNightmareHelper.nightmareChance(14), 1.0E-9D);
        assertTrue(SleepNightmareHelper.maxLightLevelForRoll(0.0D) <= SleepNightmareHelper.NIGHTMARE_LIGHT_THRESHOLD);
    }

    @Test
    void exactProbabilityProgressionAtAndBelowLight13() {
        assertEquals(0.15D, SleepNightmareHelper.nightmareChance(13), 1.0E-9D);
        assertEquals(0.18D, SleepNightmareHelper.nightmareChance(12), 1.0E-9D);
        assertEquals(0.42D, SleepNightmareHelper.nightmareChance(4), 1.0E-9D);
        assertEquals(0.54D, SleepNightmareHelper.nightmareChance(0), 1.0E-9D);
        assertEquals(0.54D, SleepNightmareHelper.nightmareChance(-3), 1.0E-9D);

        for (int light = 0; light <= 13; light++) {
            double expected = (15 + (13 - light) * 3) / 100.0D;
            assertEquals(expected, SleepNightmareHelper.nightmareChance(light), 1.0E-12D,
                    "Unexpected nightmare chance at light level " + light);
        }
    }

    @Test
    void rollComparisonUsesStrictLessThan() {
        assertEquals(4, SleepNightmareHelper.maxLightLevelForRoll(0.4199D));
        assertEquals(3, SleepNightmareHelper.maxLightLevelForRoll(0.42D));
        assertEquals(13, SleepNightmareHelper.maxLightLevelForRoll(0.1499D));
        assertEquals(12, SleepNightmareHelper.maxLightLevelForRoll(0.15D));
    }

    @Test
    void maxLightLevelForRollMatchesNightmareChanceExactly() {
        double[] sampleRolls = new double[16 * 3 + 5];
        int idx = 0;
        sampleRolls[idx++] = 0.0D;
        sampleRolls[idx++] = 0.5D;
        sampleRolls[idx++] = 0.999999D;
        sampleRolls[idx++] = 1.0D;
        sampleRolls[idx++] = Double.NaN;
        for (int light = 0; light <= 15; light++) {
            double c = SleepNightmareHelper.nightmareChance(light);
            sampleRolls[idx++] = Math.nextDown(c);
            sampleRolls[idx++] = c;
            sampleRolls[idx++] = Math.nextUp(c);
        }

        for (double roll : sampleRolls) {
            int maxLight = SleepNightmareHelper.maxLightLevelForRoll(roll);
            for (int light = 0; light <= 15; light++) {
                double chance = SleepNightmareHelper.nightmareChance(light);
                boolean expected = chance > 0.0D && roll < chance;
                boolean actual = maxLight >= 0 && light <= maxLight;
                assertEquals(expected, actual,
                        "Mismatch for roll=" + roll + ", light=" + light + ", maxLight=" + maxLight);
            }
        }
    }

    @Test
    void nightmareCheckRunsBeforeVanillaNightSkipTick() {
        assertTrue(SleepNightmareHelper.NIGHTMARE_CHECK_SLEEP_TICKS > 0);
        assertTrue(SleepNightmareHelper.NIGHTMARE_CHECK_SLEEP_TICKS < 100);
    }

    @Test
    void perimeterRingsAreUniqueAndExactChebyshevDistanceFromBed() {
        int[] xs = new int[32];
        int[] zs = new int[32];
        int[] expectedTwoBlockCounts = {0, 10, 18, 26};
        int[] expectedSingleBlockCounts = {0, 8, 16, 24};

        for (int radius = 1; radius <= 3; radius++) {
            int count = SleepNightmareManager.fillPerimeterRing(10, 10, 20, 21, radius, xs, zs);
            assertEquals(expectedTwoBlockCounts[radius], count);
            Set<BlockPos> seen = new HashSet<>();
            for (int i = 0; i < count; i++) {
                int x = xs[i];
                int z = zs[i];
                assertTrue(seen.add(new BlockPos(x, 0, z)), "Duplicate perimeter cell at radius " + radius);
                int dx = Math.abs(x - 10);
                int dz = z < 20 ? 20 - z : (z > 21 ? z - 21 : 0);
                assertEquals(radius, Math.max(dx, dz), "Unexpected distance for (" + x + ", " + z + ")");
            }

            int singleCount = SleepNightmareManager.fillPerimeterRing(0, 0, 0, 0, radius, xs, zs);
            assertEquals(expectedSingleBlockCounts[radius], singleCount);
        }
    }

    @Test
    void configDefaultsToSleepNightmaresEnabled() {
        assertTrue(EncantationConfig.getLocalEnableSleepNightmares());
    }
}
