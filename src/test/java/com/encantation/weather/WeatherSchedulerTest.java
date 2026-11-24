package com.encantation.weather;

import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WeatherSchedulerTest {
    private static final WeatherScheduler.Weights DEFAULT_WEIGHTS =
            new WeatherScheduler.Weights(65, 25, 10, 0.7D, 3.0D);

    @Test
    void allZeroWeightsReturnClear() {
        WeatherScheduler.Weights zero = new WeatherScheduler.Weights(0, 0, 0, 0.7D, 3.0D);
        RandomSource random = RandomSource.create(12345L);
        for (WeatherType previous : WeatherType.values()) {
            for (int i = 0; i < 100; i++) {
                assertEquals(WeatherType.CLEAR, WeatherScheduler.roll(previous, zero, random));
            }
        }
    }

    @Test
    void nonFiniteWeightsReturnClear() {
        WeatherScheduler.Weights nanWeights = new WeatherScheduler.Weights(Double.NaN, 10, 10, 1.0D, 1.0D);
        WeatherScheduler.Weights infWeights = new WeatherScheduler.Weights(Double.POSITIVE_INFINITY, 10, 10, 1.0D, 1.0D);
        assertEquals(WeatherType.CLEAR, WeatherScheduler.roll(WeatherType.CLEAR, nanWeights, () -> 0.5D));
        assertEquals(WeatherType.CLEAR, WeatherScheduler.roll(WeatherType.CLEAR, infWeights, () -> 0.5D));
    }

    @Test
    void thunderAfterThunderNeverRollsThunder() {
        RandomSource random = RandomSource.create(999L);
        for (int i = 0; i < 10_000; i++) {
            assertNotEquals(WeatherType.THUNDER, WeatherScheduler.roll(WeatherType.THUNDER, DEFAULT_WEIGHTS, random));
        }

        WeatherScheduler.Weights thunderOnly = new WeatherScheduler.Weights(0, 0, 100, 0.7D, 3.0D);
        assertEquals(WeatherType.CLEAR, WeatherScheduler.roll(WeatherType.THUNDER, thunderOnly, () -> 0.5D));
    }

    @Test
    void zeroRainAfterRainMultiplierPreventsConsecutiveRain() {
        WeatherScheduler.Weights noConsecutiveRain = new WeatherScheduler.Weights(65, 25, 10, 0.0D, 3.0D);
        RandomSource random = RandomSource.create(777L);
        for (int i = 0; i < 10_000; i++) {
            assertNotEquals(WeatherType.RAIN, WeatherScheduler.roll(WeatherType.RAIN, noConsecutiveRain, random));
        }
    }

    @Test
    void singleNonZeroWeightIsAlwaysChosen() {
        RandomSource random = RandomSource.create(42L);
        WeatherScheduler.Weights onlyClear = new WeatherScheduler.Weights(10, 0, 0, 1.0D, 1.0D);
        WeatherScheduler.Weights onlyRain = new WeatherScheduler.Weights(0, 10, 0, 1.0D, 1.0D);
        WeatherScheduler.Weights onlyThunder = new WeatherScheduler.Weights(0, 0, 10, 1.0D, 1.0D);

        for (int i = 0; i < 200; i++) {
            assertEquals(WeatherType.CLEAR, WeatherScheduler.roll(WeatherType.RAIN, onlyClear, random));
            assertEquals(WeatherType.RAIN, WeatherScheduler.roll(WeatherType.CLEAR, onlyRain, random));
            assertEquals(WeatherType.THUNDER, WeatherScheduler.roll(WeatherType.CLEAR, onlyThunder, random));
            assertEquals(WeatherType.THUNDER, WeatherScheduler.roll(WeatherType.RAIN, onlyThunder, random));
        }
    }

    @Test
    void boundaryRollsRespectCumulativeThresholds() {
        WeatherScheduler.Weights weights = new WeatherScheduler.Weights(50, 30, 20, 0.7D, 2.0D);

        // After CLEAR: clear [0, 0.50), rain [0.50, 0.80), thunder [0.80, 1.0)
        assertEquals(WeatherType.CLEAR, WeatherScheduler.roll(WeatherType.CLEAR, weights, () -> 0.0D));
        assertEquals(WeatherType.CLEAR, WeatherScheduler.roll(WeatherType.CLEAR, weights, () -> 0.4999D));
        assertEquals(WeatherType.RAIN, WeatherScheduler.roll(WeatherType.CLEAR, weights, () -> 0.50D));
        assertEquals(WeatherType.RAIN, WeatherScheduler.roll(WeatherType.CLEAR, weights, () -> 0.7999D));
        assertEquals(WeatherType.THUNDER, WeatherScheduler.roll(WeatherType.CLEAR, weights, () -> 0.80D));
        assertEquals(WeatherType.THUNDER, WeatherScheduler.roll(WeatherType.CLEAR, weights, () -> Math.nextDown(1.0D)));

        // After THUNDER: thunder weight is 0 -> clear [0, 50/80), rain [50/80, 1.0)
        assertEquals(WeatherType.RAIN, WeatherScheduler.roll(WeatherType.THUNDER, weights, () -> Math.nextDown(1.0D)));

        // Clear only at upper boundary should still resolve to CLEAR
        WeatherScheduler.Weights clearOnly = new WeatherScheduler.Weights(10, 0, 0, 1.0D, 1.0D);
        assertEquals(WeatherType.CLEAR, WeatherScheduler.roll(WeatherType.CLEAR, clearOnly, () -> Math.nextDown(1.0D)));
    }

    @Test
    void distributionMatchesWeightsAfterClear() {
        int samples = 50_000;
        Map<WeatherType, Integer> counts = sampleDistribution(WeatherType.CLEAR, DEFAULT_WEIGHTS, 101L, samples);

        // 65 / 25 / 10
        assertRatioWithin(counts.get(WeatherType.CLEAR), samples, 0.65D, 0.015D);
        assertRatioWithin(counts.get(WeatherType.RAIN), samples, 0.25D, 0.015D);
        assertRatioWithin(counts.get(WeatherType.THUNDER), samples, 0.10D, 0.015D);
    }

    @Test
    void postRainMultipliersReduceRainAndIncreaseThunderChance() {
        int samples = 50_000;
        Map<WeatherType, Integer> counts = sampleDistribution(WeatherType.RAIN, DEFAULT_WEIGHTS, 202L, samples);

        // 65 / (25 * 0.7 = 17.5) / (10 * 3.0 = 30) -> total 112.5: clear=57.78%, rain=15.56%, thunder=26.67%
        assertRatioWithin(counts.get(WeatherType.CLEAR), samples, 65.0D / 112.5D, 0.015D);
        assertRatioWithin(counts.get(WeatherType.RAIN), samples, 17.5D / 112.5D, 0.015D);
        assertRatioWithin(counts.get(WeatherType.THUNDER), samples, 30.0D / 112.5D, 0.015D);
    }

    private static Map<WeatherType, Integer> sampleDistribution(
            WeatherType previous,
            WeatherScheduler.Weights weights,
            long seed,
            int samples
    ) {
        RandomSource random = RandomSource.create(seed);
        Map<WeatherType, Integer> counts = new EnumMap<>(WeatherType.class);
        for (WeatherType type : WeatherType.values()) {
            counts.put(type, 0);
        }
        for (int i = 0; i < samples; i++) {
            WeatherType rolled = WeatherScheduler.roll(previous, weights, random);
            counts.merge(rolled, 1, Integer::sum);
        }
        return counts;
    }

    private static void assertRatioWithin(int count, int total, double expected, double tolerance) {
        double actual = (double) count / total;
        assertTrue(
                Math.abs(actual - expected) <= tolerance,
                () -> "Expected ratio " + expected + " +/- " + tolerance + " but got " + actual
        );
    }
}
