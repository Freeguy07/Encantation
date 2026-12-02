package com.encantation.fog;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FogControlMathTest {
    private static final float EPS = 1.0E-4F;
    private static final double EPS_D = 1.0E-6D;

    private record Result(float start, float end, FogShapeMode shape) {
    }

    private static FogWeatherState clearAt(double timeOfDayTicks) {
        return new FogWeatherState(0.0D, 0.0D, 0.0D, 0.0D, 0.0D, timeOfDayTicks);
    }

    private static Result compute(FogControlSettings settings, FogEnvironment env, float farPlane, FogWeatherState weather) {
        return compute(settings, env, farPlane, weather, false, WaterLightFogMath.MAX_LIGHT_LEVEL, 0.0D);
    }

    private static Result compute(FogControlSettings settings, FogEnvironment env, float farPlane, FogWeatherState weather, boolean closerWaterBiome) {
        return compute(settings, env, farPlane, weather, closerWaterBiome, WaterLightFogMath.MAX_LIGHT_LEVEL, 0.0D);
    }

    private static Result compute(FogControlSettings settings, FogEnvironment env, float farPlane, FogWeatherState weather, boolean closerWaterBiome, double waterLight) {
        return compute(settings, env, farPlane, weather, closerWaterBiome, waterLight, 0.0D);
    }

    private static Result compute(
            FogControlSettings settings,
            FogEnvironment env,
            float farPlane,
            FogWeatherState weather,
            boolean closerWaterBiome,
            double waterLight,
            double endDragonPresence
    ) {
        FogControlMath.MutableFogResult out = new FogControlMath.MutableFogResult();
        boolean active = FogControlMath.computeInto(
                settings, env, farPlane,
                weather.sunny(), weather.cloudy(), weather.rain(), weather.thunder(),
                weather.bloodMoon(), weather.timeOfDayTicks(),
                closerWaterBiome, waterLight, endDragonPresence, out
        );
        return active ? new Result(out.start, out.end, out.shape) : null;
    }

    @Test
    void defaultSettingsUseSphericalShapeAndCalibratedWeatherTargets() {
        FogControlSettings defaults = FogControlSettings.DEFAULT;

        // Clear (daytime): 55% start, 100% end, spherical
        Result clear = compute(defaults, FogEnvironment.TERRAIN, 100.0F, clearAt(6000.0D));
        assertNotNull(clear);
        assertEquals(55.0F, clear.start(), EPS);
        assertEquals(100.0F, clear.end(), EPS);
        assertEquals(FogShapeMode.SPHERE, clear.shape());

        // Sunny (daytime): 70% start, 100% end
        Result sunny = compute(defaults, FogEnvironment.TERRAIN, 100.0F, new FogWeatherState(1.0D, 0.0D, 0.0D, 0.0D, 0.0D, 6000.0D));
        assertNotNull(sunny);
        assertEquals(70.0F, sunny.start(), EPS);
        assertEquals(100.0F, sunny.end(), EPS);

        // Cloudy (daytime): 40% start, 90% end
        Result cloudy = compute(defaults, FogEnvironment.TERRAIN, 100.0F, new FogWeatherState(0.0D, 1.0D, 0.0D, 0.0D, 0.0D, 6000.0D));
        assertNotNull(cloudy);
        assertEquals(40.0F, cloudy.start(), EPS);
        assertEquals(90.0F, cloudy.end(), EPS);

        // Rain (daytime): 25% start, 70% end
        Result rain = compute(defaults, FogEnvironment.TERRAIN, 100.0F, new FogWeatherState(0.0D, 0.0D, 1.0D, 0.0D, 0.0D, 6000.0D));
        assertNotNull(rain);
        assertEquals(25.0F, rain.start(), EPS);
        assertEquals(70.0F, rain.end(), EPS);

        // Thunder (daytime, Minecraft rain=1 & thunder=1): 5% start, 55% end
        Result thunder = compute(defaults, FogEnvironment.TERRAIN, 100.0F, new FogWeatherState(0.0D, 0.0D, 1.0D, 1.0D, 0.0D, 6000.0D));
        assertNotNull(thunder);
        assertEquals(5.0F, thunder.start(), EPS);
        assertEquals(55.0F, thunder.end(), EPS);

        // Water, Nether, and End all default to SPHERE
        Result water = compute(defaults, FogEnvironment.WATER, 192.0F, FogWeatherState.CLEAR);
        assertNotNull(water);
        assertEquals(-8.0F, water.start(), EPS);
        assertEquals(50.0F, water.end(), EPS);
        assertEquals(FogShapeMode.SPHERE, water.shape());

        Result nether = compute(defaults, FogEnvironment.NETHER, 192.0F, FogWeatherState.CLEAR);
        assertNotNull(nether);
        assertEquals(9.6F, nether.start(), EPS);
        assertEquals(153.6F, nether.end(), EPS);
        assertEquals(FogShapeMode.SPHERE, nether.shape());

        Result end = compute(defaults, FogEnvironment.END, 192.0F, FogWeatherState.CLEAR);
        assertNotNull(end);
        assertEquals(67.2F, end.start(), EPS);
        assertEquals(192.0F, end.end(), EPS);
        assertEquals(FogShapeMode.SPHERE, end.shape());
    }

    @Test
    void nightFogExtendsThroughEarlyMorningAppliesAcrossWeathersAndClampsStartAtZero() {
        FogControlSettings defaults = FogControlSettings.DEFAULT;

        // Clear: Day 55/100 -> Night (18000) 5/100 -> Sunrise (0) 5/100 -> fades across [0, 2500] -> Mid-morning (2500) 55/100
        Result clearNight = compute(defaults, FogEnvironment.TERRAIN, 100.0F, clearAt(18000.0D));
        assertNotNull(clearNight);
        assertEquals(5.0F, clearNight.start(), EPS);
        assertEquals(100.0F, clearNight.end(), EPS);

        Result clearSunrise = compute(defaults, FogEnvironment.TERRAIN, 100.0F, clearAt(0.0D));
        assertNotNull(clearSunrise);
        assertEquals(5.0F, clearSunrise.start(), EPS);
        assertEquals(100.0F, clearSunrise.end(), EPS);

        Result clearPreMidnightWrap = compute(defaults, FogEnvironment.TERRAIN, 100.0F, clearAt(23999.99D));
        assertNotNull(clearPreMidnightWrap);
        assertEquals(5.0F, clearPreMidnightWrap.start(), 0.01F);
        assertEquals(100.0F, clearPreMidnightWrap.end(), 0.01F);

        // Immediately after tick 0, night fog is already fading back toward daytime values
        Result clearEarlyMorningFade = compute(defaults, FogEnvironment.TERRAIN, 100.0F, clearAt(500.0D));
        assertNotNull(clearEarlyMorningFade);
        assertTrue(clearEarlyMorningFade.start() > 5.0F && clearEarlyMorningFade.start() < 55.0F);
        assertEquals(100.0F, clearEarlyMorningFade.end(), EPS);

        Result clearAfterNightFade = compute(defaults, FogEnvironment.TERRAIN, 100.0F, clearAt(2500.0D));
        assertNotNull(clearAfterNightFade);
        assertEquals(55.0F, clearAfterNightFade.start(), EPS);
        assertEquals(100.0F, clearAfterNightFade.end(), EPS);

        // Sunny: Day 70/100 -> Night 20/100
        Result sunnyNight = compute(defaults, FogEnvironment.TERRAIN, 100.0F, new FogWeatherState(1.0D, 0.0D, 0.0D, 0.0D, 0.0D, 18000.0D));
        assertNotNull(sunnyNight);
        assertEquals(20.0F, sunnyNight.start(), EPS);
        assertEquals(100.0F, sunnyNight.end(), EPS);

        // Cloudy: Day 40/90 -> Night 0/90 (clamped at 0%, never negative)
        Result cloudyNight = compute(defaults, FogEnvironment.TERRAIN, 100.0F, new FogWeatherState(0.0D, 1.0D, 0.0D, 0.0D, 0.0D, 18000.0D));
        assertNotNull(cloudyNight);
        assertEquals(0.0F, cloudyNight.start(), EPS);
        assertEquals(90.0F, cloudyNight.end(), EPS);

        // Rain: Day 25/70 -> Night 0/70 (clamped at 0%, never negative), holds at sunrise tick 0
        FogWeatherState rainNight = new FogWeatherState(0.0D, 0.0D, 1.0D, 0.0D, 0.0D, 18000.0D);
        Result rainNightFog = compute(defaults, FogEnvironment.TERRAIN, 100.0F, rainNight);
        assertNotNull(rainNightFog);
        assertEquals(0.0F, rainNightFog.start(), EPS);
        assertEquals(70.0F, rainNightFog.end(), EPS);

        FogWeatherState rainMorning = new FogWeatherState(0.0D, 0.0D, 1.0D, 0.0D, 0.0D, 500.0D);
        Result rainMorningFog = compute(defaults, FogEnvironment.TERRAIN, 100.0F, rainMorning);
        assertNotNull(rainMorningFog);
        assertEquals(0.0F, rainMorningFog.start(), EPS);
        assertEquals(70.0F, rainMorningFog.end(), EPS);

        // Thunder: Day 5/55 -> Night 0/55 (clamped at 0%, never negative), holds at sunrise tick 0
        FogWeatherState thunderNight = new FogWeatherState(0.0D, 0.0D, 1.0D, 1.0D, 0.0D, 18000.0D);
        Result thunderNightFog = compute(defaults, FogEnvironment.TERRAIN, 100.0F, thunderNight);
        assertNotNull(thunderNightFog);
        assertEquals(0.0F, thunderNightFog.start(), EPS);
        assertEquals(55.0F, thunderNightFog.end(), EPS);

        FogWeatherState thunderMorning = new FogWeatherState(0.0D, 0.0D, 1.0D, 1.0D, 0.0D, 500.0D);
        Result thunderMorningFog = compute(defaults, FogEnvironment.TERRAIN, 100.0F, thunderMorning);
        assertNotNull(thunderMorningFog);
        assertEquals(0.0F, thunderMorningFog.start(), EPS);
        assertEquals(55.0F, thunderMorningFog.end(), EPS);

        // Halfway through night fade-out (1250 is halfway between 0 and 2500 -> -25.0% start, 0.0% end)
        FogControlMath.TimeOfDayOffset fadeMid = FogControlMath.timeOfDayOffset(defaults, clearAt(1250.0D));
        assertEquals(-25.0D, fadeMid.startOffsetPercent(), EPS_D);
        assertEquals(0.0D, fadeMid.endOffsetPercent(), EPS_D);

        // Disabling time-of-day fog removes all offsets
        FogControlMath.TimeOfDayOffset disabledOffset = FogControlMath.timeOfDayOffset(
                defaults.withTimeOfDay(defaults.timeOfDay().withEnabled(false)),
                clearAt(18000.0D)
        );
        assertEquals(0.0D, disabledOffset.startOffsetPercent(), EPS_D);
        assertEquals(0.0D, disabledOffset.endOffsetPercent(), EPS_D);
    }

    @Test
    void disabledMasterOrEnvironmentReturnsNull() {
        FogControlSettings defaults = FogControlSettings.DEFAULT;
        FogControlSettings masterOff = defaults.withEnabled(false);
        for (FogEnvironment env : FogEnvironment.values()) {
            assertNull(compute(masterOff, env, 192.0F, FogWeatherState.CLEAR));
        }

        assertNull(compute(defaults.withTerrain(defaults.terrain().withEnabled(false)), FogEnvironment.TERRAIN, 192.0F, FogWeatherState.CLEAR));
        assertNull(compute(defaults.withWater(defaults.water().withEnabled(false)), FogEnvironment.WATER, 192.0F, FogWeatherState.CLEAR));
        assertNull(compute(defaults.withNether(defaults.nether().withEnabled(false)), FogEnvironment.NETHER, 192.0F, FogWeatherState.CLEAR));
        assertNull(compute(defaults.withEnd(defaults.end().withEnabled(false)), FogEnvironment.END, 192.0F, FogWeatherState.CLEAR));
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

        Result result = compute(inverted, FogEnvironment.TERRAIN, 100.0F, FogWeatherState.CLEAR);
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

        FogWeatherState pureRain = new FogWeatherState(0.0D, 0.0D, 1.0D, 0.0D, 0.0D, FogWeatherState.NO_TIME_OF_DAY);
        FogControlMath.CombinedMultiplier rainMult = FogControlMath.combinedConditionMultiplier(settings, pureRain);
        assertEquals(0.50D, rainMult.start(), EPS_D);
        assertEquals(0.70D, rainMult.end(), EPS_D);

        FogWeatherState fullThunder = new FogWeatherState(0.0D, 0.0D, 1.0D, 1.0D, 0.0D, FogWeatherState.NO_TIME_OF_DAY);
        FogControlMath.CombinedMultiplier thunderMult = FogControlMath.combinedConditionMultiplier(settings, fullThunder);
        assertEquals(0.30D, thunderMult.start(), EPS_D);
        assertEquals(0.50D, thunderMult.end(), EPS_D);

        FogWeatherState halfThunder = new FogWeatherState(0.0D, 0.0D, 1.0D, 0.5D, 0.0D, FogWeatherState.NO_TIME_OF_DAY);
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

        FogWeatherState cloudyBloodMoon = new FogWeatherState(0.0D, 1.0D, 0.0D, 0.0D, 1.0D, FogWeatherState.NO_TIME_OF_DAY);
        Result result = compute(settings, FogEnvironment.TERRAIN, 100.0F, cloudyBloodMoon);
        assertNotNull(result);
        assertEquals(32.0F, result.start(), EPS);
        assertEquals(54.0F, result.end(), EPS);

        FogControlSettings pushOut = settings
                .withConditionMultiplier(FogCondition.SUNNY, new FogMultiplier(2.0D, 2.0D))
                .withConditionMultiplier(FogCondition.BLOOD_MOON, new FogMultiplier(1.5D, 1.5D));
        FogWeatherState sunnyBloodMoon = new FogWeatherState(1.0D, 0.0D, 0.0D, 0.0D, 1.0D, FogWeatherState.NO_TIME_OF_DAY);
        FogControlMath.CombinedMultiplier stacked = FogControlMath.combinedConditionMultiplier(pushOut, sunnyBloodMoon);
        assertEquals(3.0D, stacked.start(), EPS_D);
        assertEquals(3.0D, stacked.end(), EPS_D);
    }

    @Test
    void weatherMultipliersToggleAndNonTerrainEnvironmentsIgnoreWeatherAndTime() {
        FogControlSettings settings = FogControlSettings.DEFAULT
                .withConditionMultiplier(FogCondition.RAIN, new FogMultiplier(0.25D, 0.25D));
        FogWeatherState rainNight = new FogWeatherState(0.0D, 0.0D, 1.0D, 0.0D, 0.0D, 18000.0D);

        Result withWeatherOff = compute(
                settings.withWeatherMultipliersEnabled(false)
                        .withTimeOfDay(settings.timeOfDay().withEnabled(false)),
                FogEnvironment.TERRAIN, 200.0F, rainNight
        );
        assertNotNull(withWeatherOff);
        assertEquals(110.0F, withWeatherOff.start(), EPS);
        assertEquals(200.0F, withWeatherOff.end(), EPS);

        Result water = compute(settings, FogEnvironment.WATER, 200.0F, rainNight);
        assertNotNull(water);
        assertEquals(-8.0F, water.start(), EPS);
        assertEquals(50.0F, water.end(), EPS);

        Result nether = compute(settings, FogEnvironment.NETHER, 200.0F, rainNight);
        assertNotNull(nether);
        assertEquals(10.0F, nether.start(), EPS);
        assertEquals(160.0F, nether.end(), EPS);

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
                .withTimeOfDay(defaults.timeOfDay().withNightStartOffsetPercent(-999.0D).withNightEndOffsetPercent(999.0D))
                .withConditionMultiplier(FogCondition.RAIN, new FogMultiplier(0.0D, 10.0D));

        assertEquals(FogControlSettings.DEFAULT_TERRAIN_START_PERCENT, sanitized.terrain().startPercent(), EPS_D);
        assertEquals(FogControlSettings.MAX_END_PERCENT, sanitized.terrain().endPercent(), EPS_D);
        assertEquals(FogControlSettings.MIN_WATER_START_BLOCKS, sanitized.water().startBlocks(), EPS_D);
        assertEquals(FogControlSettings.MAX_WATER_END_BLOCKS, sanitized.water().endBlocks(), EPS_D);
        assertEquals(FogControlSettings.MIN_WATER_END_BLOCKS, sanitized.water().closerBiomeEndBlocks(), EPS_D);
        assertEquals(FogControlSettings.MIN_TIME_OFFSET_PERCENT, sanitized.timeOfDay().nightStartOffsetPercent(), EPS_D);
        assertEquals(FogControlSettings.MAX_TIME_OFFSET_PERCENT, sanitized.timeOfDay().nightEndOffsetPercent(), EPS_D);
        assertEquals(FogMultiplier.MIN, sanitized.multiplierFor(FogCondition.RAIN).start(), EPS_D);
        assertEquals(FogMultiplier.MAX, sanitized.multiplierFor(FogCondition.RAIN).end(), EPS_D);
    }

    @Test
    void waterFogUsesBiomeTargetsWithoutWaterVisionScalingAndClampsToRenderDistance() {
        FogControlSettings defaults = FogControlSettings.DEFAULT;

        // Normal biome: always targets 50 blocks (no vanilla waterVision expansion)
        Result normal = compute(defaults, FogEnvironment.WATER, 192.0F, FogWeatherState.CLEAR, false);
        assertNotNull(normal);
        assertEquals(-8.0F, normal.start(), EPS);
        assertEquals(50.0F, normal.end(), EPS);

        // HAS_CLOSER_WATER_FOG biome (e.g. swamp): always targets 30 blocks
        Result swamp = compute(defaults, FogEnvironment.WATER, 192.0F, FogWeatherState.CLEAR, true);
        assertNotNull(swamp);
        assertEquals(-8.0F, swamp.start(), EPS);
        assertEquals(30.0F, swamp.end(), EPS);

        // Small farPlaneDistance (20m) clamps normal water end cleanly to farPlaneDistance
        Result lowRenderDist = compute(defaults, FogEnvironment.WATER, 20.0F, FogWeatherState.CLEAR, false);
        assertNotNull(lowRenderDist);
        assertEquals(20.0F, lowRenderDist.end(), EPS);
    }

    @Test
    void waterFogPullsCloserAsLightLevelDrops() {
        FogControlSettings defaults = FogControlSettings.DEFAULT;

        // Normal biome: bright (14) -> 50m, mid (7) -> 35m, dark (0) -> 20m
        Result bright = compute(defaults, FogEnvironment.WATER, 192.0F, FogWeatherState.CLEAR, false, 14.0D);
        Result dim = compute(defaults, FogEnvironment.WATER, 192.0F, FogWeatherState.CLEAR, false, 7.0D);
        Result dark = compute(defaults, FogEnvironment.WATER, 192.0F, FogWeatherState.CLEAR, false, 0.0D);
        assertNotNull(bright);
        assertNotNull(dim);
        assertNotNull(dark);
        assertEquals(-8.0F, bright.start(), EPS);
        assertEquals(50.0F, bright.end(), EPS);
        assertEquals(-8.0F, dim.start(), EPS);
        assertEquals(35.0F, dim.end(), EPS);
        assertEquals(-8.0F, dark.start(), EPS);
        assertEquals(20.0F, dark.end(), EPS);

        // Closer water fog biome (e.g. swamp): bright (14) -> 30m, dark (0) -> 12m
        Result darkSwamp = compute(defaults, FogEnvironment.WATER, 192.0F, FogWeatherState.CLEAR, true, 0.0D);
        assertNotNull(darkSwamp);
        assertEquals(-8.0F, darkSwamp.start(), EPS);
        assertEquals(12.0F, darkSwamp.end(), EPS);

        // Positive startBlocks also pulls closer with light drop
        FogControlSettings positiveStart = defaults.withWater(defaults.water().withStartBlocks(10.0D));
        Result darkPositiveStart = compute(positiveStart, FogEnvironment.WATER, 192.0F, FogWeatherState.CLEAR, false, 0.0D);
        assertNotNull(darkPositiveStart);
        assertEquals(4.0F, darkPositiveStart.start(), EPS);
        assertEquals(20.0F, darkPositiveStart.end(), EPS);

        // Disabling water light leaves distance unchanged at light 0
        FogControlSettings lightOff = defaults.withWater(defaults.water().withLight(defaults.water().light().withEnabled(false)));
        Result darkLightOff = compute(lightOff, FogEnvironment.WATER, 192.0F, FogWeatherState.CLEAR, false, 0.0D);
        assertNotNull(darkLightOff);
        assertEquals(50.0F, darkLightOff.end(), EPS);
    }

    @Test
    void zeroAllocationComputeIntoProducesValidOrderedRangesAcrossAllEnvironments() {
        FogControlSettings settings = FogControlSettings.DEFAULT
                .withConditionMultiplier(FogCondition.BLOOD_MOON, new FogMultiplier(0.75D, 0.85D));
        FogWeatherState state = new FogWeatherState(0.2D, 0.5D, 0.4D, 0.1D, 0.8D, 23100.0D);
        FogControlMath.MutableFogResult out = new FogControlMath.MutableFogResult();
        double waterLight = 5.0D;

        for (FogEnvironment env : FogEnvironment.values()) {
            boolean active = FogControlMath.computeInto(
                    settings, env, 192.0F,
                    state.sunny(), state.cloudy(), state.rain(), state.thunder(),
                    state.bloodMoon(), state.timeOfDayTicks(),
                    true, waterLight, 0.0D, out
            );
            assertTrue(active);
            assertTrue(out.end >= out.start + FogControlMath.MIN_FOG_SPAN - EPS);
            assertNotNull(out.shape);
        }
    }

    @Test
    void endDragonPresencePullsEndFogEndTo75PercentAndTransitionsSmoothly() {
        FogControlSettings defaults = FogControlSettings.DEFAULT;

        // Dragon alive (presence = 1.0): 35% start (67.2m), 75% end (144m) at farPlane = 192m
        Result dragonAlive = compute(
                defaults, FogEnvironment.END, 192.0F, FogWeatherState.CLEAR, false, WaterLightFogMath.MAX_LIGHT_LEVEL, 1.0D
        );
        assertNotNull(dragonAlive);
        assertEquals(67.2F, dragonAlive.start(), EPS);
        assertEquals(144.0F, dragonAlive.end(), EPS);
        assertEquals(FogShapeMode.SPHERE, dragonAlive.shape());

        // Halfway transition after dragon death (presence = 0.5): 35% start (67.2m), 87.5% end (168m)
        Result fading = compute(
                defaults, FogEnvironment.END, 192.0F, FogWeatherState.CLEAR, false, WaterLightFogMath.MAX_LIGHT_LEVEL, 0.5D
        );
        assertNotNull(fading);
        assertEquals(67.2F, fading.start(), EPS);
        assertEquals(168.0F, fading.end(), EPS);

        // User-configured closer End fog (50%) is not pushed farther out by dragon presence
        FogControlSettings closerEnd = defaults.withEnd(defaults.end().withEndPercent(50.0D));
        Result closerDragon = compute(
                closerEnd, FogEnvironment.END, 192.0F, FogWeatherState.CLEAR, false, WaterLightFogMath.MAX_LIGHT_LEVEL, 1.0D
        );
        assertNotNull(closerDragon);
        assertEquals(96.0F, closerDragon.end(), EPS);
    }
}
