package com.encantation.weather;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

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
    void onlyVanillaAndRealisticCloudNoiseTypesAndPresetsExistWithVanillaDefault() {
        assertEquals(
                Arrays.asList(CloudNoiseType.VANILLA, CloudNoiseType.REALISTIC),
                Arrays.asList(CloudNoiseType.values())
        );
        assertEquals(
                Arrays.asList(CloudNoiseSettings.Preset.VANILLA, CloudNoiseSettings.Preset.REALISTIC),
                Arrays.asList(CloudNoiseSettings.Preset.values())
        );
        assertEquals(CloudNoiseType.VANILLA, CloudNoiseSettings.DEFAULT_TYPE);
        assertEquals(CloudNoiseType.VANILLA, CloudNoiseSettings.DEFAULT.type());
        assertEquals(CloudNoiseSettings.Preset.VANILLA, CloudNoiseSettings.Preset.match(CloudNoiseSettings.DEFAULT));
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
            for (int z = -48; z < 48; z++) {
                for (int x = -48; x < 48; x++) {
                    double val = CloudNoiseGenerator.sampleNormalized(settings, x, z, 0.0D);
                    assertTrue(val >= 0.0D && val <= 1.0D, "Sample out of [0, 1] for " + type + ": " + val);
                    if (val >= threshold) {
                        occupied++;
                    }
                    total++;
                }
            }
            double ratio = (double) occupied / (double) total;
            assertTrue(ratio > 0.25D && ratio < 0.75D,
                    "Expected balanced partial cloud coverage for " + type + ", got ratio=" + ratio);
        }
    }

    @Test
    void weatherCoverageProgressionIsMonotonicFromClearToThunder() {
        double[] levels = {0.1D, 0.25D, 0.5D, 0.9D, 1.0D, 1.5D, 2.0D};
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
        for (CloudNoiseType type : CloudNoiseType.values()) {
            CloudNoiseSettings seedA = CloudNoiseSettings.DEFAULT.withType(type).withCoverage(0.5D).withSeed(42L);
            CloudNoiseSettings seedB = CloudNoiseSettings.DEFAULT.withType(type).withCoverage(0.5D).withSeed(99999L);

            int differences = 0;
            for (int z = -20; z < 20; z++) {
                for (int x = -20; x < 20; x++) {
                    double a1 = CloudNoiseGenerator.sampleNormalized(seedA, x, z, 0.0D);
                    double a2 = CloudNoiseGenerator.sampleNormalized(seedA, x, z, 0.0D);
                    assertEquals(a1, a2, 1.0E-12D, "Same seed must be deterministic for " + type);
                    if (isOccupied(seedA, x, z, 0.0D) != isOccupied(seedB, x, z, 0.0D)) {
                        differences++;
                    }
                }
            }
            assertTrue(differences > 100, "Different seeds should produce distinct cloud patterns for " + type);
        }
    }

    @Test
    void fillOccupancyGridMatchesPointSampling() {
        int radius = 8;
        int span = radius * 2 + 3;
        boolean[] grid = new boolean[span * span];
        CloudNoiseSettings settings = CloudNoiseSettings.Preset.REALISTIC
                .settingsPreservingSeedAndCoverage(1234L, 0.75D)
                .withMorphSpeed(0.2D);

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
    void timeSliceMorphsCloudPatternForBothTypes() {
        for (CloudNoiseType type : CloudNoiseType.values()) {
            CloudNoiseSettings settings = CloudNoiseSettings.DEFAULT.withType(type).withCoverage(0.5D).withMorphSpeed(1.0D);
            int changed = 0;
            for (int z = -24; z < 24; z++) {
                for (int x = -24; x < 24; x++) {
                    if (isOccupied(settings, x, z, 0.0D) != isOccupied(settings, x, z, 1.5D)) {
                        changed++;
                    }
                }
            }
            assertTrue(changed > 100, "Advancing timeSlice should evolve cloud shapes for " + type + ", changed=" + changed);
        }
    }

    @Test
    void vanillaPresetHasCrispEdgyCharacterWhileRealisticProducesBiggerSmootherClouds() {
        CloudNoiseSettings vanilla = CloudNoiseSettings.Preset.VANILLA.settingsPreservingSeed(0L);
        CloudNoiseSettings realistic = CloudNoiseSettings.Preset.REALISTIC.settingsPreservingSeed(0L);

        assertEquals(CloudNoiseSettings.Preset.VANILLA, CloudNoiseSettings.Preset.match(vanilla));
        assertEquals(CloudNoiseSettings.Preset.VANILLA, CloudNoiseSettings.Preset.match(vanilla.withSeed(98765L).withCoverage(0.5D)));
        assertEquals(CloudNoiseSettings.Preset.REALISTIC, CloudNoiseSettings.Preset.match(realistic));
        assertEquals(CloudNoiseSettings.Preset.REALISTIC, CloudNoiseSettings.Preset.match(realistic.withSeed(4242L).withCoverage(1.0D)));

        // Evaluate clear-weather density and perimeter-to-area smoothness over a large 160x160 sky sample
        int size = 160;
        double vanillaClearOccupancy = occupancyRatio(vanilla, size);
        double realisticClearOccupancy = occupancyRatio(realistic, size);
        assertTrue(vanillaClearOccupancy > 0.12D && vanillaClearOccupancy < 0.42D,
                "Expected Vanilla clear occupancy in [12%, 42%], got " + vanillaClearOccupancy);
        assertTrue(realisticClearOccupancy > 0.12D && realisticClearOccupancy < 0.45D,
                "Expected Realistic clear occupancy in [12%, 45%], got " + realisticClearOccupancy);

        // At equal 0.5 coverage, Realistic clouds must have substantially lower perimeter-to-area ratio
        // (bigger, smoother cohesive cloud banks vs square, edgy, noisy Vanilla silhouettes)
        double vanillaEdgeRatio = perimeterToAreaRatio(vanilla.withCoverage(0.5D), size);
        double realisticEdgeRatio = perimeterToAreaRatio(realistic.withCoverage(0.5D), size);
        assertTrue(realisticEdgeRatio < vanillaEdgeRatio * 0.65D,
                "Expected Realistic clouds to be significantly smoother & bigger than Vanilla "
                        + "(realisticEdgeRatio=" + realisticEdgeRatio + ", vanillaEdgeRatio=" + vanillaEdgeRatio + ")");

        // In clear-weather skies, individual Realistic clouds should closely match equivalent-area disks
        double realisticCircularity = meanDiskCircularity(realistic, 256);
        double vanillaCircularity = meanDiskCircularity(vanilla, 256);
        assertTrue(realisticCircularity > 0.78D,
                "Expected Realistic clouds to be strongly circular (> 0.78 disk overlap), got " + realisticCircularity);
        assertTrue(realisticCircularity > vanillaCircularity + 0.08D,
                "Expected Realistic clouds to be more circular than Vanilla "
                        + "(realistic=" + realisticCircularity + ", vanilla=" + vanillaCircularity + ")");
    }

    private static double meanDiskCircularity(CloudNoiseSettings settings, int size) {
        boolean[][] grid = new boolean[size][size];
        boolean[][] visited = new boolean[size][size];
        for (int z = 0; z < size; z++) {
            for (int x = 0; x < size; x++) {
                grid[z][x] = isOccupied(settings, x, z, 0.0D);
            }
        }

        int[] queueX = new int[size * size];
        int[] queueZ = new int[size * size];
        double totalCircularity = 0.0D;
        int componentCount = 0;

        for (int z = 0; z < size; z++) {
            for (int x = 0; x < size; x++) {
                if (!grid[z][x] || visited[z][x]) {
                    continue;
                }
                int head = 0;
                int tail = 0;
                visited[z][x] = true;
                queueX[tail] = x;
                queueZ[tail] = z;
                tail++;

                boolean touchesBorder = false;
                double sumX = 0.0D;
                double sumZ = 0.0D;

                while (head < tail) {
                    int cx = queueX[head];
                    int cz = queueZ[head];
                    head++;
                    sumX += cx;
                    sumZ += cz;
                    if (cx == 0 || cz == 0 || cx == size - 1 || cz == size - 1) {
                        touchesBorder = true;
                    }
                    if (cx > 0 && grid[cz][cx - 1] && !visited[cz][cx - 1]) {
                        visited[cz][cx - 1] = true;
                        queueX[tail] = cx - 1;
                        queueZ[tail] = cz;
                        tail++;
                    }
                    if (cx + 1 < size && grid[cz][cx + 1] && !visited[cz][cx + 1]) {
                        visited[cz][cx + 1] = true;
                        queueX[tail] = cx + 1;
                        queueZ[tail] = cz;
                        tail++;
                    }
                    if (cz > 0 && grid[cz - 1][cx] && !visited[cz - 1][cx]) {
                        visited[cz - 1][cx] = true;
                        queueX[tail] = cx;
                        queueZ[tail] = cz - 1;
                        tail++;
                    }
                    if (cz + 1 < size && grid[cz + 1][cx] && !visited[cz + 1][cx]) {
                        visited[cz + 1][cx] = true;
                        queueX[tail] = cx;
                        queueZ[tail] = cz + 1;
                        tail++;
                    }
                }

                if (touchesBorder || tail < 16) {
                    continue;
                }
                double meanX = sumX / tail;
                double meanZ = sumZ / tail;
                double eqRadiusSq = tail / Math.PI;
                int insideDisk = 0;
                for (int i = 0; i < tail; i++) {
                    double dx = queueX[i] - meanX;
                    double dz = queueZ[i] - meanZ;
                    if (dx * dx + dz * dz <= eqRadiusSq) {
                        insideDisk++;
                    }
                }
                totalCircularity += (double) insideDisk / (double) tail;
                componentCount++;
            }
        }
        return componentCount == 0 ? 0.0D : totalCircularity / componentCount;
    }

    private static double occupancyRatio(CloudNoiseSettings settings, int size) {
        int occupied = 0;
        for (int z = 0; z < size; z++) {
            for (int x = 0; x < size; x++) {
                if (isOccupied(settings, x, z, 0.0D)) {
                    occupied++;
                }
            }
        }
        return (double) occupied / (double) (size * size);
    }

    private static double perimeterToAreaRatio(CloudNoiseSettings settings, int size) {
        boolean[][] grid = new boolean[size][size];
        int area = 0;
        for (int z = 0; z < size; z++) {
            for (int x = 0; x < size; x++) {
                grid[z][x] = isOccupied(settings, x, z, 0.0D);
                if (grid[z][x]) {
                    area++;
                }
            }
        }
        if (area == 0) {
            return 0.0D;
        }
        int perimeter = 0;
        for (int z = 1; z < size - 1; z++) {
            for (int x = 1; x < size - 1; x++) {
                if (!grid[z][x]) {
                    continue;
                }
                if (!grid[z - 1][x]) perimeter++;
                if (!grid[z + 1][x]) perimeter++;
                if (!grid[z][x - 1]) perimeter++;
                if (!grid[z][x + 1]) perimeter++;
            }
        }
        return (double) perimeter / (double) area;
    }

    @Test
    void shiftOccupancyGridMatchesFullFillAcrossAllDirections() {
        int radius = 8;
        int span = radius * 2 + 3;
        CloudNoiseSettings[] configs = {
                CloudNoiseSettings.Preset.VANILLA.settingsPreservingSeed(4242L),
                CloudNoiseSettings.Preset.REALISTIC.settingsPreservingSeedAndCoverage(9876L, 0.75D)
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
