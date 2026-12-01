package com.encantation.weather;

import com.encantation.config.EncantationConfig;
import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WeatherSchedulerTest {
    private static final WeatherScheduler.Weights DEFAULT_WEIGHTS =
            new WeatherScheduler.Weights(50, 50, 25, 15, 5, 0.5D, 3.0D);

    @Test
    void configDefaultsMatchExpectedWeights() {
        assertEquals(50, EncantationConfig.getLocalWeatherClearWeight());
        assertEquals(50, EncantationConfig.getLocalWeatherSunnyWeight());
        assertEquals(25, EncantationConfig.getLocalWeatherCloudyWeight());
        assertEquals(15, EncantationConfig.getLocalWeatherRainWeight());
        assertEquals(5, EncantationConfig.getLocalWeatherThunderWeight());
        assertEquals(0.5D, EncantationConfig.getLocalRainAfterRainWeightMultiplier(), 1.0E-9D);
    }

    @Test
    void allZeroWeightsReturnClear() {
        WeatherScheduler.Weights zero = new WeatherScheduler.Weights(0, 0, 0, 0, 0, 0.7D, 3.0D);
        RandomSource random = RandomSource.create(12345L);
        for (WeatherType previous : WeatherType.values()) {
            for (int i = 0; i < 100; i++) {
                assertEquals(WeatherType.CLEAR, WeatherScheduler.roll(previous, zero, random));
            }
        }
    }

    @Test
    void nonFiniteWeightsReturnClear() {
        WeatherScheduler.Weights nanWeights = new WeatherScheduler.Weights(Double.NaN, 10, 10, 10, 10, 1.0D, 1.0D);
        WeatherScheduler.Weights infWeights = new WeatherScheduler.Weights(10, Double.POSITIVE_INFINITY, 10, 10, 10, 1.0D, 1.0D);
        assertEquals(WeatherType.CLEAR, WeatherScheduler.roll(WeatherType.CLEAR, nanWeights, () -> 0.5D));
        assertEquals(WeatherType.CLEAR, WeatherScheduler.roll(WeatherType.CLEAR, infWeights, () -> 0.5D));
    }

    @Test
    void thunderAfterThunderNeverRollsThunder() {
        RandomSource random = RandomSource.create(999L);
        for (int i = 0; i < 10_000; i++) {
            assertNotEquals(WeatherType.THUNDER, WeatherScheduler.roll(WeatherType.THUNDER, DEFAULT_WEIGHTS, random));
        }

        WeatherScheduler.Weights thunderOnly = new WeatherScheduler.Weights(0, 0, 0, 0, 100, 0.7D, 3.0D);
        assertEquals(WeatherType.CLEAR, WeatherScheduler.roll(WeatherType.THUNDER, thunderOnly, () -> 0.5D));
    }

    @Test
    void zeroRainAfterRainMultiplierPreventsConsecutiveRain() {
        WeatherScheduler.Weights noConsecutiveRain = new WeatherScheduler.Weights(65, 30, 15, 25, 10, 0.0D, 3.0D);
        RandomSource random = RandomSource.create(777L);
        for (int i = 0; i < 10_000; i++) {
            assertNotEquals(WeatherType.RAIN, WeatherScheduler.roll(WeatherType.RAIN, noConsecutiveRain, random));
        }
    }

    @Test
    void singleNonZeroWeightIsAlwaysChosen() {
        RandomSource random = RandomSource.create(42L);
        WeatherScheduler.Weights onlyClear = new WeatherScheduler.Weights(10, 0, 0, 0, 0, 1.0D, 1.0D);
        WeatherScheduler.Weights onlySunny = new WeatherScheduler.Weights(0, 10, 0, 0, 0, 1.0D, 1.0D);
        WeatherScheduler.Weights onlyCloudy = new WeatherScheduler.Weights(0, 0, 10, 0, 0, 1.0D, 1.0D);
        WeatherScheduler.Weights onlyRain = new WeatherScheduler.Weights(0, 0, 0, 10, 0, 1.0D, 1.0D);
        WeatherScheduler.Weights onlyThunder = new WeatherScheduler.Weights(0, 0, 0, 0, 10, 1.0D, 1.0D);

        for (int i = 0; i < 200; i++) {
            assertEquals(WeatherType.CLEAR, WeatherScheduler.roll(WeatherType.RAIN, onlyClear, random));
            assertEquals(WeatherType.SUNNY, WeatherScheduler.roll(WeatherType.CLEAR, onlySunny, random));
            assertEquals(WeatherType.SUNNY, WeatherScheduler.roll(WeatherType.SUNNY, onlySunny, random));
            assertEquals(WeatherType.CLOUDY, WeatherScheduler.roll(WeatherType.CLEAR, onlyCloudy, random));
            assertEquals(WeatherType.CLOUDY, WeatherScheduler.roll(WeatherType.CLOUDY, onlyCloudy, random));
            assertEquals(WeatherType.RAIN, WeatherScheduler.roll(WeatherType.CLEAR, onlyRain, random));
            assertEquals(WeatherType.THUNDER, WeatherScheduler.roll(WeatherType.CLEAR, onlyThunder, random));
            assertEquals(WeatherType.THUNDER, WeatherScheduler.roll(WeatherType.RAIN, onlyThunder, random));
        }
    }

    @Test
    void boundaryRollsRespectCumulativeThresholds() {
        WeatherScheduler.Weights weights = new WeatherScheduler.Weights(40, 20, 10, 20, 10, 0.7D, 2.0D);

        // After CLEAR: clear [0, 0.40), sunny [0.40, 0.60), cloudy [0.60, 0.70), rain [0.70, 0.90), thunder [0.90, 1.0)
        assertEquals(WeatherType.CLEAR, WeatherScheduler.roll(WeatherType.CLEAR, weights, () -> 0.0D));
        assertEquals(WeatherType.CLEAR, WeatherScheduler.roll(WeatherType.CLEAR, weights, () -> 0.3999D));
        assertEquals(WeatherType.SUNNY, WeatherScheduler.roll(WeatherType.CLEAR, weights, () -> 0.40D));
        assertEquals(WeatherType.SUNNY, WeatherScheduler.roll(WeatherType.CLEAR, weights, () -> 0.5999D));
        assertEquals(WeatherType.CLOUDY, WeatherScheduler.roll(WeatherType.CLEAR, weights, () -> 0.60D));
        assertEquals(WeatherType.CLOUDY, WeatherScheduler.roll(WeatherType.CLEAR, weights, () -> 0.6999D));
        assertEquals(WeatherType.RAIN, WeatherScheduler.roll(WeatherType.CLEAR, weights, () -> 0.70D));
        assertEquals(WeatherType.RAIN, WeatherScheduler.roll(WeatherType.CLEAR, weights, () -> 0.8999D));
        assertEquals(WeatherType.THUNDER, WeatherScheduler.roll(WeatherType.CLEAR, weights, () -> 0.90D));
        assertEquals(WeatherType.THUNDER, WeatherScheduler.roll(WeatherType.CLEAR, weights, () -> Math.nextDown(1.0D)));

        // After THUNDER: thunder weight is 0 -> upper boundary resolves to RAIN
        assertEquals(WeatherType.RAIN, WeatherScheduler.roll(WeatherType.THUNDER, weights, () -> Math.nextDown(1.0D)));

        // Clear only at upper boundary should still resolve to CLEAR
        WeatherScheduler.Weights clearOnly = new WeatherScheduler.Weights(10, 0, 0, 0, 0, 1.0D, 1.0D);
        assertEquals(WeatherType.CLEAR, WeatherScheduler.roll(WeatherType.CLEAR, clearOnly, () -> Math.nextDown(1.0D)));
    }

    @Test
    void distributionMatchesWeightsAfterClear() {
        int samples = 50_000;
        Map<WeatherType, Integer> counts = sampleDistribution(WeatherType.CLEAR, DEFAULT_WEIGHTS, 101L, samples);

        // 50 / 50 / 25 / 15 / 5 -> total 145
        double total = 145.0D;
        assertRatioWithin(counts.get(WeatherType.CLEAR), samples, 50.0D / total, 0.015D);
        assertRatioWithin(counts.get(WeatherType.SUNNY), samples, 50.0D / total, 0.015D);
        assertRatioWithin(counts.get(WeatherType.CLOUDY), samples, 25.0D / total, 0.015D);
        assertRatioWithin(counts.get(WeatherType.RAIN), samples, 15.0D / total, 0.015D);
        assertRatioWithin(counts.get(WeatherType.THUNDER), samples, 5.0D / total, 0.015D);
    }

    @Test
    void postRainMultipliersReduceRainAndIncreaseThunderChance() {
        int samples = 50_000;
        Map<WeatherType, Integer> counts = sampleDistribution(WeatherType.RAIN, DEFAULT_WEIGHTS, 202L, samples);

        // 50 / 50 / 25 / (15 * 0.5 = 7.5) / (5 * 3.0 = 15) -> total 147.5
        double total = 147.5D;
        assertRatioWithin(counts.get(WeatherType.CLEAR), samples, 50.0D / total, 0.015D);
        assertRatioWithin(counts.get(WeatherType.SUNNY), samples, 50.0D / total, 0.015D);
        assertRatioWithin(counts.get(WeatherType.CLOUDY), samples, 25.0D / total, 0.015D);
        assertRatioWithin(counts.get(WeatherType.RAIN), samples, 7.5D / total, 0.015D);
        assertRatioWithin(counts.get(WeatherType.THUNDER), samples, 15.0D / total, 0.015D);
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
