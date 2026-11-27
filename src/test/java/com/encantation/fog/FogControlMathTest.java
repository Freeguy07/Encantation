package com.encantation.fog;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FogControlMathTest {
    private static final float EPS = 1.0E-4F;
    private static final double EPS_D = 1.0E-6D;

    @Test
    void defaultSettingsUseSphericalShapeAndCalibratedWeatherTargets() {
        FogControlSettings defaults = FogControlSettings.DEFAULT;

        // Clear (daytime): 55% start, 100% end, spherical
        FogControlMath.FogResult clear = FogControlMath.compute(defaults, FogEnvironment.TERRAIN, 100.0F, FogWeatherState.CLEAR.withTimeOfDay(6000.0D));
        assertNotNull(clear);
        assertEquals(55.0F, clear.start(), EPS);
        assertEquals(100.0F, clear.end(), EPS);
        assertEquals(FogShapeMode.SPHERE, clear.shape());

        // Sunny (daytime): 70% start, 100% end
        FogControlMath.FogResult sunny = FogControlMath.compute(defaults, FogEnvironment.TERRAIN, 100.0F, new FogWeatherState(1.0D, 0.0D, 0.0D, 0.0D, 0.0D, 6000.0D));
        assertNotNull(sunny);
        assertEquals(70.0F, sunny.start(), EPS);
        assertEquals(100.0F, sunny.end(), EPS);

        // Cloudy (daytime): 40% start, 90% end
        FogControlMath.FogResult cloudy = FogControlMath.compute(defaults, FogEnvironment.TERRAIN, 100.0F, new FogWeatherState(0.0D, 1.0D, 0.0D, 0.0D, 0.0D, 6000.0D));
        assertNotNull(cloudy);
        assertEquals(40.0F, cloudy.start(), EPS);
        assertEquals(90.0F, cloudy.end(), EPS);

        // Rain (daytime): 25% start, 70% end
        FogControlMath.FogResult rain = FogControlMath.compute(defaults, FogEnvironment.TERRAIN, 100.0F, new FogWeatherState(0.0D, 0.0D, 1.0D, 0.0D, 0.0D, 6000.0D));
        assertNotNull(rain);
        assertEquals(25.0F, rain.start(), EPS);
        assertEquals(70.0F, rain.end(), EPS);

        // Thunder (daytime, Minecraft rain=1 & thunder=1): 5% start, 55% end
        FogControlMath.FogResult thunder = FogControlMath.compute(defaults, FogEnvironment.TERRAIN, 100.0F, new FogWeatherState(0.0D, 0.0D, 1.0D, 1.0D, 0.0D, 6000.0D));
        assertNotNull(thunder);
        assertEquals(5.0F, thunder.start(), EPS);
        assertEquals(55.0F, thunder.end(), EPS);

        // Water, Nether, and End all default to SPHERE
        FogControlMath.FogResult water = FogControlMath.compute(defaults, FogEnvironment.WATER, 192.0F, FogWeatherState.CLEAR);
        assertNotNull(water);
        assertEquals(-8.0F, water.start(), EPS);
        assertEquals(30.0F, water.end(), EPS);
        assertEquals(FogShapeMode.SPHERE, water.shape());

        FogControlMath.FogResult nether = FogControlMath.compute(defaults, FogEnvironment.NETHER, 192.0F, FogWeatherState.CLEAR);
        assertNotNull(nether);
        assertEquals(9.6F, nether.start(), EPS);
        assertEquals(96.0F, nether.end(), EPS);
        assertEquals(FogShapeMode.SPHERE, nether.shape());

        FogControlMath.FogResult end = FogControlMath.compute(defaults, FogEnvironment.END, 192.0F, FogWeatherState.CLEAR);
        assertNotNull(end);
        assertEquals(48.0F, end.start(), EPS);
        assertEquals(192.0F, end.end(), EPS);
        assertEquals(FogShapeMode.SPHERE, end.shape());
    }

    @Test
    void nightAndEarlyMorningShiftsApplyRegardlessOfWeatherAndWrapSmoothly() {
        FogControlSettings defaults = FogControlSettings.DEFAULT;

        // Clear: Day 55/100 -> Night 50/95 -> Early Morning (tick 0 & 500) 45/100 -> Mid-morning 55/100
        FogControlMath.FogResult clearNight = FogControlMath.compute(defaults, FogEnvironment.TERRAIN, 100.0F, FogWeatherState.CLEAR.withTimeOfDay(18000.0D));
        assertNotNull(clearNight);
        assertEquals(50.0F, clearNight.start(), EPS);
        assertEquals(95.0F, clearNight.end(), EPS);

        FogControlMath.FogResult clearSunrise = FogControlMath.compute(defaults, FogEnvironment.TERRAIN, 100.0F, FogWeatherState.CLEAR.withTimeOfDay(0.0D));
        assertNotNull(clearSunrise);
        assertEquals(45.0F, clearSunrise.start(), EPS);
        assertEquals(100.0F, clearSunrise.end(), EPS);

        FogControlMath.FogResult clearPreMidnightWrap = FogControlMath.compute(defaults, FogEnvironment.TERRAIN, 100.0F, FogWeatherState.CLEAR.withTimeOfDay(23999.99D));
        assertNotNull(clearPreMidnightWrap);
        assertEquals(45.0F, clearPreMidnightWrap.start(), 0.01F);
        assertEquals(100.0F, clearPreMidnightWrap.end(), 0.01F);

        // Rain: Day 25/70 -> Night 20/65 -> Early Morning 15/70
        FogWeatherState rainNight = new FogWeatherState(0.0D, 0.0D, 1.0D, 0.0D, 0.0D, 18000.0D);
        FogControlMath.FogResult rainNightFog = FogControlMath.compute(defaults, FogEnvironment.TERRAIN, 100.0F, rainNight);
        assertNotNull(rainNightFog);
        assertEquals(20.0F, rainNightFog.start(), EPS);
        assertEquals(65.0F, rainNightFog.end(), EPS);

        FogWeatherState rainMorning = new FogWeatherState(0.0D, 0.0D, 1.0D, 0.0D, 0.0D, 500.0D);
        FogControlMath.FogResult rainMorningFog = FogControlMath.compute(defaults, FogEnvironment.TERRAIN, 100.0F, rainMorning);
        assertNotNull(rainMorningFog);
        assertEquals(15.0F, rainMorningFog.start(), EPS);
        assertEquals(70.0F, rainMorningFog.end(), EPS);

        // Thunder: Day 5/55 -> Night 0/50 -> Early Morning 0/55 (start clamped cleanly at 0%)
        FogWeatherState thunderNight = new FogWeatherState(0.0D, 0.0D, 1.0D, 1.0D, 0.0D, 18000.0D);
        FogControlMath.FogResult thunderNightFog = FogControlMath.compute(defaults, FogEnvironment.TERRAIN, 100.0F, thunderNight);
        assertNotNull(thunderNightFog);
        assertEquals(0.0F, thunderNightFog.start(), EPS);
        assertEquals(50.0F, thunderNightFog.end(), EPS);

        FogWeatherState thunderMorning = new FogWeatherState(0.0D, 0.0D, 1.0D, 1.0D, 0.0D, 500.0D);
        FogControlMath.FogResult thunderMorningFog = FogControlMath.compute(defaults, FogEnvironment.TERRAIN, 100.0F, thunderMorning);
        assertNotNull(thunderMorningFog);
        assertEquals(0.0F, thunderMorningFog.start(), EPS);
        assertEquals(55.0F, thunderMorningFog.end(), EPS);

        // Mid-morning burn-off (1750 is halfway between 1000 and 2500 -> -5% start)
        FogControlMath.TimeOfDayOffset burnOffMid = FogControlMath.timeOfDayOffset(defaults, FogWeatherState.CLEAR.withTimeOfDay(1750.0D));
        assertEquals(-5.0D, burnOffMid.startOffsetPercent(), EPS_D);
        assertEquals(0.0D, burnOffMid.endOffsetPercent(), EPS_D);

        // Disabling time-of-day fog removes all offsets
        FogControlMath.TimeOfDayOffset disabledOffset = FogControlMath.timeOfDayOffset(
                defaults.withTimeOfDay(defaults.timeOfDay().withEnabled(false)),
                FogWeatherState.CLEAR.withTimeOfDay(18000.0D)
        );
        assertEquals(0.0D, disabledOffset.startOffsetPercent(), EPS_D);
        assertEquals(0.0D, disabledOffset.endOffsetPercent(), EPS_D);
    }

    @Test
    void disabledMasterOrEnvironmentReturnsNull() {
        FogControlSettings defaults = FogControlSettings.DEFAULT;
        FogControlSettings masterOff = defaults.withEnabled(false);
        for (FogEnvironment env : FogEnvironment.values()) {
            assertNull(FogControlMath.compute(masterOff, env, 192.0F, FogWeatherState.CLEAR));
        }

        assertNull(FogControlMath.compute(defaults.withTerrain(defaults.terrain().withEnabled(false)), FogEnvironment.TERRAIN, 192.0F, FogWeatherState.CLEAR));
        assertNull(FogControlMath.compute(defaults.withWater(defaults.water().withEnabled(false)), FogEnvironment.WATER, 192.0F, FogWeatherState.CLEAR));
        assertNull(FogControlMath.compute(defaults.withNether(defaults.nether().withEnabled(false)), FogEnvironment.NETHER, 192.0F, FogWeatherState.CLEAR));
        assertNull(FogControlMath.compute(defaults.withEnd(defaults.end().withEnabled(false)), FogEnvironment.END, 192.0F, FogWeatherState.CLEAR));
    }

    @Test
    void endIsClampedAboveStartToPreventFogInversion() {
        FogControlSettings defaults = FogControlSettings.DEFAULT;
        FogControlSettings inverted = defaults.withTerrain(
                defaults.terrain()
                        .withStartPercent(150.0D)
                        .withEndPercent(50.0D)
                        .withShape(FogShapeMode.CYLINDER)
        );

        FogControlMath.FogResult result = FogControlMath.compute(inverted, FogEnvironment.TERRAIN, 100.0F, FogWeatherState.CLEAR);
        assertNotNull(result);
        assertEquals(150.0F, result.start(), EPS);
        assertEquals(150.0F + FogControlMath.MIN_FOG_SPAN, result.end(), EPS);
        assertEquals(FogShapeMode.CYLINDER, result.shape());
    }

    @Test
    void thunderDoesNotDoubleCompoundWithRain() {
        FogControlSettings defaults = FogControlSettings.DEFAULT;
        FogControlSettings settings = defaults
                .withTerrain(defaults.terrain().withStartPercent(100.0D).withEndPercent(100.0D))
                .withConditionMultiplier(FogCondition.RAIN, new FogMultiplier(0.50D, 0.70D))
                .withConditionMultiplier(FogCondition.THUNDER, new FogMultiplier(0.30D, 0.50D));

        FogWeatherState pureRain = new FogWeatherState(0.0D, 0.0D, 1.0D, 0.0D, 0.0D);
        FogControlMath.CombinedMultiplier rainMult = FogControlMath.combinedConditionMultiplier(settings, pureRain);
        assertEquals(0.50D, rainMult.start(), EPS_D);
        assertEquals(0.70D, rainMult.end(), EPS_D);

        FogWeatherState fullThunder = new FogWeatherState(0.0D, 0.0D, 1.0D, 1.0D, 0.0D);
        FogControlMath.CombinedMultiplier thunderMult = FogControlMath.combinedConditionMultiplier(settings, fullThunder);
        assertEquals(0.30D, thunderMult.start(), EPS_D);
        assertEquals(0.50D, thunderMult.end(), EPS_D);

        FogWeatherState halfThunder = new FogWeatherState(0.0D, 0.0D, 1.0D, 0.5D, 0.0D);
        FogControlMath.CombinedMultiplier halfMult = FogControlMath.combinedConditionMultiplier(settings, halfThunder);
        assertEquals(0.40D, halfMult.start(), EPS_D);
        assertEquals(0.60D, halfMult.end(), EPS_D);
    }

    @Test
    void sunnyCloudyAndBloodMoonOverlayBlendCleanly() {
        FogControlSettings defaults = FogControlSettings.DEFAULT;
        FogControlSettings settings = defaults
                .withTerrain(defaults.terrain().withStartPercent(80.0D).withEndPercent(100.0D))
                .withConditionMultiplier(FogCondition.SUNNY, new FogMultiplier(1.50D, 1.80D))
                .withConditionMultiplier(FogCondition.CLOUDY, new FogMultiplier(0.80D, 0.90D))
                .withConditionMultiplier(FogCondition.BLOOD_MOON, new FogMultiplier(0.50D, 0.60D));

        FogWeatherState cloudyBloodMoon = new FogWeatherState(0.0D, 1.0D, 0.0D, 0.0D, 1.0D);
        FogControlMath.FogResult result = FogControlMath.compute(settings, FogEnvironment.TERRAIN, 100.0F, cloudyBloodMoon);
        assertNotNull(result);
        assertEquals(32.0F, result.start(), EPS);
        assertEquals(54.0F, result.end(), EPS);

        FogControlSettings pushOut = settings
                .withConditionMultiplier(FogCondition.SUNNY, new FogMultiplier(2.0D, 2.0D))
                .withConditionMultiplier(FogCondition.BLOOD_MOON, new FogMultiplier(1.5D, 1.5D));
        FogWeatherState sunnyBloodMoon = new FogWeatherState(1.0D, 0.0D, 0.0D, 0.0D, 1.0D);
        FogControlMath.CombinedMultiplier stacked = FogControlMath.combinedConditionMultiplier(pushOut, sunnyBloodMoon);
        assertEquals(3.0D, stacked.start(), EPS_D);
        assertEquals(3.0D, stacked.end(), EPS_D);
    }

    @Test
    void weatherMultipliersToggleAndNonTerrainEnvironmentsIgnoreWeatherAndTime() {
        FogControlSettings settings = FogControlSettings.DEFAULT
                .withConditionMultiplier(FogCondition.RAIN, new FogMultiplier(0.25D, 0.25D));
        FogWeatherState rainNight = new FogWeatherState(0.0D, 0.0D, 1.0D, 0.0D, 0.0D, 18000.0D);

        FogControlMath.FogResult withWeatherOff = FogControlMath.compute(
                settings.withWeatherMultipliersEnabled(false)
                        .withTimeOfDay(settings.timeOfDay().withEnabled(false)),
                FogEnvironment.TERRAIN, 200.0F, rainNight
        );
        assertNotNull(withWeatherOff);
        assertEquals(110.0F, withWeatherOff.start(), EPS);
        assertEquals(200.0F, withWeatherOff.end(), EPS);

        FogControlMath.FogResult water = FogControlMath.compute(settings, FogEnvironment.WATER, 200.0F, rainNight);
        assertNotNull(water);
        assertEquals(-8.0F, water.start(), EPS);
        assertEquals(30.0F, water.end(), EPS);

        FogControlMath.FogResult nether = FogControlMath.compute(settings, FogEnvironment.NETHER, 200.0F, rainNight);
        assertNotNull(nether);
        assertEquals(10.0F, nether.start(), EPS);
        assertEquals(100.0F, nether.end(), EPS);

        assertTrue(FogControlSettings.DEFAULT.timeOfDay().enabled());
    }

    @Test
    void approachAndSettingsSanitizationHandleEdgeCases() {
        assertEquals(0.25D, FogControlMath.approach(0.0D, 1.0D, 0.25D), EPS_D);
        assertEquals(1.0D, FogControlMath.approach(0.9D, 1.0D, 0.25D), EPS_D);
        assertEquals(0.0D, FogControlMath.approach(0.1D, 0.0D, 0.25D), EPS_D);
        assertEquals(1.0D, FogControlMath.approach(Double.NaN, 1.0D, 0.25D), EPS_D);

        FogControlSettings defaults = FogControlSettings.DEFAULT;
        FogControlSettings sanitized = defaults
                .withTerrain(defaults.terrain().withStartPercent(Double.NaN).withEndPercent(999.0D))
                .withWater(defaults.water().withStartBlocks(-999.0D).withEndBlocks(999.0D).withCloserBiomeEndBlocks(-50.0D))
                .withTimeOfDay(defaults.timeOfDay().withNightStartOffsetPercent(-999.0D).withMorningExtraStartOffsetPercent(999.0D))
                .withConditionMultiplier(FogCondition.RAIN, new FogMultiplier(0.0D, 10.0D));

        assertEquals(FogControlSettings.DEFAULT_TERRAIN_START_PERCENT, sanitized.terrain().startPercent(), EPS_D);
        assertEquals(FogControlSettings.MAX_END_PERCENT, sanitized.terrain().endPercent(), EPS_D);
        assertEquals(FogControlSettings.MIN_WATER_START_BLOCKS, sanitized.water().startBlocks(), EPS_D);
        assertEquals(FogControlSettings.MAX_WATER_END_BLOCKS, sanitized.water().endBlocks(), EPS_D);
        assertEquals(FogControlSettings.MIN_WATER_END_BLOCKS, sanitized.water().closerBiomeEndBlocks(), EPS_D);
        assertEquals(FogControlSettings.MIN_TIME_OFFSET_PERCENT, sanitized.timeOfDay().nightStartOffsetPercent(), EPS_D);
        assertEquals(FogControlSettings.MAX_TIME_OFFSET_PERCENT, sanitized.timeOfDay().morningExtraStartOffsetPercent(), EPS_D);
        assertEquals(FogMultiplier.MIN, sanitized.multiplierFor(FogCondition.RAIN).start(), EPS_D);
        assertEquals(FogMultiplier.MAX, sanitized.multiplierFor(FogCondition.RAIN).end(), EPS_D);
    }

    @Test
    void waterFogUsesBiomeTargetsWithoutWaterVisionScalingAndClampsToRenderDistance() {
        FogControlSettings defaults = FogControlSettings.DEFAULT;

        // Normal biome: always targets 30 blocks (no vanilla waterVision expansion)
        FogControlMath.FogResult normal = FogControlMath.compute(defaults, FogEnvironment.WATER, 192.0F, FogWeatherState.CLEAR, false);
        assertNotNull(normal);
        assertEquals(-8.0F, normal.start(), EPS);
        assertEquals(30.0F, normal.end(), EPS);

        // HAS_CLOSER_WATER_FOG biome (e.g. swamp): always targets 15 blocks
        FogControlMath.FogResult swamp = FogControlMath.compute(defaults, FogEnvironment.WATER, 192.0F, FogWeatherState.CLEAR, true);
        assertNotNull(swamp);
        assertEquals(-8.0F, swamp.start(), EPS);
        assertEquals(15.0F, swamp.end(), EPS);

        // Small farPlaneDistance (20m) clamps normal water end cleanly to farPlaneDistance
        FogControlMath.FogResult lowRenderDist = FogControlMath.compute(defaults, FogEnvironment.WATER, 20.0F, FogWeatherState.CLEAR, false);
        assertNotNull(lowRenderDist);
        assertEquals(20.0F, lowRenderDist.end(), EPS);
    }

    @Test
    void waterFogPullsCloserAsLightLevelDrops() {
        FogControlSettings defaults = FogControlSettings.DEFAULT;

        // Normal biome: bright (14) -> 30m, mid (7) -> 21m, dark (0) -> 12m
        FogControlMath.FogResult bright = FogControlMath.compute(defaults, FogEnvironment.WATER, 192.0F, FogWeatherState.CLEAR, false, 14.0D);
        FogControlMath.FogResult dim = FogControlMath.compute(defaults, FogEnvironment.WATER, 192.0F, FogWeatherState.CLEAR, false, 7.0D);
        FogControlMath.FogResult dark = FogControlMath.compute(defaults, FogEnvironment.WATER, 192.0F, FogWeatherState.CLEAR, false, 0.0D);
        assertNotNull(bright);
        assertNotNull(dim);
        assertNotNull(dark);
        assertEquals(-8.0F, bright.start(), EPS);
        assertEquals(30.0F, bright.end(), EPS);
        assertEquals(-8.0F, dim.start(), EPS);
        assertEquals(21.0F, dim.end(), EPS);
        assertEquals(-8.0F, dark.start(), EPS);
        assertEquals(12.0F, dark.end(), EPS);

        // Closer water fog biome (e.g. swamp): bright (14) -> 15m, dark (0) -> 6m
        FogControlMath.FogResult darkSwamp = FogControlMath.compute(defaults, FogEnvironment.WATER, 192.0F, FogWeatherState.CLEAR, true, 0.0D);
        assertNotNull(darkSwamp);
        assertEquals(-8.0F, darkSwamp.start(), EPS);
        assertEquals(6.0F, darkSwamp.end(), EPS);

        // Positive startBlocks also pulls closer with light drop
        FogControlSettings positiveStart = defaults.withWater(defaults.water().withStartBlocks(10.0D));
        FogControlMath.FogResult darkPositiveStart = FogControlMath.compute(positiveStart, FogEnvironment.WATER, 192.0F, FogWeatherState.CLEAR, false, 0.0D);
        assertNotNull(darkPositiveStart);
        assertEquals(4.0F, darkPositiveStart.start(), EPS);
        assertEquals(12.0F, darkPositiveStart.end(), EPS);

        // Disabling water light leaves distance unchanged at light 0
        FogControlSettings lightOff = defaults.withWater(defaults.water().withLight(defaults.water().light().withEnabled(false)));
        FogControlMath.FogResult darkLightOff = FogControlMath.compute(lightOff, FogEnvironment.WATER, 192.0F, FogWeatherState.CLEAR, false, 0.0D);
        assertNotNull(darkLightOff);
        assertEquals(30.0F, darkLightOff.end(), EPS);
    }

    @Test
    void zeroAllocationComputeIntoMatchesComputeAcrossAllEnvironments() {
        FogControlSettings settings = FogControlSettings.DEFAULT
                .withConditionMultiplier(FogCondition.BLOOD_MOON, new FogMultiplier(0.75D, 0.85D));
        FogWeatherState state = new FogWeatherState(0.2D, 0.5D, 0.4D, 0.1D, 0.8D, 23100.0D);
        FogControlMath.MutableFogResult out = new FogControlMath.MutableFogResult();
        double waterLight = 5.0D;

        for (FogEnvironment env : FogEnvironment.values()) {
            FogControlMath.FogResult expected = FogControlMath.compute(settings, env, 192.0F, state, true, waterLight);
            boolean active = FogControlMath.computeInto(
                    settings, env, 192.0F,
                    state.sunny(), state.cloudy(), state.rain(), state.thunder(),
                    state.bloodMoon(), state.timeOfDayTicks(),
                    true, waterLight, out
            );
            assertNotNull(expected);
            assertTrue(active);
            assertEquals(expected.start(), out.start, EPS);
            assertEquals(expected.end(), out.end, EPS);
            assertEquals(expected.shape(), out.shape);
        }
    }

    @Test
    void endDragonPresencePullsEndFogEndTo75PercentAndTransitionsSmoothly() {
        FogControlSettings defaults = FogControlSettings.DEFAULT;

        // Dragon alive (presence = 1.0): 25% start (48m), 75% end (144m) at farPlane = 192m
        FogControlMath.FogResult dragonAlive = FogControlMath.compute(
                defaults, FogEnvironment.END, 192.0F, FogWeatherState.CLEAR, false, WaterLightFogMath.MAX_LIGHT_LEVEL, 1.0D
        );
        assertNotNull(dragonAlive);
        assertEquals(48.0F, dragonAlive.start(), EPS);
        assertEquals(144.0F, dragonAlive.end(), EPS);
        assertEquals(FogShapeMode.SPHERE, dragonAlive.shape());

        // Halfway transition after dragon death (presence = 0.5): 25% start (48m), 87.5% end (168m)
        FogControlMath.FogResult fading = FogControlMath.compute(
                defaults, FogEnvironment.END, 192.0F, FogWeatherState.CLEAR, false, WaterLightFogMath.MAX_LIGHT_LEVEL, 0.5D
        );
        assertNotNull(fading);
        assertEquals(48.0F, fading.start(), EPS);
        assertEquals(168.0F, fading.end(), EPS);

        // User-configured closer End fog (50%) is not pushed farther out by dragon presence
        FogControlSettings closerEnd = defaults.withEnd(defaults.end().withEndPercent(50.0D));
        FogControlMath.FogResult closerDragon = FogControlMath.compute(
                closerEnd, FogEnvironment.END, 192.0F, FogWeatherState.CLEAR, false, WaterLightFogMath.MAX_LIGHT_LEVEL, 1.0D
        );
        assertNotNull(closerDragon);
        assertEquals(96.0F, closerDragon.end(), EPS);
    }
}
