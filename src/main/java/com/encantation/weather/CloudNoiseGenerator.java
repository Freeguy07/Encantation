package com.encantation.weather;

import net.minecraft.util.Mth;

/**
 * Allocation-free 3D procedural noise generator for blocky cloud grids.
 * Supports Perlin, Simplex, Ridged, Billow, and Cellular noise with multi-octave fBm,
 * anisotropic stretching, optional domain warping, and optional time morphing.
 */
public final class CloudNoiseGenerator {
    private static final double F3 = 1.0D / 3.0D;
    private static final double G3 = 1.0D / 6.0D;

    private static final long WARP_SEED_X = 0x517CC1B727220A95L;
    private static final long WARP_SEED_Z = 0x9E3779B97F4A7C15L;
    private static final long OCTAVE_SEED_STEP = 0x94D049BB133111EBL;

    // 16-entry padded 3D gradient table (12 cube edges + 4 symmetric regular-tetrahedron repeats)
    // so gradient lookup uses a single '& 15' bitmask instead of 64-bit modulo.
    private static final int[][] GRAD3 = {
            {1, 1, 0}, {-1, 1, 0}, {1, -1, 0}, {-1, -1, 0},
            {1, 0, 1}, {-1, 0, 1}, {1, 0, -1}, {-1, 0, -1},
            {0, 1, 1}, {0, -1, 1}, {0, 1, -1}, {0, -1, -1},
            {1, 1, 0}, {-1, 1, 0}, {0, -1, 1}, {0, -1, -1}
    };

    private CloudNoiseGenerator() {
    }

    private static final double COVERAGE_THRESHOLD_EXPONENT = 0.55D;

    /**
     * Maps cloud coverage in {@code [0.0, 2.0]} to a normalized noise threshold in {@code [0.0, 1.0]}
     * so {@code 0.4} is light/vanilla clear sky, {@code 1.0} is heavy ~85–95% overcast, and {@code 2.0} is 100% solid.
     */
    public static double coverageToThreshold(double coverage) {
        if (coverage <= CloudNoiseSettings.MIN_COVERAGE) {
            return 1.0D;
        }
        if (coverage >= CloudNoiseSettings.MAX_COVERAGE) {
            return 0.0D;
        }
        double normalized = coverage / CloudNoiseSettings.MAX_COVERAGE;
        return 1.0D - Math.pow(normalized, COVERAGE_THRESHOLD_EXPONENT);
    }

    public static boolean isCloudOccupied(CloudNoiseSettings settings, int cellX, int cellZ, double timeSlice) {
        double coverage = settings.coverage();
        if (coverage <= CloudNoiseSettings.MIN_COVERAGE) {
            return false;
        }
        if (coverage >= CloudNoiseSettings.MAX_COVERAGE) {
            return true;
        }
        return sampleNormalized(settings, cellX, cellZ, timeSlice) >= coverageToThreshold(coverage);
    }

    /**
     * Fills a square occupancy grid of width {@code 2 * radius + 3} (covering {@code [-radius - 1, radius + 1]}
     * around {@code (centerCellX, centerCellZ)}) so neighbor face culling uses O(1) array lookups.
     */
    public static void fillOccupancyGrid(
            CloudNoiseSettings settings,
            int centerCellX,
            int centerCellZ,
            int radius,
            double timeSlice,
            boolean[] outGrid
    ) {
        int span = radius * 2 + 3;
        int total = span * span;
        if (outGrid.length < total) {
            throw new IllegalArgumentException("Output occupancy grid too small: " + outGrid.length + " < " + total);
        }

        double coverage = settings.coverage();
        if (coverage <= CloudNoiseSettings.MIN_COVERAGE) {
            java.util.Arrays.fill(outGrid, 0, total, false);
            return;
        }
        if (coverage >= CloudNoiseSettings.MAX_COVERAGE) {
            java.util.Arrays.fill(outGrid, 0, total, true);
            return;
        }

        double threshold = coverageToThreshold(coverage);
        int minX = centerCellX - radius - 1;
        int minZ = centerCellZ - radius - 1;

        for (int lz = 0; lz < span; lz++) {
            int gz = minZ + lz;
            int rowOffset = lz * span;
            for (int lx = 0; lx < span; lx++) {
                int gx = minX + lx;
                outGrid[rowOffset + lx] = sampleNormalized(settings, gx, gz, timeSlice) >= threshold;
            }
        }
    }

    /**
     * Incrementally shifts a previously sampled occupancy grid from {@code (prevCenterCellX, prevCenterCellZ)}
     * to {@code (centerCellX, centerCellZ)}, copying the overlapping region into {@code scratchGrid} and
     * only sampling newly uncovered border cells.
     *
     * @return the grid containing the updated occupancy ({@code prevGrid} if unshifted, otherwise {@code scratchGrid}).
     */
    public static boolean[] shiftOccupancyGrid(
            CloudNoiseSettings settings,
            int prevCenterCellX,
            int prevCenterCellZ,
            int centerCellX,
            int centerCellZ,
            int radius,
            double timeSlice,
            boolean[] prevGrid,
            boolean[] scratchGrid
    ) {
        int span = radius * 2 + 3;
        int total = span * span;
        if (prevGrid.length < total || scratchGrid.length < total) {
            throw new IllegalArgumentException(
                    "Occupancy grids too small: prev=" + prevGrid.length + ", scratch=" + scratchGrid.length + ", need=" + total
            );
        }

        int shiftX = centerCellX - prevCenterCellX;
        int shiftZ = centerCellZ - prevCenterCellZ;
        if (shiftX == 0 && shiftZ == 0) {
            return prevGrid;
        }
        if (Math.abs(shiftX) >= span || Math.abs(shiftZ) >= span) {
            fillOccupancyGrid(settings, centerCellX, centerCellZ, radius, timeSlice, scratchGrid);
            return scratchGrid;
        }

        double coverage = settings.coverage();
        if (coverage <= CloudNoiseSettings.MIN_COVERAGE) {
            java.util.Arrays.fill(scratchGrid, 0, total, false);
            return scratchGrid;
        }
        if (coverage >= CloudNoiseSettings.MAX_COVERAGE) {
            java.util.Arrays.fill(scratchGrid, 0, total, true);
            return scratchGrid;
        }

        double threshold = coverageToThreshold(coverage);
        int minX = centerCellX - radius - 1;
        int minZ = centerCellZ - radius - 1;
        int copyStartNew = Math.max(0, -shiftX);
        int copyEndNew = Math.min(span, span - shiftX);
        int copyLen = copyEndNew - copyStartNew;
        int copyStartOld = copyStartNew + shiftX;

        for (int lz = 0; lz < span; lz++) {
            int gz = minZ + lz;
            int rowOffset = lz * span;
            int oldLz = lz + shiftZ;
            if (oldLz < 0 || oldLz >= span) {
                for (int lx = 0; lx < span; lx++) {
                    scratchGrid[rowOffset + lx] = sampleNormalized(settings, minX + lx, gz, timeSlice) >= threshold;
                }
            } else {
                for (int lx = 0; lx < copyStartNew; lx++) {
                    scratchGrid[rowOffset + lx] = sampleNormalized(settings, minX + lx, gz, timeSlice) >= threshold;
                }
                if (copyLen > 0) {
                    System.arraycopy(prevGrid, oldLz * span + copyStartOld, scratchGrid, rowOffset + copyStartNew, copyLen);
                }
                for (int lx = copyEndNew; lx < span; lx++) {
                    scratchGrid[rowOffset + lx] = sampleNormalized(settings, minX + lx, gz, timeSlice) >= threshold;
                }
            }
        }
        return scratchGrid;
    }

    /**
     * Evaluates normalized cloud density in {@code [0.0, 1.0]} for an integer cloud grid cell.
     */
    public static double sampleNormalized(CloudNoiseSettings settings, int cellX, int cellZ, double timeSlice) {
        double invScale = 1.0D / settings.scale();
        double sx = (double) cellX * invScale / settings.stretchX();
        double sz = (double) cellZ * invScale / settings.stretchZ();
        double st = timeSlice;
        long baseSeed = settings.seed();

        double warp = settings.warp();
        if (warp > 1.0E-5D) {
            double warpFreq = 0.55D;
            double wx = perlin3D(sx * warpFreq, st * 0.5D, sz * warpFreq, baseSeed ^ WARP_SEED_X);
            double wz = perlin3D(sx * warpFreq + 19.3D, st * 0.5D, sz * warpFreq - 11.7D, baseSeed ^ WARP_SEED_Z);
            double warpAmp = warp * 1.35D;
            sx += wx * warpAmp;
            sz += wz * warpAmp;
        }

        int octaves = settings.octaves();
        double persistence = settings.persistence();
        double lacunarity = settings.lacunarity();
        CloudNoiseType type = settings.type();

        double sum = 0.0D;
        double amplitude = 1.0D;
        double maxAmplitude = 0.0D;
        double frequency = 1.0D;

        for (int oct = 0; oct < octaves; oct++) {
            long octaveSeed = baseSeed + (long) oct * OCTAVE_SEED_STEP;
            double nx = sx * frequency;
            double nz = sz * frequency;
            double nt = st * frequency;
            double raw = sampleOctaveNormalized(type, nx, nt, nz, octaveSeed);
            sum += raw * amplitude;
            maxAmplitude += amplitude;
            amplitude *= persistence;
            frequency *= lacunarity;
        }

        double value = maxAmplitude > 0.0D ? sum / maxAmplitude : 0.5D;
        return Mth.clamp(value, 0.0D, 1.0D);
    }

    private static final long VANILLA_DETAIL_SEED = 0x4CF5AD432745937FL;

    private static double sampleOctaveNormalized(CloudNoiseType type, double x, double y, double z, long seed) {
        return switch (type) {
            case VANILLA -> {
                double base = perlin3D(x / 1.05D, y, z, seed);
                double wisp = perlin3D(x * 3.1D, y * 2.0D, z * 3.3D, seed ^ VANILLA_DETAIL_SEED);
                double combined = base * 0.68D + wisp * 0.32D;
                yield Mth.clamp(combined * 1.05D + 0.5D, 0.0D, 1.0D);
            }
            case PERLIN -> Mth.clamp(perlin3D(x, y, z, seed) * 0.85D + 0.5D, 0.0D, 1.0D);
            case SIMPLEX -> Mth.clamp(simplex3D(x, y, z, seed) * 0.72D + 0.5D, 0.0D, 1.0D);
            case RIDGED -> {
                double ridge = 1.0D - Math.abs(perlin3D(x, y, z, seed));
                double shaped = ridge * ridge;
                // Remap typical [0.2, 1.0] ridge distribution cleanly across [0, 1]
                yield Mth.clamp((shaped - 0.15D) / 0.85D, 0.0D, 1.0D);
            }
            case BILLOW -> {
                double n = Math.abs(perlin3D(x, y, z, seed));
                yield Mth.clamp(n * 2.5D, 0.0D, 1.0D);
            }
            case CELLULAR -> cellularNormalized(x, y, z, seed);
        };
    }

    private static double perlin3D(double x, double y, double z, long seed) {
        int x0 = fastFloor(x);
        int y0 = fastFloor(y);
        int z0 = fastFloor(z);

        double xf = x - x0;
        double yf = y - y0;
        double zf = z - z0;

        double u = fade(xf);
        double v = fade(yf);
        double w = fade(zf);

        double n000 = gradDot(hash(x0, y0, z0, seed), xf, yf, zf);
        double n100 = gradDot(hash(x0 + 1, y0, z0, seed), xf - 1.0D, yf, zf);
        double n010 = gradDot(hash(x0, y0 + 1, z0, seed), xf, yf - 1.0D, zf);
        double n110 = gradDot(hash(x0 + 1, y0 + 1, z0, seed), xf - 1.0D, yf - 1.0D, zf);
        double n001 = gradDot(hash(x0, y0, z0 + 1, seed), xf, yf, zf - 1.0D);
        double n101 = gradDot(hash(x0 + 1, y0, z0 + 1, seed), xf - 1.0D, yf, zf - 1.0D);
        double n011 = gradDot(hash(x0, y0 + 1, z0 + 1, seed), xf, yf - 1.0D, zf - 1.0D);
        double n111 = gradDot(hash(x0 + 1, y0 + 1, z0 + 1, seed), xf - 1.0D, yf - 1.0D, zf - 1.0D);

        double nx00 = lerp(u, n000, n100);
        double nx10 = lerp(u, n010, n110);
        double nx01 = lerp(u, n001, n101);
        double nx11 = lerp(u, n011, n111);

        double nxy0 = lerp(v, nx00, nx10);
        double nxy1 = lerp(v, nx01, nx11);

        return lerp(w, nxy0, nxy1);
    }

    private static double simplex3D(double x, double y, double z, long seed) {
        double s = (x + y + z) * F3;
        int i = fastFloor(x + s);
        int j = fastFloor(y + s);
        int k = fastFloor(z + s);

        double t = (double) (i + j + k) * G3;
        double x0 = x - ((double) i - t);
        double y0 = y - ((double) j - t);
        double z0 = z - ((double) k - t);

        int i1, j1, k1;
        int i2, j2, k2;
        if (x0 >= y0) {
            if (y0 >= z0) {
                i1 = 1; j1 = 0; k1 = 0; i2 = 1; j2 = 1; k2 = 0;
            } else if (x0 >= z0) {
                i1 = 1; j1 = 0; k1 = 0; i2 = 1; j2 = 0; k2 = 1;
            } else {
                i1 = 0; j1 = 0; k1 = 1; i2 = 1; j2 = 0; k2 = 1;
            }
        } else {
            if (y0 < z0) {
                i1 = 0; j1 = 0; k1 = 1; i2 = 0; j2 = 1; k2 = 1;
            } else if (x0 < z0) {
                i1 = 0; j1 = 1; k1 = 0; i2 = 0; j2 = 1; k2 = 1;
            } else {
                i1 = 0; j1 = 1; k1 = 0; i2 = 1; j2 = 1; k2 = 0;
            }
        }

        double x1 = x0 - i1 + G3;
        double y1 = y0 - j1 + G3;
        double z1 = z0 - k1 + G3;
        double x2 = x0 - i2 + 2.0D * G3;
        double y2 = y0 - j2 + 2.0D * G3;
        double z2 = z0 - k2 + 2.0D * G3;
        double x3 = x0 - 1.0D + 3.0D * G3;
        double y3 = y0 - 1.0D + 3.0D * G3;
        double z3 = z0 - 1.0D + 3.0D * G3;

        double n0 = simplexCorner(i, j, k, x0, y0, z0, seed);
        double n1 = simplexCorner(i + i1, j + j1, k + k1, x1, y1, z1, seed);
        double n2 = simplexCorner(i + i2, j + j2, k + k2, x2, y2, z2, seed);
        double n3 = simplexCorner(i + 1, j + 1, k + 1, x3, y3, z3, seed);

        return 32.0D * (n0 + n1 + n2 + n3);
    }

    private static double simplexCorner(int gi, int gj, int gk, double x, double y, double z, long seed) {
        double t = 0.6D - x * x - y * y - z * z;
        if (t <= 0.0D) {
            return 0.0D;
        }
        t *= t;
        return t * t * gradDot(hash(gi, gj, gk, seed), x, y, z);
    }

    private static double cellularNormalized(double x, double y, double z, long seed) {
        int ix = fastFloor(x);
        int iz = fastFloor(z);
        boolean use3D = Math.abs(y) > 1.0E-9D;
        int iy = use3D ? fastFloor(y) : 0;
        int minDy = use3D ? -1 : 0;
        int maxDy = use3D ? 1 : 0;

        double minDistSq = Double.POSITIVE_INFINITY;
        for (int dz = -1; dz <= 1; dz++) {
            int cz = iz + dz;
            for (int dy = minDy; dy <= maxDy; dy++) {
                int cy = iy + dy;
                for (int dx = -1; dx <= 1; dx++) {
                    int cx = ix + dx;
                    long h = hash64(cx, cy, cz, seed);
                    double px = (double) cx + hashToUnit(h);
                    double py = use3D ? (double) cy + hashToUnit(h >>> 21) : 0.0D;
                    double pz = (double) cz + hashToUnit(h >>> 42);

                    double ddx = px - x;
                    double ddy = py - y;
                    double ddz = pz - z;
                    double distSq = ddx * ddx + ddy * ddy + ddz * ddz;
                    if (distSq < minDistSq) {
                        minDistSq = distSq;
                    }
                }
            }
        }

        double dist = Math.sqrt(minDistSq);
        // Invert F1 so cell centers become puffy clouds; normalize smoothly over [0, 1]
        return Mth.clamp(1.0D - dist * 0.95D, 0.0D, 1.0D);
    }

    private static double fade(double t) {
        return t * t * t * (t * (t * 6.0D - 15.0D) + 10.0D);
    }

    private static double lerp(double t, double a, double b) {
        return a + t * (b - a);
    }

    private static int fastFloor(double v) {
        int i = (int) v;
        return v < (double) i ? i - 1 : i;
    }

    private static double gradDot(int hashIndex, double x, double y, double z) {
        int[] g = GRAD3[hashIndex];
        return (double) g[0] * x + (double) g[1] * y + (double) g[2] * z;
    }

    private static int hash(int x, int y, int z, long seed) {
        return (int) hash64(x, y, z, seed) & 15;
    }

    private static long hash64(int x, int y, int z, long seed) {
        long h = seed;
        h ^= (long) x * 0x9E3779B97F4A7C15L;
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h ^= (long) y * 0x94D049BB133111EBL;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        h ^= (long) z * 0x517CC1B727220A95L;
        return h ^ (h >>> 31);
    }

    private static double hashToUnit(long bits) {
        return (double) (bits & 0x1FFFFFL) / (double) 0x200000L;
    }
}
