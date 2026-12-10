package com.encantation.client.render;

import net.minecraft.util.Mth;

/**
 * Pure math helpers and constants for volumetric gradient clouds, matching
 * Lezzlebit's Gradient Clouds shader curves and face shading.
 */
public final class GradientCloudMath {
    public static final float CLOUD_CELL_SIZE = 12.0F;
    public static final float CLOUD_THICKNESS = 13.0F;
    public static final float VANILLA_CLOUD_THICKNESS = 4.0F;
    public static final int CLOUD_GRID_RADIUS = 48;
    public static final int MIN_CLOUD_GRID_RADIUS = 4;
    public static final int MAX_CLOUD_GRID_RADIUS = 172;
    public static final float CLOUD_FADE_START_MULTIPLIER = 3.2F;
    public static final float CLOUD_RENDER_DISTANCE_MULTIPLIER = 4.0F;
    public static final float CLOUD_FAR_CLIP_SAFE_MULTIPLIER = 4.0F;
    public static final float CLOUD_FACE_ALPHA = 0.95F;
    public static final float VANILLA_CLOUD_FACE_ALPHA = 0.8F;
    public static final float GRADIENT_FOG_BLEND = 0.5F;
    public static final float VANILLA_FOG_BLEND = 0.0F;
    public static final int CLOUD_OCCUPANCY_ALPHA_THRESHOLD = 26;

    // Vanilla directional shading
    public static final float VANILLA_SHADE_TOP = 1.0F;
    public static final float VANILLA_SHADE_WEST_EAST = 0.9F;
    public static final float VANILLA_SHADE_NORTH_SOUTH = 0.8F;
    public static final float VANILLA_SHADE_BOTTOM = 0.7F;

    // Softened directional shading: 0.5 * vanillaFaceShade + 0.5
    public static final float SHADE_TOP = softenFaceShade(VANILLA_SHADE_TOP);
    public static final float SHADE_WEST_EAST = softenFaceShade(VANILLA_SHADE_WEST_EAST);
    public static final float SHADE_NORTH_SOUTH = softenFaceShade(VANILLA_SHADE_NORTH_SOUTH);
    public static final float SHADE_BOTTOM = softenFaceShade(VANILLA_SHADE_BOTTOM);

    public static final float CLOUD_DRIFT_SPEED = 0.03F;
    public static final float HIGH_CLOUD_SPEED_MULTIPLIER = 1.5F;
    public static final float HIGH_CLOUD_ALPHA_MULTIPLIER = 0.55F;
    public static final double HIGH_CLOUD_COVERAGE_MULTIPLIER = 0.5D;
    public static final long HIGH_CLOUD_SEED_SALT = 0x5A3C9E1B7F2D4A85L;
    public static final int HIGH_CLOUD_TEXTURE_CELL_OFFSET = 64;

    // Celestial cloud backlight highlight colors and curves
    public static final float SUN_HIGHLIGHT_NOON_R = 1.0F;
    public static final float SUN_HIGHLIGHT_NOON_G = 0.95F;
    public static final float SUN_HIGHLIGHT_NOON_B = 0.78F;
    public static final float SUN_HIGHLIGHT_HORIZON_R = 1.0F;
    public static final float SUN_HIGHLIGHT_HORIZON_G = 0.85F;
    public static final float SUN_HIGHLIGHT_HORIZON_B = 0.62F;
    public static final float MOON_HIGHLIGHT_R = 0.66F;
    public static final float MOON_HIGHLIGHT_G = 0.82F;
    public static final float MOON_HIGHLIGHT_B = 1.0F;
    public static final float BLOOD_MOON_HIGHLIGHT_R = 1.0F;
    public static final float BLOOD_MOON_HIGHLIGHT_G = 0.18F;
    public static final float BLOOD_MOON_HIGHLIGHT_B = 0.14F;
    public static final float MOON_HIGHLIGHT_MAX_STRENGTH = 0.70F;
    public static final float MOON_HIGHLIGHT_MIN_PHASE_FACTOR = 0.05F;
    public static final float MOON_HIGHLIGHT_PHASE_EXPONENT = 1.35F;
    public static final float CELESTIAL_HORIZON_FADE_MIN_Y = -0.15F;
    public static final float CELESTIAL_HORIZON_FADE_MAX_Y = 0.10F;
    public static final float CELESTIAL_WIDE_FALLOFF_POWER = 5.0F;
    public static final float CELESTIAL_CORE_FALLOFF_POWER = 18.0F;

    private GradientCloudMath() {
    }

    public static float softenFaceShade(float vanillaShade) {
        return vanillaShade * 0.5F + 0.5F;
    }

    /**
     * Wraps a signed cloud grid coordinate into {@code [0, size)}.
     */
    public static int wrapCellCoord(int coord, int size) {
        return Math.floorMod(coord, size);
    }

    /**
     * Computes horizontal cloud drift in world blocks for a layer with the given speed multiplier.
     */
    public static double cloudDriftBlocks(int ticks, float partialTick, float speedMultiplier) {
        return ((double) ticks + (double) partialTick) * (double) CLOUD_DRIFT_SPEED * (double) speedMultiplier;
    }

    /**
     * Derives a deterministic distinct seed for the high-altitude cloud layer from the primary layer's seed.
     */
    public static long highCloudSeed(long baseSeed) {
        return baseSeed ^ HIGH_CLOUD_SEED_SALT;
    }

    /**
     * Computes the high-altitude cloud layer's coverage as half of the base cloud layer's coverage.
     */
    public static double highCloudCoverage(double baseCoverage) {
        if (!Double.isFinite(baseCoverage) || baseCoverage <= 0.0D) {
            return 0.0D;
        }
        return baseCoverage * HIGH_CLOUD_COVERAGE_MULTIPLIER;
    }

    /**
     * Returns whether the high-altitude cloud layer should be rendered above the primary cloud layer.
     */
    public static boolean shouldRenderHighLayer(float primaryCloudHeight, float highCloudHeight) {
        return !Float.isNaN(primaryCloudHeight)
                && !Float.isNaN(highCloudHeight)
                && highCloudHeight > primaryCloudHeight + 1.0F;
    }

    /**
     * Returns {@code true} when the high-altitude cloud layer is farther from the camera than the primary layer
     * and should therefore be drawn first for clean back-to-front translucent blending.
     */
    public static boolean drawHighLayerFirst(double camY, float primaryCloudHeight, float highCloudHeight) {
        double midpointY = ((double) primaryCloudHeight + (double) highCloudHeight) * 0.5D;
        return camY < midpointY;
    }

    public static final int FACE_NORTH = 1;
    public static final int FACE_SOUTH = 1 << 1;
    public static final int FACE_WEST = 1 << 2;
    public static final int FACE_EAST = 1 << 3;
    public static final int ALL_SIDE_FACES = FACE_NORTH | FACE_SOUTH | FACE_WEST | FACE_EAST;

    @FunctionalInterface
    public interface CellVisitor {
        void visit(int dx, int dz);
    }

    /**
     * Returns {@code true} when OpenGL back-face culling should be enabled for the given cloud layer.
     *
     * <p>Fast mode uses a single flat 2D plane and must stay double-sided. Fancy volumetric clouds use
     * outward-wound CCW faces so back-face culling cleanly suppresses each cloud block's own interior
     * back walls whenever the camera is outside an occupied cloud cell (including flying in clear air
     * between clouds at cloud altitude), disabling culling only while the camera is physically inside
     * an occupied cloud volume.</p>
     */
    public static boolean shouldEnableBackFaceCulling(
            boolean fancy,
            double camY,
            float layerHeight,
            float thickness,
            boolean centerCellOccupied
    ) {
        if (!fancy) {
            return false;
        }
        if (centerCellOccupied
                && Double.isFinite(camY)
                && Float.isFinite(layerHeight)
                && Float.isFinite(thickness)) {
            double minY = (double) layerHeight - 0.5D;
            double maxY = (double) layerHeight + Math.max(0.0D, (double) thickness) + 0.5D;
            if (camY >= minY && camY <= maxY) {
                return false;
            }
        }
        return true;
    }

    /**
     * Computes the bitmask of exposed exterior side faces ({@link #FACE_NORTH}, {@link #FACE_SOUTH},
     * {@link #FACE_WEST}, {@link #FACE_EAST}) for an occupied cell at {@code cellIndex} in a padded
     * {@code span * span} occupancy grid, omitting shared internal walls between adjacent occupied cells.
     */
    public static int exposedSideFaceMask(boolean[] steadyGrid, int span, int cellIndex) {
        int mask = 0;
        if (!steadyGrid[cellIndex - span]) {
            mask |= FACE_NORTH;
        }
        if (!steadyGrid[cellIndex + span]) {
            mask |= FACE_SOUTH;
        }
        if (!steadyGrid[cellIndex - 1]) {
            mask |= FACE_WEST;
        }
        if (!steadyGrid[cellIndex + 1]) {
            mask |= FACE_EAST;
        }
        return mask;
    }

    /**
     * Visits every cell offset {@code (dx, dz)} in {@code [-radius, radius]^2} exactly once in exact
     * back-to-front Painter's order relative to a camera inside center cell {@code (0, 0)}, traversing
     * descending Manhattan rings {@code |dx| + |dz|} from {@code 2 * radius} down to {@code 0}.
     */
    public static void visitGridBackToFront(int radius, CellVisitor visitor) {
        if (radius < 0 || visitor == null) {
            return;
        }
        for (int dist = radius * 2; dist >= 0; dist--) {
            int minAbsZ = Math.max(0, dist - radius);
            int maxAbsZ = Math.min(radius, dist);
            for (int absZ = maxAbsZ; absZ >= minAbsZ; absZ--) {
                int absX = dist - absZ;
                if (absZ == 0) {
                    if (absX == 0) {
                        visitor.visit(0, 0);
                    } else {
                        visitor.visit(-absX, 0);
                        visitor.visit(absX, 0);
                    }
                } else if (absX == 0) {
                    visitor.visit(0, -absZ);
                    visitor.visit(0, absZ);
                } else {
                    visitor.visit(-absX, -absZ);
                    visitor.visit(absX, -absZ);
                    visitor.visit(-absX, absZ);
                    visitor.visit(absX, absZ);
                }
            }
        }
    }

    /**
     * Sorts {@code indices[0..count)} in-place into back-to-front Painter's order relative to center cell
     * {@code (offset, offset)} (descending Manhattan distance {@code |dx| + |dz|}, breaking ties by
     * descending squared Euclidean distance {@code dx^2 + dz^2}) with zero heap allocations.
     */
    public static void sortCellIndicesBackToFront(int[] indices, int count, int span, int offset) {
        if (count <= 1 || span <= 0) {
            return;
        }
        quicksortBackToFront(indices, 0, count - 1, span, offset);
    }

    private static void quicksortBackToFront(int[] arr, int low, int high, int span, int offset) {
        while (low < high) {
            if (high - low <= 16) {
                insertionSortBackToFront(arr, low, high, span, offset);
                return;
            }
            int mid = (low + high) >>> 1;
            int pivotKey = cellBackToFrontKey(arr[mid], span, offset);
            int i = low;
            int j = high;
            while (i <= j) {
                while (cellBackToFrontKey(arr[i], span, offset) > pivotKey) {
                    i++;
                }
                while (cellBackToFrontKey(arr[j], span, offset) < pivotKey) {
                    j--;
                }
                if (i <= j) {
                    int tmp = arr[i];
                    arr[i] = arr[j];
                    arr[j] = tmp;
                    i++;
                    j--;
                }
            }
            if (j - low < high - i) {
                if (low < j) {
                    quicksortBackToFront(arr, low, j, span, offset);
                }
                low = i;
            } else {
                if (i < high) {
                    quicksortBackToFront(arr, i, high, span, offset);
                }
                high = j;
            }
        }
    }

    private static void insertionSortBackToFront(int[] arr, int low, int high, int span, int offset) {
        for (int i = low + 1; i <= high; i++) {
            int val = arr[i];
            int key = cellBackToFrontKey(val, span, offset);
            int j = i - 1;
            while (j >= low && cellBackToFrontKey(arr[j], span, offset) < key) {
                arr[j + 1] = arr[j];
                j--;
            }
            arr[j + 1] = val;
        }
    }

    private static int cellBackToFrontKey(int idx, int span, int offset) {
        int lz = idx / span;
        int lx = idx - lz * span;
        int dx = lx - offset;
        int dz = lz - offset;
        int manhattan = Math.abs(dx) + Math.abs(dz);
        int distSq = dx * dx + dz * dz;
        // Max distSq for MAX_CLOUD_GRID_RADIUS=172 is ~59168 (< 2^17), so << 17 keeps Manhattan primary with zero overflow
        return (manhattan << 17) | (distSq & 0x1FFFF);
    }

    /**
     * Computes the world-space X component of the unit direction vector toward the sun,
     * matching Minecraft's sky rotation ({@code RY(-90°) * RX(timeOfDay * 360°)} applied to {@code (0, 1, 0)}).
     */
    public static float sunDirX(float timeOfDay) {
        return -Mth.sin(timeOfDay * Mth.TWO_PI);
    }

    /**
     * Computes the world-space Y component of the unit direction vector toward the sun.
     */
    public static float sunDirY(float timeOfDay) {
        return Mth.cos(timeOfDay * Mth.TWO_PI);
    }

    /**
     * Smooth Hermite interpolation matching GLSL {@code smoothstep(edge0, edge1, x)}.
     */
    public static float smoothstep(float edge0, float edge1, float x) {
        float denom = Math.max(edge1 - edge0, 1.0E-5F);
        float t = Mth.clamp((x - edge0) / denom, 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    /**
     * Computes smooth horizon visibility in {@code [0, 1]} for a celestial body with vertical direction {@code dirY}.
     */
    public static float celestialHorizonVisibility(float dirY) {
        return smoothstep(CELESTIAL_HORIZON_FADE_MIN_Y, CELESTIAL_HORIZON_FADE_MAX_Y, dirY);
    }

    /**
     * Computes overall sun cloud-backlight strength in {@code [0, 1]}.
     */
    public static float sunHighlightStrength(float timeOfDay, float rainLevel, boolean hasNormalSky) {
        if (!hasNormalSky) {
            return 0.0F;
        }
        float horizon = celestialHorizonVisibility(sunDirY(timeOfDay));
        float weather = Mth.clamp(1.0F - rainLevel, 0.0F, 1.0F);
        return horizon * weather;
    }

    /**
     * Computes the moon-phase highlight multiplier in {@code [MOON_HIGHLIGHT_MIN_PHASE_FACTOR, 1.0]}
     * using a subtle opposition-weighted curve so Full Moon stays vivid while New Moon is barely noticeable.
     */
    public static float moonHighlightPhaseFactor(float moonBrightness) {
        float clamped = Mth.clamp(moonBrightness, 0.0F, 1.0F);
        float curved = (float) Math.pow(clamped, MOON_HIGHLIGHT_PHASE_EXPONENT);
        return MOON_HIGHLIGHT_MIN_PHASE_FACTOR + (1.0F - MOON_HIGHLIGHT_MIN_PHASE_FACTOR) * curved;
    }

    /**
     * Computes overall moon cloud-backlight strength in {@code [0, MOON_HIGHLIGHT_MAX_STRENGTH]},
     * scaled by moon phase via {@link #moonHighlightPhaseFactor(float)}.
     */
    public static float moonHighlightStrength(float timeOfDay, float rainLevel, float moonBrightness, boolean hasNormalSky) {
        if (!hasNormalSky) {
            return 0.0F;
        }
        float horizon = celestialHorizonVisibility(-sunDirY(timeOfDay));
        float weather = Mth.clamp(1.0F - rainLevel, 0.0F, 1.0F);
        float phaseFactor = moonHighlightPhaseFactor(moonBrightness);
        return horizon * weather * phaseFactor * MOON_HIGHLIGHT_MAX_STRENGTH;
    }

    /**
     * Computes the golden-yellow sun highlight RGB color into {@code outRgb} (length >= 3) without heap allocation,
     * warming slightly toward golden-amber near sunrise/sunset.
     */
    public static void sunHighlightColor(float sunDirY, float[] outRgb) {
        float elevation = smoothstep(0.0F, 0.45F, sunDirY);
        outRgb[0] = Mth.lerp(elevation, SUN_HIGHLIGHT_HORIZON_R, SUN_HIGHLIGHT_NOON_R);
        outRgb[1] = Mth.lerp(elevation, SUN_HIGHLIGHT_HORIZON_G, SUN_HIGHLIGHT_NOON_G);
        outRgb[2] = Mth.lerp(elevation, SUN_HIGHLIGHT_HORIZON_B, SUN_HIGHLIGHT_NOON_B);
    }

    /**
     * Computes the golden-yellow sun highlight RGB color, warming slightly toward golden-amber near sunrise/sunset.
     */
    public static float[] sunHighlightColor(float sunDirY) {
        float[] rgb = new float[3];
        sunHighlightColor(sunDirY, rgb);
        return rgb;
    }

    /**
     * Computes the moon highlight RGB color into {@code outRgb} (length >= 3) without heap allocation,
     * smoothly transitioning from silver-blue to crimson red as Blood Moon intensity increases.
     */
    public static void moonHighlightColor(float bloodMoonIntensity, float[] outRgb) {
        float t = Mth.clamp(bloodMoonIntensity, 0.0F, 1.0F);
        outRgb[0] = Mth.lerp(t, MOON_HIGHLIGHT_R, BLOOD_MOON_HIGHLIGHT_R);
        outRgb[1] = Mth.lerp(t, MOON_HIGHLIGHT_G, BLOOD_MOON_HIGHLIGHT_G);
        outRgb[2] = Mth.lerp(t, MOON_HIGHLIGHT_B, BLOOD_MOON_HIGHLIGHT_B);
    }

    /**
     * Computes the moon highlight RGB color, transitioning from silver-blue to crimson red during a Blood Moon.
     */
    public static float[] moonHighlightColor(float bloodMoonIntensity) {
        float[] rgb = new float[3];
        moonHighlightColor(bloodMoonIntensity, rgb);
        return rgb;
    }

    /**
     * CPU mirror of the angular backlight scattering factor in {@code gradient_clouds.fsh}
     * (keep powers {@code 5.0}, {@code 18.0} and weights {@code 0.60}, {@code 0.40} in sync with the fragment shader).
     */
    public static float celestialBacklightFactor(float alignmentDot) {
        if (alignmentDot <= 0.0F) {
            return 0.0F;
        }
        double aligned = Mth.clamp(alignmentDot, 0.0F, 1.0F);
        double wide = Math.pow(aligned, CELESTIAL_WIDE_FALLOFF_POWER);
        double core = Math.pow(aligned, CELESTIAL_CORE_FALLOFF_POWER);
        return Mth.clamp((float) (wide * 0.60D + core * 0.40D), 0.0F, 1.0F);
    }

    /**
     * Computes the mid-to-far twilight aerial perspective blend in {@code [0, 0.96]} from normalized
     * cloud horizontal distance {@code distanceFraction} ({@code vertexDistance / CloudFadeEnd}),
     * grazing elevation {@code absViewDirY}, and {@code twilightEnvelope}.
     * Zero during daytime/deep night ({@code twilightEnvelope <= 0.001}).
     */
    public static float cloudAerialPerspectiveBlend(
            float distanceFraction,
            float absViewDirY,
            float twilightEnvelope
    ) {
        if (!Float.isFinite(twilightEnvelope) || twilightEnvelope <= 0.001F) {
            return 0.0F;
        }
        float aerialEnv = smoothstep(0.0F, 0.25F, Mth.clamp(twilightEnvelope, 0.0F, 1.0F));
        float distNorm = Mth.clamp(distanceFraction, 0.0F, 1.0F);
        float grazingBoost = 1.0F - smoothstep(0.02F, 0.26F, Math.max(absViewDirY, 0.0F));
        float aerialT = smoothstep(0.32F, 0.96F, distNorm);
        return Mth.clamp(aerialT * (0.72F + 0.28F * grazingBoost) * aerialEnv, 0.0F, 0.96F);
    }

    /**
     * Computes coupled alpha attenuation in {@code [0, 1]} for distant twilight clouds undergoing
     * aerial perspective blending, strongest at low grazing angles near the horizon so sky-tinted
     * distant clouds dissolve softly instead of punching opaque sky-colored cutouts out of stars/sun/moon.
     */
    public static float cloudAerialAlphaScale(float aerialBlend, float absViewDirY) {
        float clampedBlend = Mth.clamp(aerialBlend, 0.0F, 1.0F);
        if (clampedBlend <= 0.0001F) {
            return 1.0F;
        }
        float grazingBoost = 1.0F - smoothstep(0.02F, 0.26F, Math.max(absViewDirY, 0.0F));
        return 1.0F - Mth.clamp(clampedBlend * (0.55F + 0.45F * grazingBoost), 0.0F, 1.0F);
    }

    /**
     * Full CPU mirror of {@code gradient_clouds.fsh}'s twilight sky-lit ambient/shadow fill,
     * underside horizon bounce, directional warm/cool lighting, and horizon aerial perspective blend.
     */
    public static void applyCloudTwilightShadingInto(
            float baseR,
            float baseG,
            float baseB,
            float faceShadeLuma,
            float sunAlign,
            float cloudLocalY,
            float cloudThickness,
            float twilightStrength,
            float aerialBlend,
            float warmR,
            float warmG,
            float warmB,
            float coolR,
            float coolG,
            float coolB,
            float ambientR,
            float ambientG,
            float ambientB,
            float bounceR,
            float bounceG,
            float bounceB,
            float skyHorizonR,
            float skyHorizonG,
            float skyHorizonB,
            float[] outRgb
    ) {
        float strength = Mth.clamp(twilightStrength, 0.0F, 1.0F);
        float aerial = Mth.clamp(aerialBlend, 0.0F, 0.96F);
        if (strength <= 0.0001F && aerial <= 0.0001F) {
            outRgb[0] = Mth.clamp(baseR, 0.0F, 1.0F);
            outRgb[1] = Mth.clamp(baseG, 0.0F, 1.0F);
            outRgb[2] = Mth.clamp(baseB, 0.0F, 1.0F);
            return;
        }

        float r = baseR;
        float g = baseG;
        float b = baseB;

        if (strength > 0.0001F) {
            float heightT = Mth.clamp(cloudLocalY / Math.max(cloudThickness, 0.001F), 0.0F, 1.0F);
            float baseMask = 1.0F - heightT;
            float sunSide = smoothstep(-0.25F, 0.85F, sunAlign);
            float antiSide = smoothstep(-0.25F, 0.85F, -sunAlign);

            // Universal chromatic twilight sky-lit ambient/shadow fill (eliminates flat grey on unlit/lateral clouds)
            float faceShadeScale = Mth.lerp(smoothstep(0.70F, 1.0F, Mth.clamp(faceShadeLuma, 0.0F, 1.0F)), 0.84F, 1.08F);
            float ambR = Mth.clamp(ambientR * faceShadeScale, 0.0F, 1.0F);
            float ambG = Mth.clamp(ambientG * faceShadeScale, 0.0F, 1.0F);
            float ambB = Mth.clamp(ambientB * faceShadeScale, 0.0F, 1.0F);
            float ambientBlend = Mth.clamp(strength * 0.62F, 0.0F, 0.72F);
            r = Mth.lerp(ambientBlend, r, ambR);
            g = Mth.lerp(ambientBlend, g, ambG);
            b = Mth.lerp(ambientBlend, b, ambB);

            // Subtle horizon-bounce fill on undersides and horizon-facing edges
            float bounceMask = (0.35F + 0.65F * baseMask) * (0.30F + 0.70F * sunSide);
            float bounceBlend = Mth.clamp(strength * bounceMask * 0.42F, 0.0F, 0.55F);
            r = Mth.lerp(bounceBlend, r, bounceR);
            g = Mth.lerp(bounceBlend, g, bounceG);
            b = Mth.lerp(bounceBlend, b, bounceB);

            // Warm golden/crimson lighting on sun-facing undersides and edges
            float warmBlend = Mth.clamp(strength * sunSide * (0.32F + 0.46F * baseMask), 0.0F, 0.78F);
            r = Mth.lerp(warmBlend, r, warmR);
            g = Mth.lerp(warmBlend, g, warmG);
            b = Mth.lerp(warmBlend, b, warmB);

            // Cool violet-indigo twilight shading on tops and anti-solar sides
            float coolBlend = Mth.clamp(strength * antiSide * (0.28F + 0.24F * heightT), 0.0F, 0.55F);
            r = Mth.lerp(coolBlend, r, coolR);
            g = Mth.lerp(coolBlend, g, coolG);
            b = Mth.lerp(coolBlend, b, coolB);

            // Soft backlit rim toward the sun, relaxing cleanly as aerial perspective takes over
            float posAlign = Math.max(sunAlign, 0.0F);
            float align2 = posAlign * posAlign;
            float align4 = align2 * align2;
            float rim = align4 * strength * (0.16F + 0.18F * (1.0F - aerial));
            r += warmR * rim;
            g += warmG * rim;
            b += warmB * rim;
        }

        if (aerial > 0.0005F) {
            r = Mth.lerp(aerial, r, skyHorizonR);
            g = Mth.lerp(aerial, g, skyHorizonG);
            b = Mth.lerp(aerial, b, skyHorizonB);
        }

        outRgb[0] = Mth.clamp(r, 0.0F, 1.0F);
        outRgb[1] = Mth.clamp(g, 0.0F, 1.0F);
        outRgb[2] = Mth.clamp(b, 0.0F, 1.0F);
    }

    /**
     * Convenience overload of {@link #applyCloudTwilightShadingInto} deriving chromatic ambient and
     * horizon-bounce fills directly from {@code warm}/{@code cool} stops (with no aerial perspective).
     */
    public static void applyCloudTwilightTintInto(
            float baseR,
            float baseG,
            float baseB,
            float sunAlign,
            float cloudLocalY,
            float cloudThickness,
            float distanceFraction,
            float twilightStrength,
            float warmR,
            float warmG,
            float warmB,
            float coolR,
            float coolG,
            float coolB,
            float[] outRgb
    ) {
        float ambientR = Mth.lerp(0.38F, coolR, warmR);
        float ambientG = Mth.lerp(0.38F, coolG, warmG);
        float ambientB = Mth.lerp(0.38F, coolB, warmB);
        float bounceR = Mth.lerp(0.62F, coolR, warmR);
        float bounceG = Mth.lerp(0.62F, coolG, warmG);
        float bounceB = Mth.lerp(0.62F, coolB, warmB);
        applyCloudTwilightShadingInto(
                baseR, baseG, baseB,
                SHADE_WEST_EAST,
                sunAlign, cloudLocalY, cloudThickness,
                twilightStrength, 0.0F,
                warmR, warmG, warmB,
                coolR, coolG, coolB,
                ambientR, ambientG, ambientB,
                bounceR, bounceG, bounceB,
                ambientR, ambientG, ambientB,
                outRgb
        );
    }

    /**
     * CPU mirror of the camera-relative vertical alpha fade multiplier in {@code gradient_clouds.fsh}
     * (keep constants {@code 5.0}, {@code 10.0}, {@code 40.0} in sync with the fragment shader).
     */
    public static float verticalFadeAlpha(float cloudLocalY, float playerRelY, float cloudThickness) {
        float fadeDirection = Mth.clamp((playerRelY + 5.0F) / 10.0F, 0.0F, 1.0F);
        float fadeIntensity = Mth.clamp(Math.abs(playerRelY / 40.0F), 0.0F, 1.0F);

        float topFadeHeight = Mth.clamp(cloudLocalY / Math.max(cloudThickness, 0.001F), 0.0F, 1.0F);
        float bottomFadeHeight = 1.0F - topFadeHeight;
        float fadeHeight = Mth.lerp(fadeDirection, topFadeHeight, bottomFadeHeight);
        return Mth.lerp(fadeIntensity, 1.0F, fadeHeight);
    }

    /**
     * CPU mirror of the C1-smooth horizon distance fade multiplier in {@code gradient_clouds.fsh}.
     */
    public static float distanceFadeAlpha(float distance, float fadeStart, float fadeEnd) {
        float range = Math.max(fadeEnd - fadeStart, 1.0F);
        return 1.0F - smoothstep(fadeStart, fadeStart + range, distance);
    }

    /**
     * Computes the maximum horizontal cloud render distance in blocks ({@code 4.0x} render distance,
     * keeping clouds solid to {@code 3.2x} and fading smoothly across the outer {@code 0.8x}).
     */
    public static float cloudDistanceBlocks(int renderDistanceChunks) {
        return cloudDistanceBlocks(renderDistanceChunks, renderDistanceChunks);
    }

    /**
     * Computes the maximum horizontal cloud render distance using the client's configured render distance,
     * bounded by {@code 4x} effective render distance and {@link #MAX_CLOUD_GRID_RADIUS}.
     */
    public static float cloudDistanceBlocks(int clientRenderDistanceChunks, int effectiveRenderDistanceChunks) {
        int clampedClient = Math.max(clientRenderDistanceChunks, 2);
        int clampedEffective = Math.max(effectiveRenderDistanceChunks, 2);
        float targetDistance = clampedClient * 16.0F * CLOUD_RENDER_DISTANCE_MULTIPLIER;
        float farClipSafeDistance = clampedEffective * 16.0F * CLOUD_FAR_CLIP_SAFE_MULTIPLIER;
        float maxMeshDistance = MAX_CLOUD_GRID_RADIUS * CLOUD_CELL_SIZE;
        return Math.min(Math.min(targetDistance, farClipSafeDistance), maxMeshDistance);
    }

    /**
     * Computes the distance in blocks where clouds begin smoothly fading toward the horizon
     * ({@code 3.2x} render distance, fading out smoothly to {@code 4.0x}).
     */
    public static float cloudFadeStartBlocks(int renderDistanceChunks) {
        return cloudFadeStartBlocks(renderDistanceChunks, renderDistanceChunks);
    }

    /**
     * Computes the fade-start distance using the client's configured render distance while always
     * preserving a smooth fade band before {@link #cloudDistanceBlocks(int, int)}.
     */
    public static float cloudFadeStartBlocks(int clientRenderDistanceChunks, int effectiveRenderDistanceChunks) {
        int clampedClient = Math.max(clientRenderDistanceChunks, 2);
        float targetFadeStart = clampedClient * 16.0F * CLOUD_FADE_START_MULTIPLIER;
        float fadeEnd = cloudDistanceBlocks(clientRenderDistanceChunks, effectiveRenderDistanceChunks);
        float maxFadeStart = fadeEnd * (CLOUD_FADE_START_MULTIPLIER / CLOUD_RENDER_DISTANCE_MULTIPLIER);
        return Math.min(targetFadeStart, maxFadeStart);
    }

    /**
     * Computes the cloud cell grid radius needed to cover {@link #cloudDistanceBlocks(int)} without edge clipping.
     */
    public static int cloudGridRadiusForRenderDistance(int renderDistanceChunks) {
        return cloudGridRadiusForRenderDistance(renderDistanceChunks, renderDistanceChunks);
    }

    /**
     * Computes the cloud cell grid radius needed to cover {@link #cloudDistanceBlocks(int, int)} without edge clipping.
     */
    public static int cloudGridRadiusForRenderDistance(int clientRenderDistanceChunks, int effectiveRenderDistanceChunks) {
        float maxDistance = cloudDistanceBlocks(clientRenderDistanceChunks, effectiveRenderDistanceChunks);
        int requiredRadius = Mth.ceil(maxDistance / CLOUD_CELL_SIZE);
        return Mth.clamp(requiredRadius, MIN_CLOUD_GRID_RADIUS, MAX_CLOUD_GRID_RADIUS);
    }

    /**
     * Returns {@code true} when a cloud layer spanning {@code [layerMinY, layerMaxY]} lies completely
     * beyond active medium fog ({@code FogEnd}) or is fully obscured by an opaque medium (lava or
     * powder snow) and can be skipped entirely on the CPU.
     *
     * <p>Because both spherical ({@code length(relPos)}) and cylindrical
     * ({@code max(length(relPos.xz), |relPos.y|)}) fog distances are always {@code >= |relPos.y|},
     * any layer whose minimum vertical distance from {@code cameraY} is at least {@code fogEnd} is
     * guaranteed to have every fragment at or beyond {@code fogEnd}.</p>
     */
    public static boolean shouldCullCloudLayerInMediumFog(
            double cameraY,
            double layerMinY,
            double layerMaxY,
            float fogEnd,
            boolean opaqueMedium
    ) {
        if (opaqueMedium || !Float.isFinite(fogEnd) || fogEnd <= 0.0F) {
            return true;
        }
        if (!Double.isFinite(cameraY) || !Double.isFinite(layerMinY) || !Double.isFinite(layerMaxY)) {
            return false;
        }
        double minY = Math.min(layerMinY, layerMaxY);
        double maxY = Math.max(layerMinY, layerMaxY);
        double minVerticalDistance;
        if (cameraY < minY) {
            minVerticalDistance = minY - cameraY;
        } else if (cameraY > maxY) {
            minVerticalDistance = cameraY - maxY;
        } else {
            minVerticalDistance = 0.0D;
        }
        return minVerticalDistance >= (double) fogEnd;
    }

    /**
     * Computes camera-relative medium fog distance matching vanilla {@code fog.glsl} and
     * {@code gradient_clouds.fsh} ({@code length} for spherical fog, {@code max(hypotXZ, |y|)}
     * for cylindrical fog).
     */
    public static float computeMediumFogDistance(float relX, float relY, float relZ, boolean cylindrical) {
        if (cylindrical) {
            float horiz = (float) Math.hypot(relX, relZ);
            return Math.max(horiz, Math.abs(relY));
        }
        return (float) Math.sqrt((double) relX * relX + (double) relY * relY + (double) relZ * relZ);
    }

    /**
     * Computes the smooth medium-fog blend factor in {@code [0.0, 1.0]} across {@code [fogStart, fogEnd]},
     * matching vanilla {@code fog.glsl}'s {@code smoothstep(fogStart, fogEnd, distance)} while handling
     * degenerate {@code fogEnd <= fogStart} ranges safely.
     */
    public static float computeMediumFogFactor(float distance, float fogStart, float fogEnd) {
        if (!Float.isFinite(distance) || !Float.isFinite(fogEnd)) {
            return 1.0F;
        }
        if (!Float.isFinite(fogStart) || fogEnd - fogStart <= 1.0E-4F) {
            return distance >= fogEnd ? 1.0F : 0.0F;
        }
        float t = Mth.clamp((distance - fogStart) / (fogEnd - fogStart), 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    /**
     * Attenuates cloud alpha cleanly to {@code 0.0} as {@code mediumFogFactor} approaches {@code 1.0}
     * so clouds dissolve seamlessly behind underwater/medium fog without leaving tinted silhouettes.
     */
    public static float applyMediumFogAlpha(float baseAlpha, float mediumFogFactor) {
        if (!Float.isFinite(baseAlpha) || baseAlpha <= 0.0F) {
            return 0.0F;
        }
        float clampedFog = Float.isFinite(mediumFogFactor) ? Mth.clamp(mediumFogFactor, 0.0F, 1.0F) : 1.0F;
        return baseAlpha * (1.0F - clampedFog);
    }
}
