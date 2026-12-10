package com.encantation.client.render;

import com.encantation.config.EncantationConfig;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GradientCloudMathTest {
    private static final float EPS = 1.0e-5F;

    @Test
    void gradientCloudsDefaultsToEnabled() {
        assertTrue(EncantationConfig.getLocalGradientCloudsEnabled());
    }

    @Test
    void faceShadingIsSoftenedHalfwayTowardCloudColor() {
        assertEquals(1.0F, GradientCloudMath.SHADE_TOP, EPS);
        assertEquals(0.95F, GradientCloudMath.SHADE_WEST_EAST, EPS);
        assertEquals(0.9F, GradientCloudMath.SHADE_NORTH_SOUTH, EPS);
        assertEquals(0.85F, GradientCloudMath.SHADE_BOTTOM, EPS);
    }

    @Test
    void cloudThicknessIsThirtyFivePercentThinnerThanOriginalTwentyBlocks() {
        assertEquals(13.0F, GradientCloudMath.CLOUD_THICKNESS, EPS);
        assertEquals(4.0F, GradientCloudMath.VANILLA_CLOUD_THICKNESS, EPS);
    }

    @Test
    void verticalFadeWhenFarBelowCloudsFadesBottomOpaqueToTopTransparent() {
        float thickness = GradientCloudMath.CLOUD_THICKNESS;
        // Player far below clouds (playerRelY >= +40)
        assertEquals(1.0F, GradientCloudMath.verticalFadeAlpha(0.0F, 80.0F, thickness), EPS);
        assertEquals(0.5F, GradientCloudMath.verticalFadeAlpha(thickness * 0.5F, 80.0F, thickness), EPS);
        assertEquals(0.0F, GradientCloudMath.verticalFadeAlpha(thickness, 80.0F, thickness), EPS);
    }

    @Test
    void verticalFadeWhenFarAboveCloudsFadesTopOpaqueToBottomTransparent() {
        float thickness = GradientCloudMath.CLOUD_THICKNESS;
        // Player far above clouds (playerRelY <= -40)
        assertEquals(0.0F, GradientCloudMath.verticalFadeAlpha(0.0F, -80.0F, thickness), EPS);
        assertEquals(0.5F, GradientCloudMath.verticalFadeAlpha(thickness * 0.5F, -80.0F, thickness), EPS);
        assertEquals(1.0F, GradientCloudMath.verticalFadeAlpha(thickness, -80.0F, thickness), EPS);
    }

    @Test
    void verticalFadeSoftensTowardSolidWhenCameraIsInsideCloudDeck() {
        float thickness = GradientCloudMath.CLOUD_THICKNESS;
        // Right at camera level (playerRelY == 0), fadeIntensity == 0 -> full opacity
        assertEquals(1.0F, GradientCloudMath.verticalFadeAlpha(0.0F, 0.0F, thickness), EPS);
        assertEquals(1.0F, GradientCloudMath.verticalFadeAlpha(thickness, 0.0F, thickness), EPS);

        // Halfway through intensity ramp (playerRelY == 20 -> intensity = 0.5, direction = 1.0)
        assertEquals(0.5F, GradientCloudMath.verticalFadeAlpha(thickness, 20.0F, thickness), EPS);
    }

    @Test
    void distanceFadeStaysCrispNearbyAndDissolvesAtHorizon() {
        assertEquals(1.0F, GradientCloudMath.distanceFadeAlpha(0.0F, 192.0F, 576.0F), EPS);
        assertEquals(1.0F, GradientCloudMath.distanceFadeAlpha(128.0F, 192.0F, 576.0F), EPS);
        assertEquals(1.0F, GradientCloudMath.distanceFadeAlpha(192.0F, 192.0F, 576.0F), EPS);
        assertEquals(0.5F, GradientCloudMath.distanceFadeAlpha(384.0F, 192.0F, 576.0F), EPS);
        assertEquals(0.0F, GradientCloudMath.distanceFadeAlpha(576.0F, 192.0F, 576.0F), EPS);
        assertEquals(0.0F, GradientCloudMath.distanceFadeAlpha(700.0F, 192.0F, 576.0F), EPS);
    }

    @Test
    void cellCoordinateWrappingHandlesNegativeAndOverflowIndices() {
        assertEquals(0, GradientCloudMath.wrapCellCoord(0, 256));
        assertEquals(255, GradientCloudMath.wrapCellCoord(-1, 256));
        assertEquals(0, GradientCloudMath.wrapCellCoord(-256, 256));
        assertEquals(1, GradientCloudMath.wrapCellCoord(257, 256));
    }

    @Test
    void cloudRenderDistanceExtendsToFourTimesRenderDistanceAndFadesSmoothly() {
        // 8 chunks -> 128 blocks -> solid to 409.6 (3.2x), fades to 512 (4x)
        assertEquals(409.6F, GradientCloudMath.cloudFadeStartBlocks(8), EPS);
        assertEquals(512.0F, GradientCloudMath.cloudDistanceBlocks(8), EPS);
        assertEquals(43, GradientCloudMath.cloudGridRadiusForRenderDistance(8));

        // 12 chunks -> 192 blocks -> solid to 614.4 (3.2x), fades to 768 (4x)
        assertEquals(614.4F, GradientCloudMath.cloudFadeStartBlocks(12), EPS);
        assertEquals(768.0F, GradientCloudMath.cloudDistanceBlocks(12), EPS);
        assertEquals(64, GradientCloudMath.cloudGridRadiusForRenderDistance(12));

        // 32 chunks -> 512 blocks -> solid to 1638.4 (3.2x), fades to 2048 (4x)
        assertEquals(1638.4F, GradientCloudMath.cloudFadeStartBlocks(32), EPS);
        assertEquals(2048.0F, GradientCloudMath.cloudDistanceBlocks(32), EPS);
        assertEquals(171, GradientCloudMath.cloudGridRadiusForRenderDistance(32));

        // Client render distance higher than server effective render distance still stays bounded to 4x effective render distance
        assertEquals(640.0F, GradientCloudMath.cloudDistanceBlocks(20, 10), EPS);
        assertEquals(512.0F, GradientCloudMath.cloudFadeStartBlocks(20, 10), EPS);

        // Grid extent always covers or exceeds fadeEnd so clouds never hard-clip at mesh edges
        for (int rd = 2; rd <= 128; rd += 2) {
            float fadeEnd = GradientCloudMath.cloudDistanceBlocks(rd);
            float fadeStart = GradientCloudMath.cloudFadeStartBlocks(rd);
            int radius = GradientCloudMath.cloudGridRadiusForRenderDistance(rd);
            assertTrue(fadeStart < fadeEnd);
            assertTrue(radius * GradientCloudMath.CLOUD_CELL_SIZE >= fadeEnd - EPS);
        }
    }

    @Test
    void highCloudLayerMovesOnePointFiveTimesFasterThanPrimaryLayer() {
        assertEquals(1.5F, GradientCloudMath.HIGH_CLOUD_SPEED_MULTIPLIER, EPS);

        double primaryDrift = GradientCloudMath.cloudDriftBlocks(1000, 0.5F, 1.0F);
        double highDrift = GradientCloudMath.cloudDriftBlocks(1000, 0.5F, GradientCloudMath.HIGH_CLOUD_SPEED_MULTIPLIER);

        assertEquals(primaryDrift * 1.5D, highDrift, 1.0e-3D);
    }

    @Test
    void highCloudSeedIsDeterministicAndDistinctFromBaseSeed() {
        long baseSeed = -227485734L;
        long highSeed = GradientCloudMath.highCloudSeed(baseSeed);

        assertNotEquals(baseSeed, highSeed);
        assertEquals(highSeed, GradientCloudMath.highCloudSeed(baseSeed));
        assertNotEquals(0L, GradientCloudMath.highCloudSeed(0L));
    }

    @Test
    void shouldRenderHighLayerValidatesWorldHeightAbovePrimaryCloudHeight() {
        assertTrue(GradientCloudMath.shouldRenderHighLayer(192.0F, 320.0F));
        assertFalse(GradientCloudMath.shouldRenderHighLayer(Float.NaN, 320.0F));
        assertFalse(GradientCloudMath.shouldRenderHighLayer(192.0F, Float.NaN));
        assertFalse(GradientCloudMath.shouldRenderHighLayer(320.0F, 320.0F));
        assertFalse(GradientCloudMath.shouldRenderHighLayer(320.0F, 256.0F));
    }

    @Test
    void drawHighLayerFirstOrdersBackToFrontAroundLayerMidpoint() {
        // Primary at 192, high at 320 -> midpoint is 256
        // Below both layers: high layer is farther -> draw high first
        assertTrue(GradientCloudMath.drawHighLayerFirst(64.0D, 192.0F, 320.0F));
        assertTrue(GradientCloudMath.drawHighLayerFirst(192.0D, 192.0F, 320.0F));
        // Between layers, lower half (closer to primary, farther from high): draw high first
        assertTrue(GradientCloudMath.drawHighLayerFirst(220.0D, 192.0F, 320.0F));
        assertTrue(GradientCloudMath.drawHighLayerFirst(255.9D, 192.0F, 320.0F));

        // Between layers, upper half (closer to high, farther from primary): draw primary first
        assertFalse(GradientCloudMath.drawHighLayerFirst(256.0D, 192.0F, 320.0F));
        assertFalse(GradientCloudMath.drawHighLayerFirst(290.0D, 192.0F, 320.0F));
        // At and above high layer: primary is farther -> draw primary first
        assertFalse(GradientCloudMath.drawHighLayerFirst(320.0D, 192.0F, 320.0F));
        assertFalse(GradientCloudMath.drawHighLayerFirst(400.0D, 192.0F, 320.0F));
    }

    @Test
    void backFaceCullingStaysEnabledOutsideCloudVolumesAndDisablesForFastOrInsideCloud() {
        float layerY = 192.0F;
        float thickness = GradientCloudMath.CLOUD_THICKNESS;

        // Fast mode: always double-sided so flat cloud plane is visible from both above and below
        assertFalse(GradientCloudMath.shouldEnableBackFaceCulling(false, 64.0D, layerY, thickness, false));
        assertFalse(GradientCloudMath.shouldEnableBackFaceCulling(false, 250.0D, layerY, thickness, false));

        // Fancy mode below or above layer: always back-face culled even if directly beneath/above an occupied cell
        assertTrue(GradientCloudMath.shouldEnableBackFaceCulling(true, 64.0D, layerY, thickness, true));
        assertTrue(GradientCloudMath.shouldEnableBackFaceCulling(true, 190.0D, layerY, thickness, true));
        assertTrue(GradientCloudMath.shouldEnableBackFaceCulling(true, 210.0D, layerY, thickness, true));

        // Fancy mode at cloud altitude in clear air between clouds: still back-face culled
        assertTrue(GradientCloudMath.shouldEnableBackFaceCulling(true, 198.0D, layerY, thickness, false));

        // Fancy mode physically inside an occupied cloud cell: disable culling so inner walls remain visible
        assertFalse(GradientCloudMath.shouldEnableBackFaceCulling(true, 198.0D, layerY, thickness, true));
        assertFalse(GradientCloudMath.shouldEnableBackFaceCulling(true, layerY, layerY, thickness, true));
        assertFalse(GradientCloudMath.shouldEnableBackFaceCulling(true, layerY + thickness, layerY, thickness, true));
    }

    @Test
    void backToFrontGridTraversalVisitsEveryCellOnceInExactPaintersOrder() {
        int radius = 5;
        int side = radius * 2 + 1;
        int totalCells = side * side;
        int[][] visitOrder = new int[side][side];
        for (int[] row : visitOrder) {
            java.util.Arrays.fill(row, -1);
        }

        int[] counter = new int[]{0};
        int[] prevManhattan = new int[]{Integer.MAX_VALUE};
        GradientCloudMath.visitGridBackToFront(radius, (dx, dz) -> {
            assertTrue(dx >= -radius && dx <= radius && dz >= -radius && dz <= radius);
            int ix = dx + radius;
            int iz = dz + radius;
            assertEquals(-1, visitOrder[iz][ix], "Cell (" + dx + "," + dz + ") visited more than once");
            int manhattan = Math.abs(dx) + Math.abs(dz);
            assertTrue(manhattan <= prevManhattan[0], "Traversal must emit farther cells before closer cells");
            prevManhattan[0] = manhattan;
            visitOrder[iz][ix] = counter[0]++;
        });

        assertEquals(totalCells, counter[0]);
        // Center camera cell (0, 0) is emitted strictly last
        assertEquals(totalCells - 1, visitOrder[radius][radius]);

        // Exact Painter's quadrant invariant: whenever cell B lies strictly closer than cell A along the same
        // quadrant rays (|dxB| <= |dxA| and |dzB| <= |dzA|, same signs where non-zero), A must be emitted before B
        for (int dzA = -radius; dzA <= radius; dzA++) {
            for (int dxA = -radius; dxA <= radius; dxA++) {
                int orderA = visitOrder[dzA + radius][dxA + radius];
                if (dxA != 0) {
                    int closerDx = dxA > 0 ? dxA - 1 : dxA + 1;
                    int orderCloserX = visitOrder[dzA + radius][closerDx + radius];
                    assertTrue(orderA < orderCloserX, "Farther X cell must precede closer X cell");
                }
                if (dzA != 0) {
                    int closerDz = dzA > 0 ? dzA - 1 : dzA + 1;
                    int orderCloserZ = visitOrder[closerDz + radius][dxA + radius];
                    assertTrue(orderA < orderCloserZ, "Farther Z cell must precede closer Z cell");
                }
            }
        }
    }

    @Test
    void sortCellIndicesBackToFrontOrdersFarthestAnimatingCellsFirst() {
        int radius = 4;
        int span = radius * 2 + 3;
        int offset = radius + 1;

        int[] indices = new int[]{
                offset * span + offset,                 // (0, 0) -> dist 0
                (offset + 1) * span + (offset + 1),     // (1, 1) -> manhattan 2, distSq 2
                (offset + 4) * span + (offset - 4),     // (-4, 4) -> manhattan 8, distSq 32
                (offset - 2) * span + offset,           // (0, -2) -> manhattan 2, distSq 4
                (offset + 3) * span + (offset + 1)      // (1, 3) -> manhattan 4, distSq 10
        };

        GradientCloudMath.sortCellIndicesBackToFront(indices, indices.length, span, offset);

        int prevManhattan = Integer.MAX_VALUE;
        int prevDistSq = Integer.MAX_VALUE;
        for (int idx : indices) {
            int lz = idx / span;
            int lx = idx - lz * span;
            int dx = lx - offset;
            int dz = lz - offset;
            int manhattan = Math.abs(dx) + Math.abs(dz);
            int distSq = dx * dx + dz * dz;
            assertTrue(manhattan < prevManhattan || (manhattan == prevManhattan && distSq <= prevDistSq));
            prevManhattan = manhattan;
            prevDistSq = distSq;
        }
        // Center (0, 0) ends up last
        assertEquals(offset * span + offset, indices[indices.length - 1]);
    }

    @Test
    void neighborFaceCullingOmitsSharedInternalWallsAndKeepsExteriorWalls() {
        int span = 5;
        boolean[] grid = new boolean[span * span];

        // Single isolated cell at (2, 2): all 4 side faces exposed
        int center = 2 * span + 2;
        grid[center] = true;
        assertEquals(GradientCloudMath.ALL_SIDE_FACES, GradientCloudMath.exposedSideFaceMask(grid, span, center));

        // Add East neighbor at (3, 2): center omits EAST, neighbor omits WEST
        int east = 2 * span + 3;
        grid[east] = true;
        assertEquals(
                GradientCloudMath.FACE_NORTH | GradientCloudMath.FACE_SOUTH | GradientCloudMath.FACE_WEST,
                GradientCloudMath.exposedSideFaceMask(grid, span, center)
        );
        assertEquals(
                GradientCloudMath.FACE_NORTH | GradientCloudMath.FACE_SOUTH | GradientCloudMath.FACE_EAST,
                GradientCloudMath.exposedSideFaceMask(grid, span, east)
        );

        // Surround center on all 4 cardinal sides: center has 0 exposed side faces (zero internal double-blending)
        grid[1 * span + 2] = true; // north
        grid[3 * span + 2] = true; // south
        grid[2 * span + 1] = true; // west
        assertEquals(0, GradientCloudMath.exposedSideFaceMask(grid, span, center));
    }

    @Test
    void highCloudLayerIsLessOpaqueAndHasHalfBaseCoverage() {
        assertTrue(GradientCloudMath.HIGH_CLOUD_ALPHA_MULTIPLIER > 0.0F);
        assertTrue(GradientCloudMath.HIGH_CLOUD_ALPHA_MULTIPLIER < 1.0F);

        assertEquals(0.125D, GradientCloudMath.highCloudCoverage(0.25D), 1.0e-6D);
        assertEquals(0.25D, GradientCloudMath.highCloudCoverage(0.5D), 1.0e-6D);
        assertEquals(0.5D, GradientCloudMath.highCloudCoverage(1.0D), 1.0e-6D);
        assertEquals(1.0D, GradientCloudMath.highCloudCoverage(2.0D), 1.0e-6D);
        assertEquals(0.0D, GradientCloudMath.highCloudCoverage(0.0D), 1.0e-6D);
        assertEquals(0.0D, GradientCloudMath.highCloudCoverage(-0.5D), 1.0e-6D);
        assertEquals(0.0D, GradientCloudMath.highCloudCoverage(Double.NaN), 1.0e-6D);
    }

    @Test
    void sunDirectionMatchesMinecraftSkyCycle() {
        // Noon (timeOfDay == 0.0): sun straight overhead (+Y)
        assertEquals(0.0F, GradientCloudMath.sunDirX(0.0F), EPS);
        assertEquals(1.0F, GradientCloudMath.sunDirY(0.0F), EPS);

        // Sunset (timeOfDay == 0.25): sun at West horizon (-X)
        assertEquals(-1.0F, GradientCloudMath.sunDirX(0.25F), EPS);
        assertEquals(0.0F, GradientCloudMath.sunDirY(0.25F), EPS);

        // Midnight (timeOfDay == 0.5): sun straight below (-Y), moon overhead (+Y)
        assertEquals(0.0F, GradientCloudMath.sunDirX(0.5F), EPS);
        assertEquals(-1.0F, GradientCloudMath.sunDirY(0.5F), EPS);

        // Sunrise (timeOfDay == 0.75): sun at East horizon (+X)
        assertEquals(1.0F, GradientCloudMath.sunDirX(0.75F), EPS);
        assertEquals(0.0F, GradientCloudMath.sunDirY(0.75F), EPS);
    }

    @Test
    void celestialHighlightStrengthRespectsSkyHorizonWeatherAndMoonPhase() {
        // Clear noon: full sun highlight, zero moon highlight
        assertEquals(1.0F, GradientCloudMath.sunHighlightStrength(0.0F, 0.0F, true), EPS);
        assertEquals(0.0F, GradientCloudMath.moonHighlightStrength(0.0F, 0.0F, 1.0F, true), EPS);

        // Clear midnight: zero sun highlight, full moon hits max strength, new moon is barely noticeable
        assertEquals(0.0F, GradientCloudMath.sunHighlightStrength(0.5F, 0.0F, true), EPS);
        float fullMoonStrength = GradientCloudMath.moonHighlightStrength(0.5F, 0.0F, 1.0F, true);
        float gibbousStrength = GradientCloudMath.moonHighlightStrength(0.5F, 0.0F, 0.75F, true);
        float quarterStrength = GradientCloudMath.moonHighlightStrength(0.5F, 0.0F, 0.50F, true);
        float crescentStrength = GradientCloudMath.moonHighlightStrength(0.5F, 0.0F, 0.25F, true);
        float newMoonStrength = GradientCloudMath.moonHighlightStrength(0.5F, 0.0F, 0.0F, true);

        assertEquals(GradientCloudMath.MOON_HIGHLIGHT_MAX_STRENGTH, fullMoonStrength, EPS);
        assertEquals(
                GradientCloudMath.MOON_HIGHLIGHT_MIN_PHASE_FACTOR * GradientCloudMath.MOON_HIGHLIGHT_MAX_STRENGTH,
                newMoonStrength,
                EPS
        );
        assertTrue(newMoonStrength > 0.0F && newMoonStrength < 0.05F);
        assertTrue(newMoonStrength < crescentStrength);
        assertTrue(crescentStrength < quarterStrength);
        assertTrue(quarterStrength < gibbousStrength);
        assertTrue(gibbousStrength < fullMoonStrength);

        // Phase factor clamps out-of-range brightness inputs safely into [MOON_HIGHLIGHT_MIN_PHASE_FACTOR, 1.0]
        assertEquals(GradientCloudMath.MOON_HIGHLIGHT_MIN_PHASE_FACTOR, GradientCloudMath.moonHighlightPhaseFactor(-0.5F), EPS);
        assertEquals(1.0F, GradientCloudMath.moonHighlightPhaseFactor(1.5F), EPS);

        // Rain attenuates both sun and moon highlights smoothly to 0
        assertEquals(0.5F, GradientCloudMath.sunHighlightStrength(0.0F, 0.5F, true), EPS);
        assertEquals(0.0F, GradientCloudMath.sunHighlightStrength(0.0F, 1.0F, true), EPS);
        assertEquals(0.0F, GradientCloudMath.moonHighlightStrength(0.5F, 1.0F, 1.0F, true), EPS);

        // Non-normal skies (e.g., Nether/End) never highlight
        assertEquals(0.0F, GradientCloudMath.sunHighlightStrength(0.0F, 0.0F, false), EPS);
        assertEquals(0.0F, GradientCloudMath.moonHighlightStrength(0.5F, 0.0F, 1.0F, false), EPS);
    }

    @Test
    void celestialHighlightColorsAndAngularCurveMatchDesign() {
        // Sun highlight is a desaturated golden-yellow (R >= G > B), warming at horizon
        float[] noonSun = GradientCloudMath.sunHighlightColor(1.0F);
        float[] horizonSun = GradientCloudMath.sunHighlightColor(0.0F);
        assertTrue(noonSun[0] >= noonSun[1] && noonSun[1] > noonSun[2]);
        assertTrue(horizonSun[1] < noonSun[1] && horizonSun[2] < noonSun[2]);

        // Moon highlight is silver-blue (B > G > R)
        assertTrue(GradientCloudMath.MOON_HIGHLIGHT_B > GradientCloudMath.MOON_HIGHLIGHT_G);
        assertTrue(GradientCloudMath.MOON_HIGHLIGHT_G > GradientCloudMath.MOON_HIGHLIGHT_R);

        // Continuous scattering curve is 0 behind/perpendicular, strictly increasing across (0, 1], and peaks at 1.0
        assertEquals(0.0F, GradientCloudMath.celestialBacklightFactor(-1.0F), EPS);
        assertEquals(0.0F, GradientCloudMath.celestialBacklightFactor(0.0F), EPS);
        float farHalo = GradientCloudMath.celestialBacklightFactor(0.50F);
        float outerHalo = GradientCloudMath.celestialBacklightFactor(0.75F);
        float midHalo = GradientCloudMath.celestialBacklightFactor(0.90F);
        float inner = GradientCloudMath.celestialBacklightFactor(0.98F);
        float peak = GradientCloudMath.celestialBacklightFactor(1.0F);
        assertTrue(farHalo > 0.0F && farHalo < outerHalo);
        assertTrue(outerHalo < midHalo);
        assertTrue(midHalo < inner);
        assertTrue(inner < peak);
        assertEquals(1.0F, peak, EPS);
    }

    @Test
    void cloudDriftBlocksRetainsSubTickPrecisionAtLargeTickCounts() {
        int ticks = 10_000_000;
        double d0 = GradientCloudMath.cloudDriftBlocks(ticks, 0.0F, 1.0F);
        double dHalf = GradientCloudMath.cloudDriftBlocks(ticks, 0.5F, 1.0F);
        double dNext = GradientCloudMath.cloudDriftBlocks(ticks + 1, 0.0F, 1.0F);

        double expectedHalfStep = 0.5D * (double) GradientCloudMath.CLOUD_DRIFT_SPEED;
        assertEquals(expectedHalfStep, dHalf - d0, 1.0e-7D);
        assertEquals(expectedHalfStep, dNext - dHalf, 1.0e-7D);
    }

    @Test
    void sunHighlightColorScratchOverloadMatchesAllocatingOverload() {
        float[] scratch = new float[3];
        for (float sunDirY = -1.0F; sunDirY <= 1.0F; sunDirY += 0.25F) {
            float[] allocated = GradientCloudMath.sunHighlightColor(sunDirY);
            GradientCloudMath.sunHighlightColor(sunDirY, scratch);
            assertEquals(allocated[0], scratch[0], EPS);
            assertEquals(allocated[1], scratch[1], EPS);
            assertEquals(allocated[2], scratch[2], EPS);
        }
    }

    @Test
    void moonHighlightColorTransitionsToRedDuringBloodMoon() {
        float[] normal = GradientCloudMath.moonHighlightColor(0.0F);
        assertEquals(GradientCloudMath.MOON_HIGHLIGHT_R, normal[0], EPS);
        assertEquals(GradientCloudMath.MOON_HIGHLIGHT_G, normal[1], EPS);
        assertEquals(GradientCloudMath.MOON_HIGHLIGHT_B, normal[2], EPS);

        float[] blood = GradientCloudMath.moonHighlightColor(1.0F);
        assertEquals(GradientCloudMath.BLOOD_MOON_HIGHLIGHT_R, blood[0], EPS);
        assertEquals(GradientCloudMath.BLOOD_MOON_HIGHLIGHT_G, blood[1], EPS);
        assertEquals(GradientCloudMath.BLOOD_MOON_HIGHLIGHT_B, blood[2], EPS);
        assertTrue(blood[0] > blood[1] && blood[0] > blood[2]);

        float[] mid = GradientCloudMath.moonHighlightColor(0.5F);
        assertEquals((normal[0] + blood[0]) * 0.5F, mid[0], EPS);
        assertEquals((normal[1] + blood[1]) * 0.5F, mid[1], EPS);
        assertEquals((normal[2] + blood[2]) * 0.5F, mid[2], EPS);

        // Out-of-range intensities clamp safely to [0, 1]
        float[] under = GradientCloudMath.moonHighlightColor(-1.0F);
        float[] over = GradientCloudMath.moonHighlightColor(2.0F);
        assertEquals(normal[0], under[0], EPS);
        assertEquals(blood[0], over[0], EPS);

        float[] scratch = new float[3];
        GradientCloudMath.moonHighlightColor(0.75F, scratch);
        float[] allocated = GradientCloudMath.moonHighlightColor(0.75F);
        assertEquals(allocated[0], scratch[0], EPS);
        assertEquals(allocated[1], scratch[1], EPS);
        assertEquals(allocated[2], scratch[2], EPS);
    }

    @Test
    void cloudTwilightTintWarmsSunwardUndersidesCoolsAntiSolarAndEliminatesFlatGrey() {
        float[] unchanged = new float[3];
        GradientCloudMath.applyCloudTwilightTintInto(
                0.70F, 0.70F, 0.72F,
                0.9F, 0.0F, GradientCloudMath.CLOUD_THICKNESS, 0.5F,
                0.0F,
                0.98F, 0.52F, 0.24F,
                0.18F, 0.16F, 0.36F,
                unchanged
        );
        assertEquals(0.70F, unchanged[0], EPS);
        assertEquals(0.70F, unchanged[1], EPS);
        assertEquals(0.72F, unchanged[2], EPS);

        float[] sunwardBase = new float[3];
        float[] sunwardTop = new float[3];
        float[] antiSolar = new float[3];
        float[] lateralNeutralGreyInput = new float[3];

        GradientCloudMath.applyCloudTwilightTintInto(
                0.65F, 0.65F, 0.68F,
                0.90F, 0.0F, GradientCloudMath.CLOUD_THICKNESS, 0.55F,
                0.95F,
                0.98F, 0.52F, 0.24F,
                0.18F, 0.16F, 0.36F,
                sunwardBase
        );
        GradientCloudMath.applyCloudTwilightTintInto(
                0.65F, 0.65F, 0.68F,
                0.90F, GradientCloudMath.CLOUD_THICKNESS, GradientCloudMath.CLOUD_THICKNESS, 0.55F,
                0.95F,
                0.98F, 0.52F, 0.24F,
                0.18F, 0.16F, 0.36F,
                sunwardTop
        );
        GradientCloudMath.applyCloudTwilightTintInto(
                0.65F, 0.65F, 0.68F,
                -0.90F, GradientCloudMath.CLOUD_THICKNESS * 0.75F, GradientCloudMath.CLOUD_THICKNESS, 0.55F,
                0.95F,
                0.98F, 0.52F, 0.24F,
                0.18F, 0.16F, 0.36F,
                antiSolar
        );
        // Flat grey lateral cloud (sunAlign == 0) picks up chromatic twilight sky ambient instead of staying neutral grey
        GradientCloudMath.applyCloudTwilightTintInto(
                0.38F, 0.38F, 0.38F,
                0.0F, GradientCloudMath.CLOUD_THICKNESS * 0.5F, GradientCloudMath.CLOUD_THICKNESS, 0.50F,
                0.95F,
                0.98F, 0.52F, 0.24F,
                0.28F, 0.20F, 0.42F,
                lateralNeutralGreyInput
        );

        assertTrue(sunwardBase[0] > sunwardBase[2] + 0.30F, "Sunward cloud base should glow warm");
        assertTrue(sunwardBase[0] > sunwardTop[0], "Sunward underside should catch more warm horizon glow than top");
        assertTrue(antiSolar[2] > antiSolar[0], "Anti-solar cloud side should shade cool violet-indigo");
        float lateralChroma = Math.max(lateralNeutralGreyInput[0], Math.max(lateralNeutralGreyInput[1], lateralNeutralGreyInput[2]))
                - Math.min(lateralNeutralGreyInput[0], Math.min(lateralNeutralGreyInput[1], lateralNeutralGreyInput[2]));
        assertTrue(lateralChroma > 0.08F, "Lateral unlit clouds must acquire chromatic twilight ambient, got chroma=" + lateralChroma);
    }

    @Test
    void twilightCloudAerialPerspectiveMeltsIntoHorizonSkyAndCouplesGrazingAlphaFade() {
        // Daytime / deep night (twilightEnvelope == 0): zero aerial blend and untouched alpha scale
        assertEquals(0.0F, GradientCloudMath.cloudAerialPerspectiveBlend(0.85F, 0.03F, 0.0F), EPS);
        assertEquals(1.0F, GradientCloudMath.cloudAerialAlphaScale(0.0F, 0.03F), EPS);

        // Nearby clouds stay crisp; distant grazing-angle clouds strongly blend into horizon sky & attenuate alpha
        float nearAerial = GradientCloudMath.cloudAerialPerspectiveBlend(0.20F, 0.05F, 0.95F);
        float midGrazingAerial = GradientCloudMath.cloudAerialPerspectiveBlend(0.65F, 0.04F, 0.95F);
        float midSteepAerial = GradientCloudMath.cloudAerialPerspectiveBlend(0.65F, 0.35F, 0.95F);
        float farGrazingAerial = GradientCloudMath.cloudAerialPerspectiveBlend(0.92F, 0.03F, 0.95F);

        assertEquals(0.0F, nearAerial, EPS);
        assertTrue(midGrazingAerial > midSteepAerial, "Low grazing-angle horizon clouds should pick up stronger aerial haze");
        assertTrue(farGrazingAerial > 0.85F && farGrazingAerial <= 0.96F);

        // Coupled alpha attenuation drops before CloudFadeStart (3.2x -> distNorm 0.80) so sky-tinted clouds
        // don't punch opaque cutouts out of horizon stars, sun, or moon
        float nearAlpha = GradientCloudMath.cloudAerialAlphaScale(nearAerial, 0.05F);
        float midGrazingAlpha = GradientCloudMath.cloudAerialAlphaScale(midGrazingAerial, 0.04F);
        float midSteepAlpha = GradientCloudMath.cloudAerialAlphaScale(midSteepAerial, 0.35F);
        float farGrazingAlpha = GradientCloudMath.cloudAerialAlphaScale(farGrazingAerial, 0.03F);

        assertEquals(1.0F, nearAlpha, EPS);
        assertTrue(midGrazingAlpha < 0.65F && midGrazingAlpha < midSteepAlpha);
        assertTrue(farGrazingAlpha < 0.15F, "Far grazing twilight cloud alpha should dissolve smoothly before mesh edge");

        // Verify full shading helper blends a flat-grey distant cloud toward the exact directional twilight sky color
        TwilightHorizonMath.MutableTwilightState dusk = new TwilightHorizonMath.MutableTwilightState();
        TwilightHorizonMath.computeInto(0.25F, 0.0F, 0.0F, 0.20D, 0.0F, 1.0D, true, dusk);
        float[] skyHorizon = new float[3];
        TwilightHorizonMath.evaluateSkyDirectionRgb(dusk, 0.24F, 0.28F, 0.40F, -1.0F, 0.03F, 0.0F, skyHorizon);

        float[] farCloudRgb = new float[3];
        GradientCloudMath.applyCloudTwilightShadingInto(
                0.35F, 0.35F, 0.36F,
                GradientCloudMath.SHADE_BOTTOM,
                0.98F, 0.0F, GradientCloudMath.CLOUD_THICKNESS,
                dusk.cloudTwilightStrength, farGrazingAerial,
                dusk.cloudWarmR, dusk.cloudWarmG, dusk.cloudWarmB,
                dusk.cloudCoolR, dusk.cloudCoolG, dusk.cloudCoolB,
                dusk.cloudAmbientR, dusk.cloudAmbientG, dusk.cloudAmbientB,
                dusk.cloudBounceR, dusk.cloudBounceG, dusk.cloudBounceB,
                skyHorizon[0], skyHorizon[1], skyHorizon[2],
                farCloudRgb
        );
        // Distant cloud RGB converges closely toward the bright directional sunset sky (no dark grey silhouette)
        assertTrue(Math.abs(farCloudRgb[0] - skyHorizon[0]) < 0.10F);
        assertTrue(Math.abs(farCloudRgb[1] - skyHorizon[1]) < 0.10F);
        assertTrue(Math.abs(farCloudRgb[2] - skyHorizon[2]) < 0.10F);
    }

    @Test
    void seaLevelSubmergedCameraCullsCloudLayerOnceFogEndDropsAtOrBelowVerticalGap() {
        double cameraY = 62.0D;
        double layerMinY = 192.0D;
        double layerMaxY = 196.0D;

        // Vertical gap is 130 blocks: culled for all fogEnd <= 130 (typical settled underwater fog)
        assertTrue(GradientCloudMath.shouldCullCloudLayerInMediumFog(cameraY, layerMinY, layerMaxY, 48.0F, false));
        assertTrue(GradientCloudMath.shouldCullCloudLayerInMediumFog(cameraY, layerMinY, layerMaxY, 96.0F, false));
        assertTrue(GradientCloudMath.shouldCullCloudLayerInMediumFog(cameraY, layerMinY, layerMaxY, 130.0F, false));
        assertTrue(GradientCloudMath.shouldCullCloudLayerInMediumFog(cameraY, layerMinY, layerMaxY, 0.0F, false));
        assertTrue(GradientCloudMath.shouldCullCloudLayerInMediumFog(cameraY, layerMinY, layerMaxY, -4.0F, false));
        assertTrue(GradientCloudMath.shouldCullCloudLayerInMediumFog(cameraY, layerMinY, layerMaxY, Float.NaN, false));

        // Stays active when fogEnd > 130 (e.g., initial WaterFogTransition frames or very clear water)
        assertFalse(GradientCloudMath.shouldCullCloudLayerInMediumFog(cameraY, layerMinY, layerMaxY, 130.5F, false));
        assertFalse(GradientCloudMath.shouldCullCloudLayerInMediumFog(cameraY, layerMinY, layerMaxY, 220.0F, false));

        // Symmetric check when camera is submerged above a cloud layer (e.g., sky-island lake at Y=250)
        assertTrue(GradientCloudMath.shouldCullCloudLayerInMediumFog(250.0D, layerMinY, layerMaxY, 54.0F, false));
        assertFalse(GradientCloudMath.shouldCullCloudLayerInMediumFog(250.0D, layerMinY, layerMaxY, 60.0F, false));
    }

    @Test
    void lavaAndPowderSnowOpaqueMediaAlwaysCullCloudLayersImmediately() {
        // Culled at sea level, right below clouds, and even when camera is physically inside the cloud band
        assertTrue(GradientCloudMath.shouldCullCloudLayerInMediumFog(62.0D, 192.0D, 205.0D, 500.0F, true));
        assertTrue(GradientCloudMath.shouldCullCloudLayerInMediumFog(190.0D, 192.0D, 205.0D, 500.0F, true));
        assertTrue(GradientCloudMath.shouldCullCloudLayerInMediumFog(198.0D, 192.0D, 205.0D, 500.0F, true));
    }

    @Test
    void mountainLakeNearCloudLayerSmoothlyFadesCloudsAcrossMediumFogRange() {
        // Shallow high-altitude mountain lake at Y=185 just below clouds at Y=192..205
        double cameraY = 185.0D;
        float fogStart = -8.0F;
        float fogEnd = 48.0F;

        assertFalse(GradientCloudMath.shouldCullCloudLayerInMediumFog(cameraY, 192.0D, 205.0D, fogEnd, false),
                "Nearby clouds inside mountain lake FogEnd must not hard-cull");

        float overheadSphereDist = GradientCloudMath.computeMediumFogDistance(0.0F, 7.0F, 0.0F, false);
        float midSphereDist = GradientCloudMath.computeMediumFogDistance(20.0F, 7.0F, 0.0F, false);
        float farSphereDist = GradientCloudMath.computeMediumFogDistance(50.0F, 7.0F, 0.0F, false);

        float overheadFog = GradientCloudMath.computeMediumFogFactor(overheadSphereDist, fogStart, fogEnd);
        float midFog = GradientCloudMath.computeMediumFogFactor(midSphereDist, fogStart, fogEnd);
        float farFog = GradientCloudMath.computeMediumFogFactor(farSphereDist, fogStart, fogEnd);

        assertTrue(overheadFog > 0.0F && overheadFog < 0.35F, "Overhead clouds should remain faintly visible in shallow clear water");
        assertTrue(midFog > overheadFog && midFog < 1.0F, "Medium fog factor must ramp smoothly with distance");
        assertEquals(1.0F, farFog, EPS, "Clouds at or past FogEnd must reach full medium fog");

        float overheadAlpha = GradientCloudMath.applyMediumFogAlpha(0.95F, overheadFog);
        float midAlpha = GradientCloudMath.applyMediumFogAlpha(0.95F, midFog);
        float farAlpha = GradientCloudMath.applyMediumFogAlpha(0.95F, farFog);
        assertTrue(overheadAlpha > midAlpha && midAlpha > 0.0F);
        assertEquals(0.0F, farAlpha, EPS, "Cloud alpha must dissolve completely to 0 at FogEnd");

        // Verify cylindrical distance metric and degenerate fogEnd <= fogStart handling
        assertEquals(20.0F, GradientCloudMath.computeMediumFogDistance(12.0F, 7.0F, 16.0F, true), EPS);
        assertEquals(30.0F, GradientCloudMath.computeMediumFogDistance(12.0F, -30.0F, 16.0F, true), EPS);
        assertEquals(0.0F, GradientCloudMath.computeMediumFogFactor(10.0F, 20.0F, 20.0F), EPS);
        assertEquals(1.0F, GradientCloudMath.computeMediumFogFactor(20.0F, 20.0F, 20.0F), EPS);
        assertEquals(1.0F, GradientCloudMath.computeMediumFogFactor(25.0F, 30.0F, 20.0F), EPS);

        // Open-air baseline (mediumFogFactor = 0.0) leaves cloud alpha completely untouched
        assertEquals(0.95F, GradientCloudMath.applyMediumFogAlpha(0.95F, 0.0F), EPS);
    }
}
