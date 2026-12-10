package com.encantation.client.render;

import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Pure spherical astronomy and star visual-mapping helpers for rendering the real-world
 * celestial sphere (J2000 equatorial coordinates) in Minecraft's world space
 * ({@code +X} East, {@code +Y} Up/Zenith, {@code -Z} North, {@code +Z} South).
 */
public final class CelestialSphereMath {
    public static final float STAR_SPHERE_RADIUS = 100.0F;
    public static final double TICKS_PER_DAY = 24000.0D;
    public static final double SIDEREAL_DAYS_PER_SOLAR_DAY = 366.2422D / 365.2422D;
    /**
     * Greenwich Mean Sidereal Time at Day 0 Noon ({@code dayTime = 6000}).
     * Setting this to 270° (18h, Winter Solstice) places Orion, Sirius, Taurus, and the
     * winter Milky Way prominently across the meridian on the very first midnight at longitude 0°.
     */
    public static final double BASE_GMST_AT_DAY0_NOON_DEG = 270.0D;

    public static final int CUBE_FACE_COUNT = 6;
    public static final int PATCHES_PER_FACE = 16;
    public static final int TOTAL_PATCH_COUNT = CUBE_FACE_COUNT * PATCHES_PER_FACE;
    public static final int SPATIAL_BUCKET_COUNT = CUBE_FACE_COUNT * 256;
    /**
     * Maximum apparent visual magnitude {@code V} rendered on both the Overworld and End celestial domes.
     * Drops the dimmest, tiniest ~68% of the BSC5 catalog ({@code V > 5.5}) to reduce night-sky noise
     * while keeping all constellations and End Flash candidates intact.
     */
    public static final float MAX_RENDERED_STAR_MAGNITUDE = 5.5F;
    /**
     * Global star visibility multiplier applied uniformly to both the Overworld and End celestial domes
     * so remaining stars appear slightly dimmer without altering intrinsic Blood Moon landmark thresholds.
     */
    public static final float STAR_BRIGHTNESS_SCALE = 0.78F;
    /**
     * Distance at which vanilla {@code LevelRenderer.renderSky} draws the Moon quad ({@code y = -100}).
     */
    public static final float MOON_QUAD_DISTANCE = 100.0F;
    /**
     * Fraction of the Moon quad half-size occupied by the solid 8x8 Moon body inside each 32x32 tile
     * of {@code moon_phases.png} (pixels {@code [12..19]} out of {@code [0..31]} = {@code 8 / 32 = 0.25}),
     * keeping the outer radial glow halo open to surrounding stars.
     */
    public static final float MOON_OPAQUE_BODY_RATIO = 0.25F;
    /**
     * Radial scale applied to the depth-only Moon occluder so it sits strictly in front of the
     * radius-100 star sphere ({@code y = -90}) while preserving identical screen-space projection.
     */
    public static final float MOON_OCCLUDER_DEPTH_SCALE = 0.90F;
    private static final float INV_TWO_PI = (float) (1.0D / (Math.PI * 2.0D));

    private CelestialSphereMath() {
    }

    /**
     * Converts J2000 equatorial coordinates ({@code raDeg} in degrees, {@code decDeg} in degrees)
     * into a unit vector in the right-handed equatorial frame ({@code +x} Vernal Equinox,
     * {@code +y} RA 6h, {@code +z} North Celestial Pole).
     */
    public static Vector3f equatorialToUnitVector(double raDeg, double decDeg) {
        return equatorialToUnitVector(raDeg, decDeg, new Vector3f());
    }

    /**
     * Allocation-free overload writing the J2000 equatorial unit vector into {@code out}.
     */
    public static Vector3f equatorialToUnitVector(double raDeg, double decDeg, Vector3f out) {
        double raRad = Math.toRadians(raDeg);
        double decRad = Math.toRadians(decDeg);
        double cosDec = Math.cos(decRad);
        return out.set(
                (float) (cosDec * Math.cos(raRad)),
                (float) (cosDec * Math.sin(raRad)),
                (float) Math.sin(decRad)
        );
    }

    /**
     * Computes a compact spatial sort key in {@code [0, SPATIAL_BUCKET_COUNT - 1]} from a unit
     * equatorial direction using cube-map face selection and a 4x4-bit Morton (Z-order) curve.
     * Bits {@code [8..10]} identify the cube face {@code [0..5]}, bits {@code [4..7]} identify
     * the coarse 4x4 patch {@code [0..15]} within that face, and bits {@code [0..3]} order sub-cells.
     */
    public static int spatialSortKey(float ux, float uy, float uz) {
        float ax = Math.abs(ux);
        float ay = Math.abs(uy);
        float az = Math.abs(uz);

        int face;
        float u;
        float v;
        if (ax >= ay && ax >= az) {
            float inv = ax > 1.0E-6F ? 1.0F / ax : 0.0F;
            if (ux >= 0.0F) {
                face = 0;
                u = -uz * inv;
                v = uy * inv;
            } else {
                face = 1;
                u = uz * inv;
                v = uy * inv;
            }
        } else if (ay >= az) {
            float inv = ay > 1.0E-6F ? 1.0F / ay : 0.0F;
            if (uy >= 0.0F) {
                face = 2;
                u = ux * inv;
                v = -uz * inv;
            } else {
                face = 3;
                u = ux * inv;
                v = uz * inv;
            }
        } else {
            float inv = az > 1.0E-6F ? 1.0F / az : 0.0F;
            if (uz >= 0.0F) {
                face = 4;
                u = ux * inv;
                v = uy * inv;
            } else {
                face = 5;
                u = -ux * inv;
                v = uy * inv;
            }
        }

        int qU = Mth.clamp((int) ((u * 0.5F + 0.5F) * 16.0F), 0, 15);
        int qV = Mth.clamp((int) ((v * 0.5F + 0.5F) * 16.0F), 0, 15);
        int morton = spread4(qU) | (spread4(qV) << 1);
        return (face << 8) | morton;
    }

    /**
     * Returns the cube-map face index in {@code [0..5]} for a unit equatorial direction,
     * matching {@code spatialSortKey(ux, uy, uz) >>> 8}.
     */
    public static int cubeFaceOf(float ux, float uy, float uz) {
        float ax = Math.abs(ux);
        float ay = Math.abs(uy);
        float az = Math.abs(uz);
        if (ax >= ay && ax >= az) {
            return ux >= 0.0F ? 0 : 1;
        }
        if (ay >= az) {
            return uy >= 0.0F ? 2 : 3;
        }
        return uz >= 0.0F ? 4 : 5;
    }

    /**
     * Finds all catalog star indices with {@code magnitude <= maxMagnitude} that have no other
     * catalog star within the angular separation threshold {@code dot(u_i, u_j) > isolationCos},
     * using an O(N) uniform 3D spatial voxel grid that accurately checks across cube-face seams.
     */
    public static int[] findIsolatedBrightStarIndices(
            float[] unitCoords,
            float[] magnitudes,
            int starCount,
            float maxMagnitude,
            float isolationCos
    ) {
        if (unitCoords == null || magnitudes == null || starCount <= 0) {
            return new int[0];
        }
        int count = Math.min(starCount, Math.min(magnitudes.length, unitCoords.length / 3));
        if (count <= 0) {
            return new int[0];
        }

        final int gridDim = 32;
        final int gridMask = gridDim - 1;
        final int gridTotal = gridDim * gridDim * gridDim;
        final float cellWidth = 2.0F / gridDim;
        final float clampedCos = Mth.clamp(isolationCos, -1.0F, 1.0F);
        final float maxChord = (float) Math.sqrt(Math.max(0.0D, 2.0D * (1.0D - (double) clampedCos)));
        final int searchRadius = Math.min(gridDim - 1, Math.max(1, (int) Math.ceil(maxChord / cellWidth)));

        int[] cellHead = new int[gridTotal];
        java.util.Arrays.fill(cellHead, -1);
        int[] starNext = new int[count];

        for (int i = 0; i < count; i++) {
            int base = i * 3;
            int gx = voxelCoord(unitCoords[base], gridDim, gridMask);
            int gy = voxelCoord(unitCoords[base + 1], gridDim, gridMask);
            int gz = voxelCoord(unitCoords[base + 2], gridDim, gridMask);
            int cell = (gx << 10) | (gy << 5) | gz;
            starNext[i] = cellHead[cell];
            cellHead[cell] = i;
        }

        int[] tempCandidates = new int[count];
        int candidateCount = 0;

        for (int i = 0; i < count; i++) {
            if (magnitudes[i] > maxMagnitude) {
                continue;
            }
            int base = i * 3;
            float ux = unitCoords[base];
            float uy = unitCoords[base + 1];
            float uz = unitCoords[base + 2];

            int gx = voxelCoord(ux, gridDim, gridMask);
            int gy = voxelCoord(uy, gridDim, gridMask);
            int gz = voxelCoord(uz, gridDim, gridMask);

            int minX = Math.max(0, gx - searchRadius);
            int maxX = Math.min(gridMask, gx + searchRadius);
            int minY = Math.max(0, gy - searchRadius);
            int maxY = Math.min(gridMask, gy + searchRadius);
            int minZ = Math.max(0, gz - searchRadius);
            int maxZ = Math.min(gridMask, gz + searchRadius);

            boolean isolated = true;
            outer:
            for (int x = minX; x <= maxX; x++) {
                int xShift = x << 10;
                for (int y = minY; y <= maxY; y++) {
                    int xyShift = xShift | (y << 5);
                    for (int z = minZ; z <= maxZ; z++) {
                        for (int other = cellHead[xyShift | z]; other != -1; other = starNext[other]) {
                            if (other == i) {
                                continue;
                            }
                            int otherBase = other * 3;
                            float dot = ux * unitCoords[otherBase]
                                    + uy * unitCoords[otherBase + 1]
                                    + uz * unitCoords[otherBase + 2];
                            if (dot > clampedCos) {
                                isolated = false;
                                break outer;
                            }
                        }
                    }
                }
            }
            if (isolated) {
                tempCandidates[candidateCount++] = i;
            }
        }

        return java.util.Arrays.copyOf(tempCandidates, candidateCount);
    }

    private static int voxelCoord(float unitComponent, int gridDim, int maxIndex) {
        int coord = (int) ((unitComponent * 0.5F + 0.5F) * gridDim);
        if (coord < 0) {
            return 0;
        }
        return Math.min(coord, maxIndex);
    }

    /**
     * Extracts the 4 normalized frustum side planes (Left, Right, Bottom, Top) from a combined
     * {@code projection * modelView} matrix into {@code outPlanes16} (4 floats {@code (a, b, c, d)} per plane).
     * Omitting the near/far planes keeps culling immune to low render distance far-clipping and reverse-Z mods,
     * while still rejecting both off-screen and behind-camera spheres on the celestial sphere.
     */
    public static void extractFrustumSidePlanes(Matrix4f clipMatrix, float[] outPlanes16) {
        // Left:   row3 + row0 >= 0
        setNormalizedPlane(outPlanes16, 0,
                clipMatrix.m03() + clipMatrix.m00(),
                clipMatrix.m13() + clipMatrix.m10(),
                clipMatrix.m23() + clipMatrix.m20(),
                clipMatrix.m33() + clipMatrix.m30());
        // Right:  row3 - row0 >= 0
        setNormalizedPlane(outPlanes16, 4,
                clipMatrix.m03() - clipMatrix.m00(),
                clipMatrix.m13() - clipMatrix.m10(),
                clipMatrix.m23() - clipMatrix.m20(),
                clipMatrix.m33() - clipMatrix.m30());
        // Bottom: row3 + row1 >= 0
        setNormalizedPlane(outPlanes16, 8,
                clipMatrix.m03() + clipMatrix.m01(),
                clipMatrix.m13() + clipMatrix.m11(),
                clipMatrix.m23() + clipMatrix.m21(),
                clipMatrix.m33() + clipMatrix.m31());
        // Top:    row3 - row1 >= 0
        setNormalizedPlane(outPlanes16, 12,
                clipMatrix.m03() - clipMatrix.m01(),
                clipMatrix.m13() - clipMatrix.m11(),
                clipMatrix.m23() - clipMatrix.m21(),
                clipMatrix.m33() - clipMatrix.m31());
    }

    /**
     * Tests whether a bounding sphere {@code (cx, cy, cz, radius)} intersects or lies inside
     * the 4 frustum side planes extracted by {@link #extractFrustumSidePlanes}.
     */
    public static boolean isSphereInFrustumSidePlanes(
            float[] planes16,
            float cx,
            float cy,
            float cz,
            float radius
    ) {
        float negR = -radius;
        for (int i = 0; i < 16; i += 4) {
            float dist = planes16[i] * cx + planes16[i + 1] * cy + planes16[i + 2] * cz + planes16[i + 3];
            if (dist < negR) {
                return false;
            }
        }
        return true;
    }

    private static void setNormalizedPlane(float[] out, int offset, float a, float b, float c, float d) {
        float lenSq = a * a + b * b + c * c;
        if (lenSq > 1.0E-12F) {
            float invLen = (float) (1.0D / Math.sqrt(lenSq));
            out[offset] = a * invLen;
            out[offset + 1] = b * invLen;
            out[offset + 2] = c * invLen;
            out[offset + 3] = d * invLen;
        } else {
            out[offset] = 0.0F;
            out[offset + 1] = 0.0F;
            out[offset + 2] = 0.0F;
            out[offset + 3] = 1.0F;
        }
    }

    /**
     * Builds an orthonormal pair of tangent axes {@code (outRight, outUp)} rotated by {@code rollRadians}
     * around the outward unit direction {@code (ux, uy, uz)} such that {@code outRight × outUp = -unitDir}
     * (inward-facing CCW quad normal toward the observer at the origin).
     */
    public static void buildStarTangentAxes(
            float ux,
            float uy,
            float uz,
            float rollRadians,
            Vector3f outRight,
            Vector3f outUp
    ) {
        // Choose a non-collinear reference vector: (0,0,1) away from the poles, (1,0,0) near the poles.
        float rx;
        float ry;
        float rz;
        if (Math.abs(uz) < 0.99F) {
            // (0, 0, 1) x (ux, uy, uz) = (-uy, ux, 0)
            rx = -uy;
            ry = ux;
            rz = 0.0F;
        } else {
            // (1, 0, 0) x (ux, uy, uz) = (0, -uz, uy)
            rx = 0.0F;
            ry = -uz;
            rz = uy;
        }
        float invRLen = (float) (1.0D / Math.sqrt((double) rx * rx + (double) ry * ry + (double) rz * rz));
        rx *= invRLen;
        ry *= invRLen;
        rz *= invRLen;

        // baseUp = baseRight x unitDir, guaranteeing baseRight x baseUp = -unitDir
        float upX = ry * uz - rz * uy;
        float upY = rz * ux - rx * uz;
        float upZ = rx * uy - ry * ux;

        float cosR = (float) Math.cos(rollRadians);
        float sinR = (float) Math.sin(rollRadians);
        outRight.set(
                cosR * rx + sinR * upX,
                cosR * ry + sinR * upY,
                cosR * rz + sinR * upZ
        );
        outUp.set(
                -sinR * rx + cosR * upX,
                -sinR * ry + cosR * upY,
                -sinR * rz + cosR * upZ
        );
    }

    private static final long TICKS_PER_DAY_LONG = 24000L;
    private static final double SIDEREAL_DRIFT_DEG_PER_SOLAR_DAY = 360.0D / 365.2422D;

    /**
     * Computes Local Sidereal Time in radians in {@code [0, 2π)} from Minecraft world day time
     * and observer longitude ({@code +East}, {@code -West} in degrees).
     */
    public static double localSiderealTimeRadians(long dayTime, float partialTick, double longitudeDeg) {
        return localSiderealTimeRadians(dayTime, (double) partialTick, longitudeDeg);
    }

    /**
     * Precision-safe overload computing Local Sidereal Time in radians in {@code [0, 2π)} from
     * continuous {@code (wholeTicks, fracTicks)} without large-world floating-point drift.
     */
    public static double localSiderealTimeRadians(long wholeTicks, double fracTicks, double longitudeDeg) {
        double cleanFrac = Double.isFinite(fracTicks) ? fracTicks : 0.0D;
        long carry = (long) Math.floor(cleanFrac);
        double rem = cleanFrac - carry;
        long totalWhole = wholeTicks + carry;
        long wholeDays = Math.floorDiv(totalWhole, TICKS_PER_DAY_LONG);
        double intraDayTicks = (double) Math.floorMod(totalWhole, TICKS_PER_DAY_LONG) + rem;

        double wholeDayDriftDeg = (wholeDays * SIDEREAL_DRIFT_DEG_PER_SOLAR_DAY) % 360.0D;
        // Minecraft dayTime 6000 is solar noon (0.25 day)
        double intraDayDeg = (intraDayTicks / TICKS_PER_DAY - 0.25D) * SIDEREAL_DAYS_PER_SOLAR_DAY * 360.0D;
        double lstDeg = BASE_GMST_AT_DAY0_NOON_DEG + wholeDayDriftDeg + intraDayDeg + clampLongitude(longitudeDeg);
        double wrappedDeg = ((lstDeg % 360.0D) + 360.0D) % 360.0D;
        return Math.toRadians(wrappedDeg);
    }

    /**
     * Computes Local Sidereal Time in radians in {@code [0, 2π)} for The End's inverted celestial dome:
     * anchored at the antipodal longitude ({@code longitude + 180°}) and rotating in the opposite direction
     * to the Overworld as world time advances.
     */
    public static double endLocalSiderealTimeRadians(long dayTime, float partialTick, double overworldLongitudeDeg) {
        return endLocalSiderealTimeRadians(dayTime, (double) partialTick, overworldLongitudeDeg);
    }

    /**
     * Precision-safe overload computing Local Sidereal Time in radians in {@code [0, 2π)} for
     * The End's inverted celestial dome from continuous {@code (wholeTicks, fracTicks)}.
     */
    public static double endLocalSiderealTimeRadians(long wholeTicks, double fracTicks, double overworldLongitudeDeg) {
        double cleanFrac = Double.isFinite(fracTicks) ? fracTicks : 0.0D;
        long carry = (long) Math.floor(cleanFrac);
        double rem = cleanFrac - carry;
        long totalWhole = wholeTicks + carry;
        long wholeDays = Math.floorDiv(totalWhole, TICKS_PER_DAY_LONG);
        double intraDayTicks = (double) Math.floorMod(totalWhole, TICKS_PER_DAY_LONG) + rem;

        double wholeDayDriftDeg = (wholeDays * SIDEREAL_DRIFT_DEG_PER_SOLAR_DAY) % 360.0D;
        double intraDayDeg = (intraDayTicks / TICKS_PER_DAY - 0.25D) * SIDEREAL_DAYS_PER_SOLAR_DAY * 360.0D;
        double lstDeg = BASE_GMST_AT_DAY0_NOON_DEG - wholeDayDriftDeg - intraDayDeg + oppositeLongitude(overworldLongitudeDeg);
        double wrappedDeg = ((lstDeg % 360.0D) + 360.0D) % 360.0D;
        return Math.toRadians(wrappedDeg);
    }

    public static final double DEFAULT_LATITUDE = 49.9935D;
    public static final double DEFAULT_LONGITUDE = 36.2304D;

    public static double clampLatitude(double latitudeDeg) {
        if (!Double.isFinite(latitudeDeg)) {
            return DEFAULT_LATITUDE;
        }
        return Mth.clamp(latitudeDeg, -90.0D, 90.0D);
    }

    public static double clampLongitude(double longitudeDeg) {
        if (!Double.isFinite(longitudeDeg)) {
            return DEFAULT_LONGITUDE;
        }
        return Mth.clamp(longitudeDeg, -180.0D, 180.0D);
    }

    /**
     * Returns the antipodal latitude ({@code -latitude}) used by The End's inverted celestial dome,
     * flipping every star's altitude relative to the Overworld.
     */
    public static double oppositeLatitude(double latitudeDeg) {
        return -clampLatitude(latitudeDeg);
    }

    /**
     * Returns the antipodal longitude ({@code longitude + 180°}, wrapped to {@code [-180°, 180°]})
     * used by The End's inverted celestial dome.
     */
    public static double oppositeLongitude(double longitudeDeg) {
        double shifted = clampLongitude(longitudeDeg) + 180.0D;
        if (shifted > 180.0D) {
            shifted -= 360.0D;
        }
        return shifted;
    }

    /**
     * Builds the proper rigid {@code SO(3)} rotation matrix transforming J2000 equatorial vectors
     * into Minecraft's local horizontal world frame ({@code +X} East, {@code +Y} Up, {@code +Z} South / {@code -Z} North).
     */
    public static Matrix4f buildCelestialRotation(double latitudeDeg, double lstRadians) {
        return buildCelestialRotation(latitudeDeg, lstRadians, new Matrix4f());
    }

    /**
     * Allocation-free overload writing the celestial rotation matrix into {@code out}.
     */
    public static Matrix4f buildCelestialRotation(double latitudeDeg, double lstRadians, Matrix4f out) {
        double phi = Math.toRadians(clampLatitude(latitudeDeg));
        float sinPhi = (float) Math.sin(phi);
        float cosPhi = (float) Math.cos(phi);
        float sinL = (float) Math.sin(lstRadians);
        float cosL = (float) Math.cos(lstRadians);

        // JOML Matrix4f.set(m00, m01, m02, m03, m10, ...) is column-major:
        // Row 0 (East  +X): [-sinL,            cosL,           0      ]
        // Row 1 (Up    +Y): [ cosPhi * cosL,   cosPhi * sinL,  sinPhi ]
        // Row 2 (South +Z): [ sinPhi * cosL,   sinPhi * sinL, -cosPhi ]
        return out.set(
                -sinL, cosPhi * cosL, sinPhi * cosL, 0.0F,
                cosL, cosPhi * sinL, sinPhi * sinL, 0.0F,
                0.0F, sinPhi, -cosPhi, 0.0F,
                0.0F, 0.0F, 0.0F, 1.0F
        );
    }

    /**
     * Returns the observer's zenith unit vector expressed in J2000 equatorial coordinates.
     * Taking {@code dot(starEqDir, zenithInEquatorial)} yields {@code sin(altitude)} above the horizon.
     */
    public static Vector3f zenithInEquatorial(double latitudeDeg, double lstRadians) {
        return zenithInEquatorial(latitudeDeg, lstRadians, new Vector3f());
    }

    /**
     * Allocation-free overload writing the observer's equatorial zenith unit vector into {@code out}.
     */
    public static Vector3f zenithInEquatorial(double latitudeDeg, double lstRadians, Vector3f out) {
        double phi = Math.toRadians(clampLatitude(latitudeDeg));
        float cosPhi = (float) Math.cos(phi);
        return out.set(
                cosPhi * (float) Math.cos(lstRadians),
                cosPhi * (float) Math.sin(lstRadians),
                (float) Math.sin(phi)
        );
    }

    /**
     * Computes half the side length of an individual star square quad on a radius-100 sphere
     * from apparent visual magnitude {@code V}.
     */
    public static float starHalfSize(float magnitude) {
        float t = Mth.clamp((6.5F - magnitude) / 8.0F, 0.0F, 1.0F);
        return 0.085F + (float) Math.pow(t, 1.45D) * 0.255F;
    }

    /**
     * Computes a star's base alpha brightness in {@code [0.14, 1.0]} from apparent visual magnitude {@code V}.
     */
    public static float starBaseBrightness(float magnitude) {
        float t = Mth.clamp((6.8F - magnitude) / 8.3F, 0.0F, 1.0F);
        return 0.14F + (float) Math.pow(t, 1.65D) * 0.86F;
    }

    /**
     * Returns {@code true} if a catalog star with apparent visual magnitude {@code V} is bright enough
     * to be rendered on the Overworld and End celestial domes.
     */
    public static boolean isRenderableStarMagnitude(float magnitude) {
        return Float.isFinite(magnitude) && magnitude <= MAX_RENDERED_STAR_MAGNITUDE;
    }

    /**
     * Scales raw sky star visibility in {@code [0, 1]} by {@link #STAR_BRIGHTNESS_SCALE} so remaining
     * stars across both the Overworld and The End render slightly dimmer.
     */
    public static float scaleStarVisibility(float rawVisibility) {
        if (!Float.isFinite(rawVisibility)) {
            return 0.0F;
        }
        return Mth.clamp(rawVisibility, 0.0F, 1.0F) * STAR_BRIGHTNESS_SCALE;
    }

    /**
     * Computes the half-width at {@code y = -100} of the solid 8x8 Moon body inside a Moon quad
     * of half-size {@code moonQuadSize} (e.g. {@code 20.0F}, or larger during a Blood Moon).
     */
    public static float moonOpaqueHalfSize(float moonQuadSize) {
        if (!Float.isFinite(moonQuadSize) || moonQuadSize <= 0.0F) {
            return 0.0F;
        }
        return moonQuadSize * MOON_OPAQUE_BODY_RATIO;
    }

    /**
     * Computes the half-width of the depth-only Moon occluder quad at {@link #moonOccluderY()},
     * matching the exact screen-space footprint of {@link #moonOpaqueHalfSize(float)} at {@code y = -100}.
     */
    public static float moonOccluderHalfSize(float moonQuadSize) {
        return moonOpaqueHalfSize(moonQuadSize) * MOON_OCCLUDER_DEPTH_SCALE;
    }

    /**
     * Returns the Y coordinate in Moon pose space where the depth-only Moon occluder quad is drawn
     * ({@code -90.0F}), strictly closer than the radius-100 star sphere.
     */
    public static float moonOccluderY() {
        return -MOON_QUAD_DISTANCE * MOON_OCCLUDER_DEPTH_SCALE;
    }

    /**
     * Deterministic per-star phase in {@code [0, 1)} used to decorrelate shimmering across the sky.
     */
    public static float starPhase(int starIndex) {
        int h = (starIndex + 1) * 0x27d4eb2d;
        h ^= h >>> 15;
        h *= 0x85ebca6b;
        h ^= h >>> 13;
        return (h & 0xFFFF) / 65536.0F;
    }

    /**
     * Computes how strongly a star shimmers and intermittently fades out in {@code [0.12, 1.0]}.
     * Bright landmark stars shimmer crisply without vanishing; medium and faint stars can dip out of sight and reappear.
     */
    public static float starDropoutSusceptibility(float magnitude, int starIndex) {
        float magFactor = Mth.clamp((magnitude - 0.8F) / 5.4F, 0.0F, 1.0F);
        float jitter = (starPhase(starIndex ^ 0x5A3C9E1B) - 0.5F) * 0.16F;
        return Mth.clamp(0.14F + magFactor * 0.82F + jitter, 0.12F, 1.0F);
    }

    /**
     * Converts a star's effective color temperature in Kelvin to a softly desaturated starlight RGB tint
     * so spectral classes remain recognizable while fitting Minecraft's aesthetic.
     */
    public static float[] starColorFromKelvin(float kelvin) {
        float[] out = new float[3];
        starColorFromKelvin(kelvin, out);
        return out;
    }

    /**
     * Allocation-free overload writing the softly desaturated starlight RGB tint into {@code outRgb[0..2]}.
     */
    public static void starColorFromKelvin(float kelvin, float[] outRgb) {
        float safeKelvin = Float.isFinite(kelvin) ? kelvin : 5800.0F;
        float temp = Mth.clamp(safeKelvin, 2200.0F, 35000.0F) / 100.0F;
        double r;
        double g;
        double b;

        if (temp <= 66.0F) {
            r = 255.0D;
            g = 99.4708025861D * Math.log(temp) - 161.1195681661D;
            b = temp <= 19.0F ? 0.0D : 138.5177312231D * Math.log(temp - 10.0D) - 305.0447927307D;
        } else {
            r = 329.698727446D * Math.pow(temp - 60.0D, -0.1332047592D);
            g = 288.1221695283D * Math.pow(temp - 60.0D, -0.0755148492D);
            b = 255.0D;
        }

        float rf = Mth.clamp((float) (r / 255.0D), 0.0F, 1.0F);
        float gf = Mth.clamp((float) (g / 255.0D), 0.0F, 1.0F);
        float bf = Mth.clamp((float) (b / 255.0D), 0.0F, 1.0F);

        // Softly desaturate 50% toward crisp white starlight
        outRgb[0] = Mth.lerp(0.50F, rf, 1.0F);
        outRgb[1] = Mth.lerp(0.50F, gf, 1.0F);
        outRgb[2] = Mth.lerp(0.50F, bf, 1.0F);
    }

    /**
     * Computes a star's cosmic RGB tint for The End's celestial dome:
     * ~52% shades of purple, ~36% shades of pink, and ~12% rare shades of blue.
     */
    public static float[] endStarColor(float kelvin, int starIndex) {
        float[] out = new float[3];
        endStarColor(kelvin, starIndex, out);
        return out;
    }

    /**
     * Allocation-free overload writing The End's purple/pink/rare-blue star RGB tint into {@code outRgb[0..2]}.
     */
    public static void endStarColor(float kelvin, int starIndex, float[] outRgb) {
        float family = starPhase(starIndex ^ 0x3D7F1B29);
        float shade = starPhase(starIndex ^ 0x6C4A2F91);
        float safeKelvin = Float.isFinite(kelvin) ? kelvin : 5800.0F;
        float heatLift = Mth.clamp((safeKelvin - 4500.0F) / 18000.0F, 0.0F, 1.0F) * 0.14F;

        float r;
        float g;
        float b;
        if (family < 0.52F) {
            // Shades of purple: deep violet -> royal amethyst -> soft lavender/lilac (B > R > G)
            if (shade < 0.5F) {
                float t = shade * 2.0F;
                r = Mth.lerp(t, 0.60F, 0.74F);
                g = Mth.lerp(t, 0.34F, 0.46F);
                b = 1.00F;
            } else {
                float t = (shade - 0.5F) * 2.0F;
                r = Mth.lerp(t, 0.74F, 0.85F);
                g = Mth.lerp(t, 0.46F, 0.66F);
                b = 1.00F;
            }
        } else if (family < 0.88F) {
            // Shades of pink: vivid magenta-pink -> orchid pink -> pale rose-pink (R >= B > G)
            if (shade < 0.5F) {
                float t = shade * 2.0F;
                r = 1.00F;
                g = Mth.lerp(t, 0.42F, 0.56F);
                b = Mth.lerp(t, 0.78F, 0.88F);
            } else {
                float t = (shade - 0.5F) * 2.0F;
                r = 1.00F;
                g = Mth.lerp(t, 0.56F, 0.74F);
                b = Mth.lerp(t, 0.88F, 0.92F);
            }
        } else {
            // Rare shades of blue: sapphire -> ethereal azure -> pale icy blue (B > G > R)
            if (shade < 0.5F) {
                float t = shade * 2.0F;
                r = Mth.lerp(t, 0.42F, 0.54F);
                g = Mth.lerp(t, 0.64F, 0.76F);
                b = 1.00F;
            } else {
                float t = (shade - 0.5F) * 2.0F;
                r = Mth.lerp(t, 0.54F, 0.70F);
                g = Mth.lerp(t, 0.76F, 0.86F);
                b = 1.00F;
            }
        }

        outRgb[0] = Mth.clamp(Mth.lerp(heatLift, r, 1.0F), 0.0F, 1.0F);
        outRgb[1] = Mth.clamp(Mth.lerp(heatLift, g, 1.0F), 0.0F, 1.0F);
        outRgb[2] = Mth.clamp(Mth.lerp(heatLift, b, 1.0F), 0.0F, 1.0F);
    }

    /**
     * CPU mirror of {@code celestial_stars.vsh}'s horizon fade, shimmer, and intermittent disappear/reappear curve.
     * Uses trig-free C1-smooth Hermite waves matching the GPU vertex shader.
     * Keep constants synchronized with {@code assets/encantation/shaders/core/celestial_stars.vsh}.
     */
    public static float starShimmerVisibility(
            float timeSeconds,
            float phase,
            float dropoutSusceptibility,
            float altitudeSin
    ) {
        float horizonFade = smoothstep(-0.02F, 0.06F, altitudeSin);
        if (horizonFade <= 0.0F) {
            return 0.0F;
        }

        float lowAltBoost = 1.0F - smoothstep(0.0F, 0.35F, Math.max(altitudeSin, 0.0F));
        float freqFast = (0.85F + frac(phase * 13.37F) * 1.45F) * INV_TWO_PI;
        float freqSlow = (0.08F + frac(phase * 29.71F) * 0.16F) * INV_TWO_PI;
        float freqDrift = (0.05F + frac(phase * 7.19F) * 0.11F) * INV_TWO_PI;

        float fastWave = smoothWave(timeSeconds * freqFast + phase);
        float fastWave2 = smoothWave(timeSeconds * (freqFast * 1.618F) + phase * 3.0892F);
        float twinkle = 0.65F * fastWave + 0.35F * fastWave2;

        float waveA = smoothWave(timeSeconds * freqSlow + phase * 1.8669F + 0.1432F);
        float waveB = smoothWave(timeSeconds * freqDrift + phase * 0.8451F + 0.25F);
        float dipFactor = (1.0F - waveA) * (1.0F - waveB);

        float twinkleDepth = Mth.clamp(
                (0.16F + 0.26F * dropoutSusceptibility) * (1.0F + 0.45F * lowAltBoost),
                0.10F,
                0.62F
        );
        float shimmer = Mth.lerp(twinkle, 1.0F - twinkleDepth, 1.0F + 0.14F * twinkleDepth);

        float fadeStrength = Mth.clamp(
                (dropoutSusceptibility - 0.45F) / 0.55F + lowAltBoost * 0.15F * dropoutSusceptibility,
                0.0F,
                1.0F
        );
        float dipStart = Mth.lerp(fadeStrength, 0.74F, 0.44F);
        float dipEnd = Mth.lerp(fadeStrength, 0.95F, 0.74F);
        float presence = fadeStrength <= 1.0E-4F
                ? 1.0F
                : 1.0F - smoothstep(dipStart, dipEnd, dipFactor);

        return Math.max(0.0F, horizonFade * presence * shimmer);
    }

    private static float smoothWave(float cycles) {
        float t = Math.abs(2.0F * frac(cycles) - 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    private static int spread4(int v) {
        v = (v | (v << 2)) & 0x33;
        v = (v | (v << 1)) & 0x55;
        return v;
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        float t = Mth.clamp((x - edge0) / (edge1 - edge0), 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    private static float frac(float value) {
        return value - Mth.floor(value);
    }
}
