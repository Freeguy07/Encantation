package com.encantation.fog;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DistantWaterOpacityMathTest {

    private static final int VANILLA_OCEAN_TINT = 0x3F76E4;
    private static final int WARM_OCEAN_TINT = 0x43D5EE;
    private static final int BLOOD_MOON_WATER_TINT = 0x5A0D10;

    @Test
    void seabedWaterOpacityMatchesExactTerrainFogCurveForSphereAndCylinder() {
        float fogStart = 88.0F;
        float fogEnd = 160.0F;

        // Whenever seabedFogDist <= fogStart, water opacity is strictly 0.0 (nearby reefs/beaches stay clear)
        assertEquals(0.0F, DistantWaterOpacityMath.computeSeabedWaterOpacity(
                0.0F, -2.0F, 40.0F, fogStart, fogEnd, FogShapeMode.SPHERE, false, 1.0F, 1.0F), 1.0E-6F);
        assertEquals(0.0F, DistantWaterOpacityMath.computeSeabedWaterOpacity(
                88.0F, 0.0F, 0.0F, fogStart, fogEnd, FogShapeMode.SPHERE, false, 1.0F, 1.0F), 1.0E-6F);
        assertEquals(0.0F, DistantWaterOpacityMath.computeSeabedWaterOpacity(
                88.0F, -25.0F, 0.0F, fogStart, fogEnd, FogShapeMode.CYLINDER, false, 1.0F, 1.0F), 1.0E-6F);

        // Monotonic exact match with ScreenSpaceHorizonFogMath.computeFogFactor across (fogStart, fogEnd)
        float prevSphere = 0.0F;
        float prevCylinder = 0.0F;
        for (float d = 88.0F; d <= 160.0F; d += 4.0F) {
            float dy = -30.0F;
            float sphereDist = ScreenSpaceHorizonFogMath.computeFogDistance(d, dy, 0.0F, FogShapeMode.SPHERE);
            float expectedSphere = ScreenSpaceHorizonFogMath.computeFogFactor(sphereDist, fogStart, fogEnd);
            float actualSphere = DistantWaterOpacityMath.computeSeabedWaterOpacity(
                    d, dy, 0.0F, fogStart, fogEnd, FogShapeMode.SPHERE, false, 1.0F, 1.0F);
            assertEquals(expectedSphere, actualSphere, 1.0E-6F);
            assertTrue(actualSphere >= prevSphere - 1.0E-6F);
            prevSphere = actualSphere;

            float cylDist = ScreenSpaceHorizonFogMath.computeFogDistance(d, dy, 0.0F, FogShapeMode.CYLINDER);
            float expectedCyl = ScreenSpaceHorizonFogMath.computeFogFactor(cylDist, fogStart, fogEnd);
            float actualCyl = DistantWaterOpacityMath.computeSeabedWaterOpacity(
                    d, dy, 0.0F, fogStart, fogEnd, FogShapeMode.CYLINDER, false, 1.0F, 1.0F);
            assertEquals(expectedCyl, actualCyl, 1.0E-6F);
            assertTrue(actualCyl >= prevCylinder - 1.0E-6F);
            prevCylinder = actualCyl;
        }

        // SPHERE vs CYLINDER difference: at (horiz=96, dy=-40), sphereDist=104 > cylDist=96
        float sphereOpacity = DistantWaterOpacityMath.computeSeabedWaterOpacity(
                96.0F, -40.0F, 0.0F, fogStart, fogEnd, FogShapeMode.SPHERE, false, 1.0F, 1.0F);
        float cylinderOpacity = DistantWaterOpacityMath.computeSeabedWaterOpacity(
                96.0F, -40.0F, 0.0F, fogStart, fogEnd, FogShapeMode.CYLINDER, false, 1.0F, 1.0F);
        assertTrue(sphereOpacity > cylinderOpacity && cylinderOpacity > 0.0F);

        // At seabedFogDist >= fogEnd, reaches 1.0 for both shapes
        assertEquals(1.0F, DistantWaterOpacityMath.computeSeabedWaterOpacity(
                160.0F, -10.0F, 0.0F, fogStart, fogEnd, FogShapeMode.SPHERE, false, 1.0F, 1.0F), 1.0E-6F);
        assertEquals(1.0F, DistantWaterOpacityMath.computeSeabedWaterOpacity(
                160.0F, -10.0F, 0.0F, fogStart, fogEnd, FogShapeMode.CYLINDER, false, 1.0F, 1.0F), 1.0E-6F);
        assertEquals(1.0F, DistantWaterOpacityMath.computeSeabedWaterOpacity(
                220.0F, -15.0F, 0.0F, fogStart, fogEnd, FogShapeMode.CYLINDER, false, 1.0F, 1.0F), 1.0E-6F);

        // Degenerate fogEnd <= fogStart stays safe and matches computeFogFactor step behavior
        assertEquals(0.0F, DistantWaterOpacityMath.computeSeabedWaterOpacity(
                79.0F, 80.0F, 80.0F, false, 1.0F, 1.0F), 1.0E-6F);
        assertEquals(1.0F, DistantWaterOpacityMath.computeSeabedWaterOpacity(
                80.0F, 80.0F, 80.0F, false, 1.0F, 1.0F), 1.0E-6F);
        assertEquals(0.0F, DistantWaterOpacityMath.computeSeabedWaterOpacity(
                Float.NaN, fogStart, fogEnd, false, 1.0F, 1.0F), 1.0E-6F);
    }

    @Test
    void seaLevelGrazingAndChunkEdgeVoidAndTighterWeatherFogSyncAutomatically() {
        float clearStart = 105.6F;
        float clearEnd = 192.0F;

        // Sea-level grazing ray: water surface is only 3.0 blocks ahead (well inside fogStart),
        // but the ray hits distant underwater seabed/kelp at seabedFogDist >= fogEnd -> 1.0 * skyExposure
        float skyExposure = 0.85F;
        float seaLevelOpacity = DistantWaterOpacityMath.computeSeabedWaterOpacity(
                195.0F, -12.0F, 0.0F, clearStart, clearEnd, FogShapeMode.SPHERE, false, 1.0F, skyExposure);
        assertEquals(skyExposure, seaLevelOpacity, 1.0E-6F);

        // Chunk-edge sky/void behind water (opaqueDepth >= 0.99999) evaluates to 1.0 * skyExposure
        assertEquals(1.0F, DistantWaterOpacityMath.computeSeabedWaterOpacity(
                3.0F, clearStart, clearEnd, true, 1.0F, 1.0F), 1.0E-6F);
        assertEquals(skyExposure, DistantWaterOpacityMath.computeSeabedWaterOpacity(
                0.0F, 0.0F, 0.0F, clearStart, clearEnd, FogShapeMode.CYLINDER, true, 1.0F, skyExposure), 1.0E-6F);

        // Tighter FogControlManager distances (morning mist / storm fog) automatically pull water opacity closer
        float clearMidOcean = DistantWaterOpacityMath.computeSeabedWaterOpacity(
                60.0F, -8.0F, 0.0F, clearStart, clearEnd, FogShapeMode.SPHERE, false, 1.0F, 1.0F);
        float mistMidOcean = DistantWaterOpacityMath.computeSeabedWaterOpacity(
                60.0F, -8.0F, 0.0F, 24.0F, 72.0F, FogShapeMode.SPHERE, false, 1.0F, 1.0F);
        assertEquals(0.0F, clearMidOcean, 1.0E-6F);
        assertTrue(mistMidOcean > 0.80F && mistMidOcean <= 1.0F,
                "Expected morning mist/storm fog to pull water opacity closer, got " + mistMidOcean);

        // Vertical glass pane (horizontalMask == 0) and underground caves (skyExposure == 0) stay untouched
        assertEquals(0.0F, DistantWaterOpacityMath.computeSeabedWaterOpacity(
                200.0F, -10.0F, 0.0F, clearStart, clearEnd, FogShapeMode.SPHERE, false, 0.0F, 1.0F), 1.0E-6F);
        assertEquals(0.0F, DistantWaterOpacityMath.computeSeabedWaterOpacity(
                200.0F, -10.0F, 0.0F, clearStart, clearEnd, FogShapeMode.SPHERE, true, 0.0F, 1.0F), 1.0E-6F);
        assertEquals(0.0F, DistantWaterOpacityMath.computeSeabedWaterOpacity(
                200.0F, -10.0F, 0.0F, clearStart, clearEnd, FogShapeMode.SPHERE, true, 1.0F, 0.0F), 1.0E-6F);
    }

    @Test
    void grazingFresnelIsRestrainedAndZeroInMatteMode() {
        // Matte vanilla mode (fresnelStrength == 0)
        assertEquals(0.0F, DistantWaterOpacityMath.grazingFresnelFactor(0.0F, 0.0F), 1.0E-6F);
        assertEquals(0.0F, DistantWaterOpacityMath.grazingFresnelFactor(0.1F, 0.0F), 1.0E-6F);

        // Straight down (absViewDirY == 1.0) has zero Fresnel
        assertEquals(0.0F, DistantWaterOpacityMath.grazingFresnelFactor(1.0F, 1.0F), 1.0E-6F);

        // Grazing angle bounded at MAX_FRESNEL_REFLECTANCE (0.45) at full strength
        float maxGrazing = DistantWaterOpacityMath.grazingFresnelFactor(0.0F, 1.0F);
        assertEquals(DistantWaterOpacityMath.MAX_FRESNEL_REFLECTANCE, maxGrazing, 1.0E-5F);

        // Default strength (0.50) produces subtle half-max grazing tint
        float defaultGrazing = DistantWaterOpacityMath.grazingFresnelFactor(0.05F, (float) DistantWaterOpacityMath.DEFAULT_FRESNEL_STRENGTH);
        assertTrue(defaultGrazing > 0.10F && defaultGrazing < 0.25F);

        // Monotonically increases as viewing angle becomes shallower
        float steep = DistantWaterOpacityMath.grazingFresnelFactor(0.75F, 1.0F);
        float medium = DistantWaterOpacityMath.grazingFresnelFactor(0.35F, 1.0F);
        float shallow = DistantWaterOpacityMath.grazingFresnelFactor(0.08F, 1.0F);
        assertTrue(steep < medium && medium < shallow && shallow <= DistantWaterOpacityMath.MAX_FRESNEL_REFLECTANCE);
    }

    @Test
    void deepWaterBodyColorTracksTimeOfDayMoonPhaseWeatherBloodMoonAndNightVision() {
        float[] midday = new float[3];
        DistantWaterOpacityMath.computeDeepWaterBodyColorInto(
                VANILLA_OCEAN_TINT, 1.0F, 1.0F, 0.0F, 0.0F, 0.0F, 0.0F, 1.0F, 0.0F, midday
        );
        // Deep blue vanilla ocean tone (B > G > R)
        assertTrue(midday[2] > midday[1] && midday[1] > midday[0]);
        assertTrue(midday[2] > 0.45F && midday[2] < 0.65F);

        // Warm ocean preserves turquoise brightness
        float[] warm = new float[3];
        DistantWaterOpacityMath.computeDeepWaterBodyColorInto(
                WARM_OCEAN_TINT, 1.0F, 1.0F, 0.0F, 0.0F, 0.0F, 0.0F, 1.0F, 0.0F, warm
        );
        assertTrue(warm[1] > midday[1] * 1.4F && warm[2] > warm[0] * 2.0F);

        // Midnight full moon is deep dark navy
        float[] fullMoonNight = new float[3];
        DistantWaterOpacityMath.computeDeepWaterBodyColorInto(
                VANILLA_OCEAN_TINT, 0.20F, 1.0F, 0.0F, 0.0F, 0.0F, 0.0F, 1.0F, 0.0F, fullMoonNight
        );
        assertTrue(fullMoonNight[2] < midday[2] * 0.30F);
        assertTrue(fullMoonNight[2] > fullMoonNight[0]);

        // Midnight new moon is near-black charcoal-navy (never glowing blue)
        float[] newMoonNight = new float[3];
        DistantWaterOpacityMath.computeDeepWaterBodyColorInto(
                VANILLA_OCEAN_TINT, 0.20F, 0.15F, 0.0F, 0.0F, 0.0F, 0.0F, 1.0F, 0.0F, newMoonNight
        );
        assertTrue(newMoonNight[2] < fullMoonNight[2] * 0.40F);
        assertTrue(newMoonNight[2] < 0.05F);

        // Night Vision lifts pitch-dark new moon ocean gently
        float[] nightVision = new float[3];
        DistantWaterOpacityMath.computeDeepWaterBodyColorInto(
                VANILLA_OCEAN_TINT, 0.20F, 0.15F, 0.0F, 0.0F, 0.0F, 1.0F, 1.0F, 0.0F, nightVision
        );
        assertTrue(nightVision[2] > newMoonNight[2] * 4.0F);

        // Blood Moon preserves deep crimson water tint without adding blue
        float[] bloodMoon = new float[3];
        DistantWaterOpacityMath.computeDeepWaterBodyColorInto(
                BLOOD_MOON_WATER_TINT, 0.35F, 0.85F, 0.0F, 0.0F, 1.0F, 0.0F, 1.0F, 0.0F, bloodMoon
        );
        assertTrue(bloodMoon[0] > bloodMoon[1] * 2.5F && bloodMoon[0] > bloodMoon[2] * 2.0F);

        // Heavy rain subtly desaturates and dims clear ocean color
        float[] storm = new float[3];
        DistantWaterOpacityMath.computeDeepWaterBodyColorInto(
                VANILLA_OCEAN_TINT, 1.0F, 1.0F, 1.0F, 1.0F, 0.0F, 0.0F, 1.0F, 0.0F, storm
        );
        float middaySpread = midday[2] - midday[0];
        float stormSpread = storm[2] - storm[0];
        assertTrue(stormSpread < middaySpread * 0.75F);
        assertTrue(storm[2] < midday[2]);

        // Void scale 0 produces black
        float[] voidRgb = new float[3];
        DistantWaterOpacityMath.computeDeepWaterBodyColorInto(
                VANILLA_OCEAN_TINT, 1.0F, 1.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, voidRgb
        );
        assertEquals(0.0F, voidRgb[0], 1.0E-6F);
        assertEquals(0.0F, voidRgb[1], 1.0E-6F);
        assertEquals(0.0F, voidRgb[2], 1.0E-6F);
    }

    @Test
    void compositeMirrorBlendsBodyAndSkyReflectionCleanly() {
        float[] out = new float[3];

        // Zero opacity leaves scene untouched
        DistantWaterOpacityMath.evaluateWaterSurfaceCompositeInto(
                0.20F, 0.60F, 0.30F,
                0.13F, 0.25F, 0.52F,
                0.95F, 0.50F, 0.25F,
                0.0F, 0.25F, 1.0F,
                out
        );
        assertEquals(0.20F, out[0], 1.0E-5F);
        assertEquals(0.60F, out[1], 1.0E-5F);
        assertEquals(0.30F, out[2], 1.0E-5F);

        // Full opacity with matte fresnel=0 matches body color exactly
        DistantWaterOpacityMath.evaluateWaterSurfaceCompositeInto(
                0.20F, 0.60F, 0.30F,
                0.13F, 0.25F, 0.52F,
                0.95F, 0.50F, 0.25F,
                1.0F, 0.0F, 1.0F,
                out
        );
        assertEquals(0.13F, out[0], 1.0E-5F);
        assertEquals(0.25F, out[1], 1.0E-5F);
        assertEquals(0.52F, out[2], 1.0E-5F);

        // Grazing twilight sky reflection softly warms the water surface
        float[] reflected = new float[3];
        DistantWaterOpacityMath.evaluateWaterSurfaceCompositeInto(
                0.20F, 0.60F, 0.30F,
                0.13F, 0.25F, 0.52F,
                0.95F, 0.50F, 0.25F,
                1.0F, 0.22F, 1.0F,
                reflected
        );
        assertTrue(reflected[0] > out[0] + 0.15F && reflected[0] < 0.45F);
        assertTrue(reflected[2] < out[2]);

        // directionalWeight=0 suppresses sky reflection
        float[] mutedDir = new float[3];
        DistantWaterOpacityMath.evaluateWaterSurfaceCompositeInto(
                0.20F, 0.60F, 0.30F,
                0.13F, 0.25F, 0.52F,
                0.95F, 0.50F, 0.25F,
                1.0F, 0.22F, 0.0F,
                mutedDir
        );
        assertEquals(0.13F, mutedDir[0], 1.0E-5F);
        assertEquals(0.25F, mutedDir[1], 1.0E-5F);
        assertEquals(0.52F, mutedDir[2], 1.0E-5F);
    }

    @Test
    void fogControlSettingsGatesDistantWaterOpacityAndClampsFresnel() {
        FogControlSettings defaults = FogControlSettings.DEFAULT;
        assertTrue(defaults.isDistantWaterOpacityActive());
        assertEquals(DistantWaterOpacityMath.DEFAULT_FRESNEL_STRENGTH, defaults.distantWaterFresnelStrength(), 1.0E-6D);

        assertFalse(defaults.withDistantWaterOpacityEnabled(false).isDistantWaterOpacityActive());
        assertFalse(defaults.withScreenSpaceHorizonFogEnabled(false).isDistantWaterOpacityActive());
        assertFalse(defaults.withEnabled(false).isDistantWaterOpacityActive());

        assertEquals(0.0D, defaults.withDistantWaterFresnelStrength(-0.5D).distantWaterFresnelStrength(), 1.0E-6D);
        assertEquals(1.0D, defaults.withDistantWaterFresnelStrength(2.5D).distantWaterFresnelStrength(), 1.0E-6D);
        assertEquals(
                DistantWaterOpacityMath.DEFAULT_FRESNEL_STRENGTH,
                defaults.withDistantWaterFresnelStrength(Double.NaN).distantWaterFresnelStrength(),
                1.0E-6D
        );
    }
}
