package com.encantation.weather;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CloudNoiseGeneratorTest {
    private static boolean isOccupied(CloudNoiseSettings settings, int cellX, int cellZ, double timeSlice) {
        double coverage = settings.coverage();
        if (coverage <= CloudNoiseSettings.MIN_COVERAGE) {
            return false;
        }
        if (coverage >= CloudNoiseSettings.MAX_COVERAGE) {
            return true;
        }
        return CloudNoiseGenerator.sampleNormalized(settings, cellX, cellZ, timeSlice)
                >= CloudNoiseGenerator.coverageToThreshold(coverage);
    }

    @Test
    void zeroAndMaxCoverageHoldForAllNoiseTypes() {
        int radius = 10;
        int span = radius * 2 + 3;
        boolean[] grid = new boolean[span * span];
        for (CloudNoiseType type : CloudNoiseType.values()) {
            CloudNoiseSettings empty = CloudNoiseSettings.DEFAULT.withType(type).withCoverage(CloudNoiseSettings.MIN_COVERAGE);
            CloudNoiseSettings full = CloudNoiseSettings.DEFAULT.withType(type).withCoverage(CloudNoiseSettings.MAX_COVERAGE);

            CloudNoiseGenerator.fillOccupancyGrid(empty, 0, 0, radius, 0.0D, grid);
            for (boolean cell : grid) {
                assertFalse(cell, "Coverage 0.0 should always be empty for " + type);
            }

            CloudNoiseGenerator.fillOccupancyGrid(full, 0, 0, radius, 0.0D, grid);
            for (boolean cell : grid) {
                assertTrue(cell, "Coverage 2.0 should always be occupied for " + type);
            }
        }
    }

    @Test
    void midCoverageProducesBalancedPartialSkyForAllNoiseTypes() {
        for (CloudNoiseType type : CloudNoiseType.values()) {
            CloudNoiseSettings settings = CloudNoiseSettings.DEFAULT.withType(type).withCoverage(0.5D);
            double threshold = CloudNoiseGenerator.coverageToThreshold(settings.coverage());
            int occupied = 0;
            int total = 0;
            for (int z = -32; z < 32; z++) {
                for (int x = -32; x < 32; x++) {
                    double val = CloudNoiseGenerator.sampleNormalized(settings, x, z, 0.0D);
                    assertTrue(val >= 0.0D && val <= 1.0D, "Sample out of [0, 1] for " + type + ": " + val);
                    if (val >= threshold) {
                        occupied++;
                    }
                    total++;
                }
            }
            double ratio = (double) occupied / (double) total;
            assertTrue(ratio > 0.15D && ratio < 0.85D,
                    "Expected balanced partial cloud coverage for " + type + ", got ratio=" + ratio);
        }
    }

    @Test
    void weatherCoverageProgressionIsMonotonicFromClearToThunder() {
        double[] levels = {0.1D, 0.4D, 0.5D, 0.9D, 1.0D, 1.5D, 2.0D};
        for (CloudNoiseType type : CloudNoiseType.values()) {
            int previousCount = -1;
            for (double coverage : levels) {
                CloudNoiseSettings settings = CloudNoiseSettings.DEFAULT.withType(type).withCoverage(coverage);
                int occupied = 0;
                for (int z = -24; z < 24; z++) {
                    for (int x = -24; x < 24; x++) {
                        if (isOccupied(settings, x, z, 0.0D)) {
                            occupied++;
                        }
                    }
                }
                assertTrue(occupied >= previousCount,
                        "Expected non-decreasing cloud count for " + type + " at coverage=" + coverage
                                + " (prev=" + previousCount + ", curr=" + occupied + ")");
                previousCount = occupied;
            }
            assertEquals(48 * 48, previousCount, "Coverage 2.0 must fill the entire sky for " + type);
        }
    }

    @Test
    void noiseIsDeterministicAndChangesWithSeed() {
        CloudNoiseSettings seedA = CloudNoiseSettings.DEFAULT.withSeed(42L);
        CloudNoiseSettings seedB = CloudNoiseSettings.DEFAULT.withSeed(99999L);

        int differences = 0;
        for (int z = -16; z < 16; z++) {
            for (int x = -16; x < 16; x++) {
                double a1 = CloudNoiseGenerator.sampleNormalized(seedA, x, z, 0.0D);
                double a2 = CloudNoiseGenerator.sampleNormalized(seedA, x, z, 0.0D);
                assertEquals(a1, a2, 1.0E-12D, "Same seed must be deterministic");
                if (isOccupied(seedA, x, z, 0.0D) != isOccupied(seedB, x, z, 0.0D)) {
                    differences++;
                }
            }
        }
        assertTrue(differences > 100, "Different seeds should produce distinct cloud patterns");
    }

    @Test
    void fillOccupancyGridMatchesPointSampling() {
        int radius = 8;
        int span = radius * 2 + 3;
        boolean[] grid = new boolean[span * span];
        CloudNoiseSettings settings = CloudNoiseSettings.Preset.STORM_FRONT.settingsPreservingSeed(1234L);

        int centerX = 135;
        int centerZ = -412;
        double timeSlice = 0.75D;
        CloudNoiseGenerator.fillOccupancyGrid(settings, centerX, centerZ, radius, timeSlice, grid);

        for (int lz = 0; lz < span; lz++) {
            int gz = centerZ - radius - 1 + lz;
            for (int lx = 0; lx < span; lx++) {
                int gx = centerX - radius - 1 + lx;
                boolean expected = isOccupied(settings, gx, gz, timeSlice);
                assertEquals(expected, grid[lz * span + lx],
                        "Batch grid mismatch at (" + gx + ", " + gz + ")");
            }
        }
    }

    @Test
    void timeSliceMorphsCloudPattern() {
        CloudNoiseSettings settings = CloudNoiseSettings.DEFAULT.withMorphSpeed(1.0D);
        int changed = 0;
        for (int z = -20; z < 20; z++) {
            for (int x = -20; x < 20; x++) {
                if (isOccupied(settings, x, z, 0.0D) != isOccupied(settings, x, z, 1.2D)) {
                    changed++;
                }
            }
        }
        assertTrue(changed > 100, "Advancing timeSlice should evolve cloud shapes");
    }

    @Test
    void vanillaPresetMimicsVanillaCloudsTextureCharacteristics() {
        CloudNoiseSettings vanilla = CloudNoiseSettings.Preset.VANILLA.settingsPreservingSeed(0L);
        assertEquals(CloudNoiseSettings.Preset.VANILLA, CloudNoiseSettings.Preset.match(vanilla));
        assertEquals(CloudNoiseSettings.Preset.VANILLA, CloudNoiseSettings.Preset.match(vanilla.withSeed(98765L)));

        int size = 128;
        int occupied = 0;
        for (int z = 0; z < size; z++) {
            for (int x = 0; x < size; x++) {
                if (isOccupied(vanilla, x, z, 0.0D)) {
                    occupied++;
                }
            }
        }
        double ratio = (double) occupied / (double) (size * size);
        // Vanilla clouds.png is ~20.4% occupied
        assertTrue(ratio > 0.14D && ratio < 0.28D,
                "Expected vanilla preset occupancy near ~20%, got " + ratio);
    }

    @Test
    void shiftOccupancyGridMatchesFullFillAcrossAllDirections() {
        int radius = 8;
        int span = radius * 2 + 3;
        CloudNoiseSettings[] configs = {
                CloudNoiseSettings.DEFAULT.withSeed(4242L),
                CloudNoiseSettings.Preset.STORM_FRONT.settingsPreservingSeed(9876L)
        };
        int[][] deltas = {
                {0, 0},
                {1, 0},
                {-1, 0},
                {0, 1},
                {0, -1},
                {3, -2},
                {-4, 5},
                {span, 0},
                {0, -span - 2}
        };

        for (CloudNoiseSettings settings : configs) {
            int centerX = 25;
            int centerZ = -60;
            double timeSlice = 0.35D;

            boolean[] grid = new boolean[span * span];
            boolean[] scratch = new boolean[span * span];
            boolean[] expected = new boolean[span * span];
            CloudNoiseGenerator.fillOccupancyGrid(settings, centerX, centerZ, radius, timeSlice, grid);

            for (int[] delta : deltas) {
                int nextX = centerX + delta[0];
                int nextZ = centerZ + delta[1];
                boolean[] shifted = CloudNoiseGenerator.shiftOccupancyGrid(
                        settings, centerX, centerZ, nextX, nextZ, radius, timeSlice, grid, scratch
                );
                if (shifted != grid) {
                    scratch = grid;
                    grid = shifted;
                }
                CloudNoiseGenerator.fillOccupancyGrid(settings, nextX, nextZ, radius, timeSlice, expected);

                for (int i = 0; i < expected.length; i++) {
                    assertEquals(expected[i], grid[i],
                            "Shift mismatch for delta=(" + delta[0] + "," + delta[1] + ") at idx=" + i);
                }
                centerX = nextX;
                centerZ = nextZ;
            }
        }
    }
}
