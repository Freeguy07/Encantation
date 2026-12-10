package com.encantation.fog;

import com.encantation.client.render.TwilightHorizonMath;
import com.encantation.weather.HighAltitudeWeatherHelper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScreenSpaceHorizonFogMathTest {
    private static final float EPS = 1.0E-4F;

    @Test
    void activationMatrixEnforcesEverySafetyGuardAndFallback() {
        FogControlSettings defaults = FogControlSettings.DEFAULT;

        // Baseline Overworld open air with everything valid -> active
        assertTrue(ScreenSpaceHorizonFogMath.isPostPassActive(
                true, FogEnvironment.TERRAIN, defaults, false, false, false, 12, true
        ));

        // Non-Overworld dimensions fall back
        assertFalse(ScreenSpaceHorizonFogMath.isPostPassActive(
                false, FogEnvironment.TERRAIN, defaults, false, false, false, 12, true
        ));

        // Non-open-air environments (water, nether, end, null for lava/powder snow) fall back
        assertFalse(ScreenSpaceHorizonFogMath.isPostPassActive(
                true, FogEnvironment.WATER, defaults, false, false, false, 12, true
        ));
        assertFalse(ScreenSpaceHorizonFogMath.isPostPassActive(
                true, FogEnvironment.NETHER, defaults, false, false, false, 12, true
        ));
        assertFalse(ScreenSpaceHorizonFogMath.isPostPassActive(
                true, FogEnvironment.END, defaults, false, false, false, 12, true
        ));
        assertFalse(ScreenSpaceHorizonFogMath.isPostPassActive(
                true, null, defaults, false, false, false, 12, true
        ));

        // FogControl disabled or screen-space toggle disabled falls back
        assertFalse(ScreenSpaceHorizonFogMath.isPostPassActive(
                true, FogEnvironment.TERRAIN, defaults.withEnabled(false), false, false, false, 12, true
        ));
        assertFalse(ScreenSpaceHorizonFogMath.isPostPassActive(
                true, FogEnvironment.TERRAIN, defaults.withScreenSpaceHorizonFogEnabled(false), false, false, false, 12, true
        ));
        assertFalse(ScreenSpaceHorizonFogMath.isPostPassActive(
                true, FogEnvironment.TERRAIN, null, false, false, false, 12, true
        ));

        // Blindness / Darkness, Fabulous transparency, Iris/Oculus shaderpack, tiny render distance, unready shader
        assertFalse(ScreenSpaceHorizonFogMath.isPostPassActive(
                true, FogEnvironment.TERRAIN, defaults, true, false, false, 12, true
        ));
        assertFalse(ScreenSpaceHorizonFogMath.isPostPassActive(
                true, FogEnvironment.TERRAIN, defaults, false, true, false, 12, true
        ));
        assertFalse(ScreenSpaceHorizonFogMath.isPostPassActive(
                true, FogEnvironment.TERRAIN, defaults, false, false, true, 12, true
        ));
        assertFalse(ScreenSpaceHorizonFogMath.isPostPassActive(
                true, FogEnvironment.TERRAIN, defaults, false, false, false, 3, true
        ));
        assertFalse(ScreenSpaceHorizonFogMath.isPostPassActive(
                true, FogEnvironment.TERRAIN, defaults, false, false, false, 12, false
        ));
    }

    @Test
    void caveSkyExposureOnlyMutesDeepCavesAndPreservesIndoorWindows() {
        // Deep cave (skyLight = 0) -> 0.0 (pure cave BaseFogColor)
        assertEquals(0.0F, ScreenSpaceHorizonFogMath.caveSkyExposure(0.0F), EPS);
        assertEquals(0.0F, ScreenSpaceHorizonFogMath.caveSkyExposure(-1.0F), EPS);

        // Cave mouth (skyLight = 1..2) transitions smoothly
        float light1 = ScreenSpaceHorizonFogMath.caveSkyExposure(1.0F);
        float light2 = ScreenSpaceHorizonFogMath.caveSkyExposure(2.0F);
        assertTrue(light1 > 0.05F && light1 < light2);
        assertTrue(light2 > 0.35F && light2 < 0.65F);

        // Under a roof/porch or looking through a house window (skyLight = 4..5) -> ~1.0 (not muted)
        assertTrue(ScreenSpaceHorizonFogMath.caveSkyExposure(4.0F) > 0.99F);
        assertEquals(1.0F, ScreenSpaceHorizonFogMath.caveSkyExposure(5.0F), EPS);
        assertEquals(1.0F, ScreenSpaceHorizonFogMath.caveSkyExposure(15.0F), EPS);
    }

    @Test
    void cloudyAndRainySunsetsNeverDoubleDampAndMatchSkyDomeSeamlesslyAtHorizon() {
        TwilightHorizonMath.MutableTwilightState clearDusk = new TwilightHorizonMath.MutableTwilightState();
        TwilightHorizonMath.computeInto(0.25F, 0.0F, 0.0F, 0.25D, 0.0F, 1.0D, true, clearDusk);

        TwilightHorizonMath.MutableTwilightState rainyDusk = new TwilightHorizonMath.MutableTwilightState();
        TwilightHorizonMath.computeInto(0.25F, 1.0F, 0.0F, 0.95D, 0.0F, 1.0D, true, rainyDusk);

        TwilightHorizonMath.MutableTwilightState stormyDusk = new TwilightHorizonMath.MutableTwilightState();
        TwilightHorizonMath.computeInto(0.25F, 1.0F, 1.0F, 1.0D, 0.0F, 1.0D, true, stormyDusk);

        ScreenSpaceHorizonFogMath.MutablePostPassParams params = new ScreenSpaceHorizonFogMath.MutablePostPassParams();
        float baseR = 0.24F, baseG = 0.27F, baseB = 0.34F;

        for (Object[] scenario : new Object[][]{
                {clearDusk, 0.0F, 0.0F},
                {rainyDusk, 1.0F, 0.0F},
                {stormyDusk, 1.0F, 1.0F}
        }) {
            TwilightHorizonMath.MutableTwilightState tw = (TwilightHorizonMath.MutableTwilightState) scenario[0];
            float rain = (Float) scenario[1];
            float thunder = (Float) scenario[2];

            ScreenSpaceHorizonFogMath.computePostPassParamsInto(
                    TimeOfDayFogSettings.DEFAULT,
                    12000.0D,
                    tw.envelope,
                    true,
                    rain,
                    thunder,
                    true,
                    70.0F,
                    HighAltitudeWeatherHelper.OVERWORLD_CLOUD_HEIGHT,
                    320,
                    15.0F,
                    1.0F,
                    0.0F,
                    params
            );

            // Outdoors with no void/boss attenuation, directionalWeight remains 1.0 (no double-damping of rain/clouds)
            assertEquals(1.0F, params.directionalWeight, EPS);

            // At fogFactor = 1.0 (horizon silhouette touching sky dome), pixel fog matches twilight_horizon.fsh exactly
            float[] skyRgb = new float[3];
            float[] fogRgb = new float[3];
            for (float[] dir : new float[][]{{-1.0F, 0.04F, 0.0F}, {1.0F, 0.04F, 0.0F}, {0.0F, 0.04F, 1.0F}}) {
                TwilightHorizonMath.evaluateSkyDirectionRgb(tw, baseR, baseG, baseB, dir[0], dir[1], dir[2], skyRgb);
                ScreenSpaceHorizonFogMath.evaluatePixelFogColorInto(
                        tw, baseR, baseG, baseB,
                        params.directionalWeight, params.morningMistDiffusion, params.stormHazeDiffusion,
                        1.0F, dir[0], dir[1], dir[2], fogRgb
                );
                assertEquals(skyRgb[0], fogRgb[0], EPS);
                assertEquals(skyRgb[1], fogRgb[1], EPS);
                assertEquals(skyRgb[2], fogRgb[2], EPS);
            }
        }
    }

    @Test
    void morningMistDiffusesMidRangeSunriseSoftlyAndConvergesToHorizonSeamlessly() {
        TimeOfDayFogSettings tod = TimeOfDayFogSettings.DEFAULT;

        // Sunrise tick 0: strong morning mist diffusion
        float atSunrise = ScreenSpaceHorizonFogMath.morningMistDiffusion(tod, 0.0D, 0.9F, 0.0F);
        // Mid-morning tick 1000: tapering morning mist
        float midMorning = ScreenSpaceHorizonFogMath.morningMistDiffusion(tod, 1000.0D, 0.5F, 0.0F);
        // After morning fade (tick 2500+) and noon (tick 6000) and midnight (tick 18000): zero
        float afterMorning = ScreenSpaceHorizonFogMath.morningMistDiffusion(tod, 2500.0D, 0.5F, 0.0F);
        float noon = ScreenSpaceHorizonFogMath.morningMistDiffusion(tod, 6000.0D, 0.5F, 0.0F);
        float midnight = ScreenSpaceHorizonFogMath.morningMistDiffusion(tod, 18000.0D, 0.5F, 0.0F);

        assertTrue(atSunrise > 0.50F);
        assertTrue(midMorning > 0.05F && midMorning < atSunrise);
        assertEquals(0.0F, afterMorning, EPS);
        assertEquals(0.0F, noon, EPS);
        assertEquals(0.0F, midnight, EPS);

        // Disabled TOD or zero softness or zero negative offset disables morning mist diffusion
        assertEquals(0.0F, ScreenSpaceHorizonFogMath.morningMistDiffusion(tod.withEnabled(false), 0.0D, 0.9F, 0.0F), EPS);
        assertEquals(0.0F, ScreenSpaceHorizonFogMath.morningMistDiffusion(tod.withMorningMistSoftness(0.0D), 0.0D, 0.9F, 0.0F), EPS);
        assertEquals(0.0F, ScreenSpaceHorizonFogMath.morningMistDiffusion(
                new TimeOfDayFogSettings(true, 0.0D, 0.0D, 0.65D), 0.0D, 0.9F, 0.0F
        ), EPS);

        // Verify mid-range sunrise mist stays warm sunward (+X East) and cool anti-solar (-X West),
        // while softening contrast compared to crisp clear sunrise
        TwilightHorizonMath.MutableTwilightState dawn = new TwilightHorizonMath.MutableTwilightState();
        TwilightHorizonMath.computeInto(0.75F, 0.0F, 0.0F, 0.25D, 0.0F, 1.0D, true, dawn);

        float baseR = 0.45F, baseG = 0.52F, baseB = 0.66F;
        float[] eastMist = new float[3];
        float[] westMist = new float[3];
        ScreenSpaceHorizonFogMath.evaluatePixelFogColorInto(
                dawn, baseR, baseG, baseB, 1.0F, atSunrise, 0.0F, 0.45F, 1.0F, 0.02F, 0.0F, eastMist
        );
        ScreenSpaceHorizonFogMath.evaluatePixelFogColorInto(
                dawn, baseR, baseG, baseB, 1.0F, atSunrise, 0.0F, 0.45F, -1.0F, 0.02F, 0.0F, westMist
        );
        // Sunward East morning mist is warmer (R > B); anti-solar West mist is cooler (B > R)
        assertTrue(eastMist[0] > eastMist[2]);
        assertTrue(westMist[2] > westMist[0]);

        // At fogFactor = 1.0, exact sky-dome parity holds with zero seam
        float[] skyEast = new float[3];
        float[] horizonEast = new float[3];
        TwilightHorizonMath.evaluateSkyDirectionRgb(dawn, baseR, baseG, baseB, 1.0F, 0.02F, 0.0F, skyEast);
        ScreenSpaceHorizonFogMath.evaluatePixelFogColorInto(
                dawn, baseR, baseG, baseB, 1.0F, atSunrise, 0.0F, 1.0F, 1.0F, 0.02F, 0.0F, horizonEast
        );
        assertEquals(skyEast[0], horizonEast[0], EPS);
        assertEquals(skyEast[1], horizonEast[1], EPS);
        assertEquals(skyEast[2], horizonEast[2], EPS);
    }

    @Test
    void stormHazeRespectsHighAltitudeWeatherBands() {
        float cloudY = HighAltitudeWeatherHelper.OVERWORLD_CLOUD_HEIGHT;
        int maxBuildY = 320;

        // Dry weather (clear or cloudy): zero precipitation haze
        assertEquals(0.0F, ScreenSpaceHorizonFogMath.stormHazeDiffusion(0.0F, 0.0F, true, 70.0F, cloudY, maxBuildY), EPS);

        // Rain below cloud deck vs high-altitude snowstorm above clouds vs clear sky above maxBuildHeight
        float belowClouds = ScreenSpaceHorizonFogMath.stormHazeDiffusion(1.0F, 0.0F, true, 70.0F, cloudY, maxBuildY);
        float snowstormAboveClouds = ScreenSpaceHorizonFogMath.stormHazeDiffusion(1.0F, 0.0F, true, 240.0F, cloudY, maxBuildY);
        float aboveBuildLimit = ScreenSpaceHorizonFogMath.stormHazeDiffusion(1.0F, 1.0F, true, 325.0F, cloudY, maxBuildY);

        assertTrue(belowClouds > 0.35F);
        assertTrue(snowstormAboveClouds > belowClouds);
        assertEquals(0.0F, aboveBuildLimit, EPS);
    }

    @Test
    void downwardHorizonPitchClampsToExactHorizonAndMatchesSkyColorAcrossOceanRays() {
        // Above horizon is preserved identically; all downward rays clamp cleanly to exact y = 0
        assertEquals(0.0F, ScreenSpaceHorizonFogMath.mapHorizonPitchY(0.0F), EPS);
        assertEquals(0.25F, ScreenSpaceHorizonFogMath.mapHorizonPitchY(0.25F), EPS);
        assertEquals(0.0F, ScreenSpaceHorizonFogMath.mapHorizonPitchY(-0.02F), EPS);
        assertEquals(0.0F, ScreenSpaceHorizonFogMath.mapHorizonPitchY(-0.15F), EPS);
        assertEquals(0.0F, ScreenSpaceHorizonFogMath.mapHorizonPitchY(-0.55F), EPS);

        // Pole azimuth guard is 1.0 across all normal pitch angles and 0.0 only at exact nadir/zenith
        assertEquals(1.0F, ScreenSpaceHorizonFogMath.nadirFade(0.0F), EPS);
        assertEquals(1.0F, ScreenSpaceHorizonFogMath.nadirFade(-0.55F), EPS);
        assertEquals(1.0F, ScreenSpaceHorizonFogMath.nadirFade(-0.90F), EPS);
        assertEquals(0.0F, ScreenSpaceHorizonFogMath.nadirFade(-1.0F), EPS);

        // Verify exact skyColor(dir) == fogColor(dir) at full fog (fogFactor = 1.0) for negative viewDir.y
        // ocean-horizon rays across peak dusk, partial golden hour, rainy dusk, and morning mist dawn
        TwilightHorizonMath.MutableTwilightState dusk = new TwilightHorizonMath.MutableTwilightState();
        TwilightHorizonMath.computeInto(0.25F, 0.0F, 0.0F, 0.20D, 0.0F, 1.0D, true, dusk);

        TwilightHorizonMath.MutableTwilightState partialGolden = new TwilightHorizonMath.MutableTwilightState();
        TwilightHorizonMath.computeInto(0.215F, 0.0F, 0.0F, 0.25D, 0.0F, 1.0D, true, partialGolden);
        assertTrue(partialGolden.envelope > 0.10F && partialGolden.envelope < 0.90F);

        TwilightHorizonMath.MutableTwilightState rainyDusk = new TwilightHorizonMath.MutableTwilightState();
        TwilightHorizonMath.computeInto(0.25F, 1.0F, 0.5F, 0.95D, 0.0F, 1.0D, true, rainyDusk);

        TwilightHorizonMath.MutableTwilightState dawnMist = new TwilightHorizonMath.MutableTwilightState();
        TwilightHorizonMath.computeInto(0.75F, 0.0F, 0.0F, 0.25D, 0.0F, 1.0D, true, dawnMist);

        float baseR = 0.26F, baseG = 0.32F, baseB = 0.45F;
        float[] skyRgb = new float[3];
        float[] fogRgb = new float[3];

        Object[][] scenarios = new Object[][]{
                {dusk, 0.0F, 0.0F},
                {partialGolden, 0.0F, 0.0F},
                {rainyDusk, 0.0F, 0.75F},
                {dawnMist, 0.65F, 0.0F}
        };
        float[][] oceanRays = new float[][]{
                {-1.0F, -0.02F, 0.0F},
                {-1.0F, -0.12F, 0.0F},
                {-1.0F, -0.55F, 0.0F},
                {0.0F, -0.08F, 1.0F},
                {1.0F, -0.05F, 0.0F},
                {1.0F, -0.35F, 0.0F},
                {0.0F, -1.0F, 0.0F}
        };

        for (Object[] scenario : scenarios) {
            TwilightHorizonMath.MutableTwilightState tw = (TwilightHorizonMath.MutableTwilightState) scenario[0];
            float mist = (Float) scenario[1];
            float storm = (Float) scenario[2];
            for (float[] dir : oceanRays) {
                TwilightHorizonMath.evaluateSkyDirectionRgb(tw, baseR, baseG, baseB, dir[0], dir[1], dir[2], skyRgb);
                ScreenSpaceHorizonFogMath.evaluatePixelFogColorInto(
                        tw, baseR, baseG, baseB,
                        1.0F, mist, storm,
                        1.0F, dir[0], dir[1], dir[2], fogRgb
                );
                assertEquals(skyRgb[0], fogRgb[0], EPS);
                assertEquals(skyRgb[1], fogRgb[1], EPS);
                assertEquals(skyRgb[2], fogRgb[2], EPS);
            }
        }
    }

    @Test
    void fogDistanceAndSmoothstepFactorMatchVanillaFogGlslWithDegenerateGuard() {
        // Sphere: sqrt(3^2 + 4^2 + 12^2) = 13
        assertEquals(13.0F, ScreenSpaceHorizonFogMath.computeFogDistance(3.0F, 4.0F, 12.0F, FogShapeMode.SPHERE), EPS);
        // Cylinder: max(sqrt(3^2 + 4^2)=5, abs(12)) = 12; and max(sqrt(30^2 + 40^2)=50, abs(12)) = 50
        assertEquals(12.0F, ScreenSpaceHorizonFogMath.computeFogDistance(3.0F, 12.0F, 4.0F, FogShapeMode.CYLINDER), EPS);
        assertEquals(50.0F, ScreenSpaceHorizonFogMath.computeFogDistance(30.0F, 12.0F, 40.0F, FogShapeMode.CYLINDER), EPS);

        // Smoothstep curve
        assertEquals(0.0F, ScreenSpaceHorizonFogMath.computeFogFactor(10.0F, 20.0F, 100.0F), EPS);
        assertEquals(0.5F, ScreenSpaceHorizonFogMath.computeFogFactor(60.0F, 20.0F, 100.0F), EPS);
        assertEquals(1.0F, ScreenSpaceHorizonFogMath.computeFogFactor(120.0F, 20.0F, 100.0F), EPS);

        // Degenerate fogEnd <= fogStart guard returns crisp step instead of NaN
        assertEquals(0.0F, ScreenSpaceHorizonFogMath.computeFogFactor(49.0F, 50.0F, 50.0F), EPS);
        assertEquals(1.0F, ScreenSpaceHorizonFogMath.computeFogFactor(50.0F, 50.0F, 50.0F), EPS);
        assertEquals(1.0F, ScreenSpaceHorizonFogMath.computeFogFactor(60.0F, 80.0F, 50.0F), EPS);
    }

    @Test
    void bloodMoonAndCaveAttenuationProduceExpectedColors() {
        TwilightHorizonMath.MutableTwilightState bloodDusk = new TwilightHorizonMath.MutableTwilightState();
        TwilightHorizonMath.computeInto(0.25F, 0.0F, 0.0F, 0.25D, 1.0F, 1.0D, true, bloodDusk);

        float[] bloodOut = new float[3];
        ScreenSpaceHorizonFogMath.evaluatePixelFogColorInto(
                bloodDusk, 0.20F, 0.10F, 0.12F, 1.0F, 0.0F, 0.0F, 1.0F, -1.0F, 0.02F, 0.0F, bloodOut
        );
        // Blood Moon dusk leans strongly crimson-rust (R clearly dominates G and B)
        assertTrue(bloodOut[0] > bloodOut[1] * 2.5F);
        assertTrue(bloodOut[0] > bloodOut[2] * 2.5F);

        // Deep cave (directionalWeight = 0) falls back strictly to BaseFogColor
        float[] caveOut = new float[3];
        ScreenSpaceHorizonFogMath.evaluatePixelFogColorInto(
                bloodDusk, 0.04F, 0.05F, 0.07F, 0.0F, 0.8F, 0.8F, 0.9F, -1.0F, 0.02F, 0.0F, caveOut
        );
        assertEquals(0.04F, caveOut[0], EPS);
        assertEquals(0.05F, caveOut[1], EPS);
        assertEquals(0.07F, caveOut[2], EPS);
    }

    @Test
    void midRangeTerrainFogExcludesTightMieGlareWhileFarHorizonMatchesSkyAheadOfChunkEdge() {
        // farTerrainMieWeight stays strictly 0.0 up to fogFactor = 0.45 and finishes ramping to 1.0 by fogFactor = 0.85
        assertEquals(0.0F, ScreenSpaceHorizonFogMath.farTerrainMieWeight(0.0F), EPS);
        assertEquals(0.0F, ScreenSpaceHorizonFogMath.farTerrainMieWeight(0.35F), EPS);
        assertEquals(0.0F, ScreenSpaceHorizonFogMath.farTerrainMieWeight(0.45F), EPS);
        float midRamp = ScreenSpaceHorizonFogMath.farTerrainMieWeight(0.65F);
        assertTrue(midRamp > 0.15F && midRamp < 0.35F, "Expected smooth squared ramp at midpoint, got " + midRamp);
        assertEquals(1.0F, ScreenSpaceHorizonFogMath.farTerrainMieWeight(0.85F), EPS);
        assertEquals(1.0F, ScreenSpaceHorizonFogMath.farTerrainMieWeight(1.0F), EPS);

        TwilightHorizonMath.MutableTwilightState dusk = new TwilightHorizonMath.MutableTwilightState();
        TwilightHorizonMath.computeInto(0.25F, 0.0F, 0.0F, 0.20D, 0.0F, 1.0D, true, dusk);
        float baseR = 0.24F, baseG = 0.28F, baseB = 0.42F;

        // Mid-range mountain ridge directly in front of the setting sun (-1, 0.03, 0):
        // fogFactor <= 0.45 must suppress tight Mie glare identically regardless of sunVisibility,
        // keeping the fog color noticeably darker/warmer than full sky glare (preserving mountain silhouette contrast)
        float[] ridgeVis1 = new float[3];
        float[] ridgeVis0 = new float[3];
        float[] skyVis1 = new float[3];

        dusk.sunVisibility = 1.0F;
        TwilightHorizonMath.evaluateSkyDirectionRgb(dusk, baseR, baseG, baseB, -1.0F, 0.03F, 0.0F, skyVis1);
        ScreenSpaceHorizonFogMath.evaluatePixelFogColorInto(
                dusk, baseR, baseG, baseB, 1.0F, 0.0F, 0.0F, 0.45F, -1.0F, 0.03F, 0.0F, ridgeVis1
        );

        dusk.sunVisibility = 0.0F;
        ScreenSpaceHorizonFogMath.evaluatePixelFogColorInto(
                dusk, baseR, baseG, baseB, 1.0F, 0.0F, 0.0F, 0.45F, -1.0F, 0.03F, 0.0F, ridgeVis0
        );

        // Tight Mie weight is 0 at fogFactor = 0.45, so ridge fog is free of tight solar glare
        assertEquals(ridgeVis1[0], ridgeVis0[0], EPS);
        assertEquals(ridgeVis1[1], ridgeVis0[1], EPS);
        assertEquals(ridgeVis1[2], ridgeVis0[2], EPS);
        assertTrue(ridgeVis1[1] < skyVis1[1] - 0.18F,
                "Mid-range terrain fog should exclude tight yellow-white Mie glare to preserve ridge silhouette");
        assertTrue(ridgeVis1[0] > ridgeVis1[2] + 0.35F,
                "Mid-range terrain fog should still retain warm broad sunset atmospheric haze");

        // By fogFactor >= 0.88 (ahead of chunk cutoff), pixel fog matches twilight_horizon.fsh identically
        // across solar, lateral, and anti-solar azimuths even with active morning mist and storm haze
        float[] skyRgb = new float[3];
        float[] fogRgb = new float[3];
        float[][] rays = new float[][]{
                {-1.0F, 0.02F, 0.0F},
                {-1.0F, -0.08F, 0.0F},
                {0.0F, 0.02F, 1.0F},
                {1.0F, 0.02F, 0.0F}
        };
        for (float vis : new float[]{0.0F, 0.5F, 1.0F}) {
            dusk.sunVisibility = vis;
            for (float factor : new float[]{0.88F, 0.94F, 1.0F}) {
                for (float[] dir : rays) {
                    TwilightHorizonMath.evaluateSkyDirectionRgb(dusk, baseR, baseG, baseB, dir[0], dir[1], dir[2], skyRgb);
                    ScreenSpaceHorizonFogMath.evaluatePixelFogColorInto(
                            dusk, baseR, baseG, baseB, 1.0F, 0.65F, 0.72F, factor, dir[0], dir[1], dir[2], fogRgb
                    );
                    assertEquals(skyRgb[0], fogRgb[0], EPS);
                    assertEquals(skyRgb[1], fogRgb[1], EPS);
                    assertEquals(skyRgb[2], fogRgb[2], EPS);
                }
            }
        }
    }

    @Test
    void postPassFogRangePullsRenderDistanceEdgeInsideChunkBorderWithoutBreakingLowDistancesOrCustomFog() {
        float[] range = new float[2];

        // Standard 12-chunk (192m) and 15-chunk (240m) render distances pull FogEnd 12 blocks inside R*16
        ScreenSpaceHorizonFogMath.resolvePostPassFogRange(105.6F, 192.0F, 12, range);
        assertEquals(105.6F, range[0], EPS);
        assertEquals(180.0F, range[1], EPS);

        ScreenSpaceHorizonFogMath.resolvePostPassFogRange(132.0F, 240.0F, 15, range);
        assertEquals(132.0F, range[0], EPS);
        assertEquals(228.0F, range[1], EPS);

        // Low render distances (2..4 chunks) stay safely positive with valid fogStart < fogEnd
        ScreenSpaceHorizonFogMath.resolvePostPassFogRange(17.6F, 32.0F, 2, range);
        assertEquals(17.6F, range[0], EPS);
        assertEquals(20.0F, range[1], EPS);
        assertTrue(range[1] > range[0] && range[1] > 0.0F);

        ScreenSpaceHorizonFogMath.resolvePostPassFogRange(35.2F, 64.0F, 4, range);
        assertEquals(35.2F, range[0], EPS);
        assertEquals(52.0F, range[1], EPS);
        assertTrue(range[1] > range[0]);

        // High custom FogStart (95%..100% at 15 chunks) shifts start cleanly to preserve positive transition span
        ScreenSpaceHorizonFogMath.resolvePostPassFogRange(228.0F, 240.0F, 15, range);
        assertEquals(228.0F, range[1], EPS);
        assertEquals(216.0F, range[0], EPS);
        assertTrue(range[1] - range[0] >= 1.0F);

        // Shorter morning mist / storm fog distances are completely untouched
        ScreenSpaceHorizonFogMath.resolvePostPassFogRange(24.0F, 110.0F, 12, range);
        assertEquals(24.0F, range[0], EPS);
        assertEquals(110.0F, range[1], EPS);

        // User configs explicitly pushed far beyond render distance (> 110%) to disable edge fog stay untouched
        ScreenSpaceHorizonFogMath.resolvePostPassFogRange(180.0F, 300.0F, 12, range);
        assertEquals(180.0F, range[0], EPS);
        assertEquals(300.0F, range[1], EPS);

        // Invalid/zero render distance returns inputs safely untouched
        ScreenSpaceHorizonFogMath.resolvePostPassFogRange(50.0F, 100.0F, 0, range);
        assertEquals(50.0F, range[0], EPS);
        assertEquals(100.0F, range[1], EPS);
    }

    @Test
    void allDayAndAllNightSkyToFogParityMatchesExactlyAtFullFogAndRespectsCaves() {
        TwilightHorizonMath.MutableTwilightState noon = new TwilightHorizonMath.MutableTwilightState();
        TwilightHorizonMath.computeInto(0.0F, 0.0F, 0.0F, 0.20D, 0.0F, 1.0D, true, noon);
        assertEquals(0.0F, noon.envelope, EPS);

        TwilightHorizonMath.MutableTwilightState dusk = new TwilightHorizonMath.MutableTwilightState();
        TwilightHorizonMath.computeInto(0.25F, 0.0F, 0.0F, 0.20D, 0.0F, 1.0D, true, dusk);

        TwilightHorizonMath.MutableTwilightState midnight = new TwilightHorizonMath.MutableTwilightState();
        TwilightHorizonMath.computeInto(0.50F, 0.0F, 0.0F, 0.20D, 0.0F, 1.0D, true, midnight);
        assertEquals(0.0F, midnight.envelope, EPS);

        Object[][] timeScenarios = new Object[][]{
                {noon, 0.72F, 0.82F, 0.96F, 0.42F, 0.62F, 1.00F, 0.0F},
                {dusk, 0.26F, 0.28F, 0.42F, 0.10F, 0.14F, 0.34F, 0.25F},
                {midnight, 0.09F, 0.12F, 0.20F, 0.008F, 0.015F, 0.045F, 0.0F}
        };
        float[][] testRays = new float[][]{
                {-1.0F, -0.15F, 0.0F}, // downward ocean ray
                {-1.0F, 0.00F, 0.0F},  // exact horizon
                {-1.0F, 0.18F, 0.0F},  // elevated mountain silhouette
                {0.0F, 0.45F, 1.0F},   // high lateral peak
                {1.0F, 0.12F, 0.0F}    // anti-solar ridge
        };

        float[] skyRgb = new float[3];
        float[] fogRgb = new float[3];
        for (Object[] sc : timeScenarios) {
            TwilightHorizonMath.MutableTwilightState tw = (TwilightHorizonMath.MutableTwilightState) sc[0];
            float fogR = (Float) sc[1], fogG = (Float) sc[2], fogB = (Float) sc[3];
            float skyR = (Float) sc[4], skyG = (Float) sc[5], skyB = (Float) sc[6];
            float lift = (Float) sc[7];

            for (float[] dir : testRays) {
                TwilightHorizonMath.evaluateSkyDirectionRgb(
                        tw, fogR, fogG, fogB, skyR, skyG, skyB, lift, dir[0], dir[1], dir[2], 1.0F, skyRgb
                );
                ScreenSpaceHorizonFogMath.evaluatePixelFogColorInto(
                        tw, fogR, fogG, fogB, skyR, skyG, skyB, lift,
                        1.0F, 0.0F, 0.0F, 1.0F, dir[0], dir[1], dir[2], fogRgb
                );
                assertEquals(skyRgb[0], fogRgb[0], EPS);
                assertEquals(skyRgb[1], fogRgb[1], EPS);
                assertEquals(skyRgb[2], fogRgb[2], EPS);
            }

            // Deep cave (directionalWeight = 0) stays strictly on BaseFogColor even at noon/midnight
            ScreenSpaceHorizonFogMath.evaluatePixelFogColorInto(
                    tw, fogR, fogG, fogB, skyR, skyG, skyB, lift,
                    0.0F, 0.0F, 0.0F, 1.0F, 0.0F, 0.45F, 1.0F, fogRgb
            );
            assertEquals(fogR, fogRgb[0], EPS);
            assertEquals(fogG, fogRgb[1], EPS);
            assertEquals(fogB, fogRgb[2], EPS);
        }

        // Midnight elevated mountain silhouette (dir.y > 0) shifts smoothly toward deep midnight zenith (darker than BaseFogColor)
        float[] midnightHorizon = new float[3];
        float[] midnightPeak = new float[3];
        ScreenSpaceHorizonFogMath.evaluatePixelFogColorInto(
                midnight, 0.09F, 0.12F, 0.20F, 0.008F, 0.015F, 0.045F, 0.0F,
                1.0F, 0.0F, 0.0F, 1.0F, 1.0F, 0.0F, 0.0F, midnightHorizon
        );
        ScreenSpaceHorizonFogMath.evaluatePixelFogColorInto(
                midnight, 0.09F, 0.12F, 0.20F, 0.008F, 0.015F, 0.045F, 0.0F,
                1.0F, 0.0F, 0.0F, 1.0F, 1.0F, 0.35F, 0.0F, midnightPeak
        );
        assertTrue(midnightPeak[2] < midnightHorizon[2] - 0.04F && midnightPeak[2] > 0.045F,
                "Elevated midnight mountain fog should blend smoothly toward deep midnight zenith");
    }
}
