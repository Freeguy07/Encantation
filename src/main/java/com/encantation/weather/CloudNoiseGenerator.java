package com.encantation.weather;

import net.minecraft.util.Mth;

/**
 * Allocation-free 3D procedural noise generator for blocky cloud grids.
 * Supports two purpose-built cloud formations:
 * <ul>
 *     <li>{@link CloudNoiseType#VANILLA}: axis-aligned square/rectangular Chebyshev cells + sharp linear
 *         lattice value noise + edgy high-frequency fringe noise for classic Minecraft cloud silhouettes.</li>
 *     <li>{@link CloudNoiseType#REALISTIC}: macro-scaled circular quartic domes (smooth L2 union)
 *         modulated by broad 3D Simplex envelopes for big, smooth, rounded cumulus clouds.</li>
 * </ul>
 */
public final class CloudNoiseGenerator {
    private static final double F3 = 1.0D / 3.0D;
    private static final double G3 = 1.0D / 6.0D;

    private static final long WARP_SEED_X = 0x517CC1B727220A95L;
    private static final long WARP_SEED_Z = 0x9E3779B97F4A7C15L;
    private static final long OCTAVE_SEED_STEP = 0x94D049BB133111EBL;

    private static final long VANILLA_BLOCK_SEED = 0x6A09E667F3BCC909L;
    private static final long VANILLA_EDGE_SEED = 0x4CF5AD432745937FL;

    private static final long REALISTIC_WARP_X = 0xBB67AE8584CAA73BL;
    private static final long REALISTIC_WARP_Z = 0x3C6EF372FE94F82BL;
    private static final long REALISTIC_BILLOW_SEED = 0xA54FF53A5F1D36F1L;
    private static final long REALISTIC_PUFF_SEED = 0x510E527FADE682D1L;
    private static final double REALISTIC_MACRO_FREQ = 0.56D;
    private static final double REALISTIC_CURL_AMP = 0.10D;
    private static final double REALISTIC_DOME_3D_SCALE = 1.30D;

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
     * so {@code 0.25} is light/vanilla clear sky, {@code 0.5} is balanced cloudy/rain, {@code 1.0} is
     * heavy ~85–95% overcast, and {@code 2.0} is 100% solid.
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
        CloudNoiseType type = settings.type();
        long baseSeed = settings.seed();
        double invScale = 1.0D / settings.scale();
        double invScaleX = invScale / settings.stretchX();
        double invScaleZ = invScale / settings.stretchZ();
        double warp = settings.warp();
        int octaves = settings.octaves();
        double persistence = settings.persistence();
        double lacunarity = settings.lacunarity();
        double contrast = type == CloudNoiseType.REALISTIC ? 1.42D : 1.50D;

        for (int lz = 0; lz < span; lz++) {
            int gz = minZ + lz;
            int rowOffset = lz * span;
            double baseSz = (double) gz * invScaleZ;
            for (int lx = 0; lx < span; lx++) {
                double baseSx = (double) (minX + lx) * invScaleX;
                outGrid[rowOffset + lx] = sampleNormalizedPrepared(
                        type, baseSeed, baseSx, baseSz, timeSlice, warp, octaves, persistence, lacunarity, contrast
                ) >= threshold;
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

        CloudNoiseType type = settings.type();
        long baseSeed = settings.seed();
        double invScale = 1.0D / settings.scale();
        double invScaleX = invScale / settings.stretchX();
        double invScaleZ = invScale / settings.stretchZ();
        double warp = settings.warp();
        int octaves = settings.octaves();
        double persistence = settings.persistence();
        double lacunarity = settings.lacunarity();
        double contrast = type == CloudNoiseType.REALISTIC ? 1.42D : 1.50D;

        for (int lz = 0; lz < span; lz++) {
            int gz = minZ + lz;
            int rowOffset = lz * span;
            int oldLz = lz + shiftZ;
            double baseSz = (double) gz * invScaleZ;
            if (oldLz < 0 || oldLz >= span) {
                for (int lx = 0; lx < span; lx++) {
                    scratchGrid[rowOffset + lx] = sampleNormalizedPrepared(
                            type, baseSeed, (double) (minX + lx) * invScaleX, baseSz, timeSlice,
                            warp, octaves, persistence, lacunarity, contrast
                    ) >= threshold;
                }
            } else {
                for (int lx = 0; lx < copyStartNew; lx++) {
                    scratchGrid[rowOffset + lx] = sampleNormalizedPrepared(
                            type, baseSeed, (double) (minX + lx) * invScaleX, baseSz, timeSlice,
                            warp, octaves, persistence, lacunarity, contrast
                    ) >= threshold;
                }
                if (copyLen > 0) {
                    System.arraycopy(prevGrid, oldLz * span + copyStartOld, scratchGrid, rowOffset + copyStartNew, copyLen);
                }
                for (int lx = copyEndNew; lx < span; lx++) {
                    scratchGrid[rowOffset + lx] = sampleNormalizedPrepared(
                            type, baseSeed, (double) (minX + lx) * invScaleX, baseSz, timeSlice,
                            warp, octaves, persistence, lacunarity, contrast
                    ) >= threshold;
                }
            }
        }
        return scratchGrid;
    }

    /**
     * Evaluates normalized cloud density in {@code [0.0, 1.0]} for an integer cloud grid cell.
     */
    public static double sampleNormalized(CloudNoiseSettings settings, int cellX, int cellZ, double timeSlice) {
        CloudNoiseType type = settings.type();
        double invScale = 1.0D / settings.scale();
        double sx = (double) cellX * invScale / settings.stretchX();
        double sz = (double) cellZ * invScale / settings.stretchZ();
        double contrast = type == CloudNoiseType.REALISTIC ? 1.42D : 1.50D;
        return sampleNormalizedPrepared(
                type,
                settings.seed(),
                sx,
                sz,
                timeSlice,
                settings.warp(),
                settings.octaves(),
                settings.persistence(),
                settings.lacunarity(),
                contrast
        );
    }

    private static double sampleNormalizedPrepared(
            CloudNoiseType type,
            long baseSeed,
            double sx,
            double sz,
            double st,
            double warp,
            int octaves,
            double persistence,
            double lacunarity,
            double contrast
    ) {
        if (type == CloudNoiseType.REALISTIC) {
            // Broaden macro footprint with subtle organic curl so circular domes stay round, not ribbon-sheared
            sx *= REALISTIC_MACRO_FREQ;
            sz *= REALISTIC_MACRO_FREQ;
            double curlFreq = 0.45D;
            double curlX = simplex3D(sx * curlFreq, st * 0.35D, sz * curlFreq, baseSeed ^ REALISTIC_WARP_X);
            double curlZ = simplex3D(sx * curlFreq + 17.3D, st * 0.35D, sz * curlFreq - 23.1D, baseSeed ^ REALISTIC_WARP_Z);
            sx += curlX * REALISTIC_CURL_AMP;
            sz += curlZ * REALISTIC_CURL_AMP;
        }

        if (warp > 1.0E-5D) {
            double warpFreq = 0.55D;
            double wx = simplex3D(sx * warpFreq, st * 0.5D, sz * warpFreq, baseSeed ^ WARP_SEED_X);
            double wz = simplex3D(sx * warpFreq + 19.3D, st * 0.5D, sz * warpFreq - 11.7D, baseSeed ^ WARP_SEED_Z);
            double warpAmp = warp * 1.25D;
            sx += wx * warpAmp;
            sz += wz * warpAmp;
        }

        double sum = 0.0D;
        double amplitude = 1.0D;
        double maxAmplitude = 0.0D;
        double frequency = 1.0D;

        for (int oct = 0; oct < octaves; oct++) {
            long octaveSeed = baseSeed + (long) oct * OCTAVE_SEED_STEP;
            double nx = sx * frequency;
            double nz = sz * frequency;
            double nt = st * frequency;
            double raw = type == CloudNoiseType.VANILLA
                    ? sampleVanillaOctave(nx, nt, nz, octaveSeed)
                    : sampleRealisticOctave(nx, nt, nz, octaveSeed);
            sum += raw * amplitude;
            maxAmplitude += amplitude;
            amplitude *= persistence;
            frequency *= lacunarity;
        }

        double avg = sum / maxAmplitude;
        // Restore contrast after multi-octave averaging so weather coverages span [0, 1] evenly
        return Mth.clamp((avg - 0.5D) * contrast + 0.5D, 0.0D, 1.0D);
    }

    /**
     * Vanilla-like square, edgy, and noisy cloud octave:
     * combines axis-aligned Chebyshev (L-infinity) rectangular cells with sharp linear lattice
     * value noise and crisp high-frequency fringe grit.
     */
    private static double sampleVanillaOctave(double x, double y, double z, long seed) {
        double rect = rectangularChebyshevNormalized(x, y, z, seed);
        double blocky = linearValue3D(x * 1.35D, y, z * 1.35D, seed ^ VANILLA_BLOCK_SEED);
        double edgy = linearValue3D(x * 2.90D, y * 1.8D, z * 2.90D, seed ^ VANILLA_EDGE_SEED);

        double blockyShaped = Mth.clamp((blocky - 0.5D) * 1.55D + 0.5D, 0.0D, 1.0D);
        double edgyShaped = Mth.clamp((edgy - 0.5D) * 1.50D + 0.5D, 0.0D, 1.0D);

        return rect * 0.54D + blockyShaped * 0.28D + edgyShaped * 0.18D;
    }

    /**
     * Realistic, smooth, and circular cloud octave:
     * drives silhouettes primarily with L2-blended circular quartic domes (76%) and modulates regional
     * cloud clustering with a broad, low-frequency 3D Simplex envelope (24%) so clouds form big,
     * naturally spaced circular cumulus pillows and scalloped banks.
     */
    private static double sampleRealisticOctave(double x, double y, double z, long seed) {
        double domes = circularDomesNormalized(x, y, z, seed ^ REALISTIC_BILLOW_SEED);
        double macroSimplex = Mth.clamp(simplex3D(x * 0.70D, y * 0.70D, z * 0.70D, seed) * 0.78D + 0.5D, 0.0D, 1.0D);
        return domes * 0.76D + macroSimplex * 0.24D;
    }

    /**
     * Axis-aligned rectangular Chebyshev (L-infinity) cellular field: isolines are exact horizontal
     * and vertical rectangles with deterministic per-cell aspect ratios, yielding crisp boxy cloud slabs.
     */
    private static double rectangularChebyshevNormalized(double x, double y, double z, long seed) {
        int ix = fastFloor(x);
        int iz = fastFloor(z);
        boolean use3D = Math.abs(y) > 1.0E-9D;
        int iy = use3D ? fastFloor(y) : 0;
        int minDy = use3D ? -1 : 0;
        int maxDy = use3D ? 1 : 0;

        double minMetric = Double.POSITIVE_INFINITY;
        for (int dz = -1; dz <= 1; dz++) {
            int cz = iz + dz;
            for (int dy = minDy; dy <= maxDy; dy++) {
                int cy = iy + dy;
                for (int dx = -1; dx <= 1; dx++) {
                    int cx = ix + dx;
                    long h = hash64(cx, cy, cz, seed);
                    double px = (double) cx + 0.15D + 0.70D * hashToUnit(h);
                    double pz = (double) cz + 0.15D + 0.70D * hashToUnit(h >>> 21);

                    // Deterministic per-cell rectangular aspect ratio (wide E-W or wide N-S)
                    double aspect = 0.76D + 0.48D * hashToUnit(h >>> 42);
                    boolean flipAspect = ((h >>> 63) & 1L) != 0L;
                    double ax = flipAspect ? (1.0D / aspect) : aspect;
                    double az = flipAspect ? aspect : (1.0D / aspect);

                    double dCheb = Math.max(Math.abs(px - x) * ax, Math.abs(pz - z) * az);
                    double metric;
                    if (use3D) {
                        double py = (double) cy + 0.15D + 0.70D * hashToUnit(hash64(cx, cy, cz, seed ^ VANILLA_EDGE_SEED));
                        double ddy = py - y;
                        metric = dCheb * dCheb + ddy * ddy;
                    } else {
                        metric = dCheb;
                    }

                    if (metric < minMetric) {
                        minMetric = metric;
                    }
                }
            }
        }

        double minDist = use3D ? Math.sqrt(minMetric) : minMetric;
        // Map typical Chebyshev F1 range (~0.0 to ~0.85) evenly around 0.5
        return Mth.clamp(1.0D - minDist * 1.18D, 0.0D, 1.0D);
    }

    /**
     * Smooth C1-continuous circular dome field (L2 union of quartic radial puffs):
     * isolated clouds form exact circles with varied radii and peak heights, while overlapping puffs
     * coalesce into scalloped, rounded cumulus banks without sharp Voronoi creases or blobby inflation.
     */
    private static double circularDomesNormalized(double x, double y, double z, long seed) {
        int ix = fastFloor(x);
        int iz = fastFloor(z);
        boolean use3D = Math.abs(y) > 1.0E-9D;
        int iy = use3D ? fastFloor(y) : 0;
        int minDy = use3D ? -1 : 0;
        int maxDy = use3D ? 1 : 0;

        double sumSq = 0.0D;
        for (int dz = -1; dz <= 1; dz++) {
            int cz = iz + dz;
            for (int dy = minDy; dy <= maxDy; dy++) {
                int cy = iy + dy;
                for (int dx = -1; dx <= 1; dx++) {
                    int cx = ix + dx;
                    long h = hash64(cx, cy, cz, seed);
                    long h2 = hash64(cx, cy, cz, seed ^ REALISTIC_PUFF_SEED);

                    // Keep centers within [0.20, 0.80] so every dome with radius <= 1.20 stays inside 3x3
                    double px = (double) cx + 0.20D + 0.60D * hashToUnit(h);
                    double pz = (double) cz + 0.20D + 0.60D * hashToUnit(h >>> 21);
                    double py = use3D ? ((double) cy + 0.20D + 0.60D * hashToUnit(h >>> 42)) : 0.0D;

                    double radius = 0.82D + 0.38D * hashToUnit(h2);
                    double radiusSq = radius * radius;
                    double ddx = px - x;
                    double ddy = py - y;
                    double ddz = pz - z;
                    double distSq = ddx * ddx + ddy * ddy + ddz * ddz;
                    if (distSq < radiusSq) {
                        double height = 0.35D + 0.65D * hashToUnit(h2 >>> 21);
                        double falloff = 1.0D - distSq / radiusSq;
                        double puff = height * falloff * falloff;
                        sumSq += puff * puff;
                    }
                }
            }
        }

        double adjustedSumSq = use3D ? (sumSq * REALISTIC_DOME_3D_SCALE) : sumSq;
        double dome = Math.sqrt(adjustedSumSq);
        return Mth.clamp((dome - 0.08D) / 0.88D, 0.0D, 1.0D);
    }

    /**
     * Sharp trilinear lattice value noise (linear interpolation without smoothstep rounding)
     * that preserves crisp axis-aligned edges and rectilinear terraces.
     */
    private static double linearValue3D(double x, double y, double z, long seed) {
        int x0 = fastFloor(x);
        int y0 = fastFloor(y);
        int z0 = fastFloor(z);

        double xf = x - x0;
        double yf = y - y0;
        double zf = z - z0;

        double v000 = hashToUnit(hash64(x0, y0, z0, seed));
        double v100 = hashToUnit(hash64(x0 + 1, y0, z0, seed));
        double v001 = hashToUnit(hash64(x0, y0, z0 + 1, seed));
        double v101 = hashToUnit(hash64(x0 + 1, y0, z0 + 1, seed));

        double nx00 = Mth.lerp(xf, v000, v100);
        double nx01 = Mth.lerp(xf, v001, v101);
        double nxy0 = Mth.lerp(zf, nx00, nx01);

        if (Math.abs(yf) <= 1.0E-9D) {
            return nxy0;
        }

        double v010 = hashToUnit(hash64(x0, y0 + 1, z0, seed));
        double v110 = hashToUnit(hash64(x0 + 1, y0 + 1, z0, seed));
        double v011 = hashToUnit(hash64(x0, y0 + 1, z0 + 1, seed));
        double v111 = hashToUnit(hash64(x0 + 1, y0 + 1, z0 + 1, seed));

        double nx10 = Mth.lerp(xf, v010, v110);
        double nx11 = Mth.lerp(xf, v011, v111);
        double nxy1 = Mth.lerp(zf, nx10, nx11);

        return Mth.lerp(yf, nxy0, nxy1);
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
