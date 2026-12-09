package com.encantation.fog;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FogControlSettingsTest {
    private static final double EPS = 1.0E-9D;

    @Test
    void nullSubRecordsAndMultipliersFallBackToDefaults() {
        FogControlSettings settings = new FogControlSettings(
                true, null, Double.NaN, true, null, null, null, null, null,
                FogControlSettings.DEFAULT_END_REMOVE_BOSS_FOG
        );
        assertEquals(FogControlSettings.DEFAULT, settings);
        assertEquals(50.0D, settings.horizonBlendPercent(), EPS);
        for (FogCondition condition : FogCondition.cachedValues()) {
            assertSame(condition.defaultMultiplier(), settings.multiplierFor(condition));
        }
        assertSame(FogMultiplier.IDENTITY, settings.multiplierFor(null));
    }

    @Test
    void horizonBlendDefaultsToFiftyPercentAndRespectsMasterToggle() {
        FogControlSettings defaults = FogControlSettings.DEFAULT;
        assertEquals(50.0D, defaults.horizonBlendPercent(), EPS);
        assertTrue(defaults.isHorizonBlendActive());

        // Master toggle OFF disables horizon blend
        assertFalse(defaults.withEnabled(false).isHorizonBlendActive());

        // Terrain distance override OFF still permits horizon color blending when master is ON
        FogControlSettings terrainDistanceOff = defaults.withTerrain(defaults.terrain().withEnabled(false));
        assertTrue(terrainDistanceOff.isHorizonBlendActive());

        // 0% disables horizon blend cleanly
        FogControlSettings zeroBlend = defaults.withHorizonBlendPercent(0.0D);
        assertEquals(0.0D, zeroBlend.horizonBlendPercent(), EPS);
        assertFalse(zeroBlend.isHorizonBlendActive());

        // Out-of-range values clamp cleanly into [0, 100]
        assertEquals(0.0D, defaults.withHorizonBlendPercent(-15.0D).horizonBlendPercent(), EPS);
        assertEquals(100.0D, defaults.withHorizonBlendPercent(250.0D).horizonBlendPercent(), EPS);
        assertEquals(50.0D, defaults.withHorizonBlendPercent(Double.NaN).horizonBlendPercent(), EPS);
    }

    @Test
    void waterLightActiveRespectsMasterToggleAndLightToggle() {
        FogControlSettings defaults = FogControlSettings.DEFAULT;
        assertTrue(defaults.isWaterLightActive());

        // Master toggle OFF disables water light color even if light toggle is ON
        assertFalse(defaults.withEnabled(false).isWaterLightActive());

        // Water distance override OFF still permits water light color when master & light are ON
        FogControlSettings waterDistanceOff = defaults.withWater(defaults.water().withEnabled(false));
        assertTrue(waterDistanceOff.isWaterLightActive());

        // Light toggle OFF disables water light color
        FogControlSettings lightOff = defaults.withWater(defaults.water().withLight(defaults.water().light().withEnabled(false)));
        assertFalse(lightOff.isWaterLightActive());
    }

    @Test
    void subRecordsSanitizeNonFiniteAndOutOfRangeValues() {
        DimensionFogSettings dim = new DimensionFogSettings(true, Double.POSITIVE_INFINITY, Double.NaN, null);
        assertEquals(FogControlSettings.DEFAULT_TERRAIN_START_PERCENT, dim.startPercent(), EPS);
        assertEquals(FogControlSettings.DEFAULT_TERRAIN_END_PERCENT, dim.endPercent(), EPS);
        assertEquals(FogShapeMode.SPHERE, dim.shape());

        TimeOfDayFogSettings tod = new TimeOfDayFogSettings(true, Double.NaN, -500.0D);
        assertEquals(FogControlSettings.DEFAULT_NIGHT_START_OFFSET_PERCENT, tod.nightStartOffsetPercent(), EPS);
        assertEquals(FogControlSettings.MIN_TIME_OFFSET_PERCENT, tod.nightEndOffsetPercent(), EPS);

        WaterFogSettings water = new WaterFogSettings(true, Double.NEGATIVE_INFINITY, 9999.0D, -10.0D, null, null);
        assertEquals(FogControlSettings.DEFAULT_WATER_START_BLOCKS, water.startBlocks(), EPS);
        assertEquals(FogControlSettings.MAX_WATER_END_BLOCKS, water.endBlocks(), EPS);
        assertEquals(FogControlSettings.MIN_WATER_END_BLOCKS, water.closerBiomeEndBlocks(), EPS);
        assertEquals(FogControlSettings.DEFAULT_WATER_SHAPE, water.shape());
        assertEquals(WaterLightFogSettings.DEFAULT, water.light());
    }

    @Test
    void conditionMultiplierWithersAreImmutableAndPartialMapsFillDefaults() {
        FogControlSettings partial = new FogControlSettings(
                true,
                FogControlSettings.DEFAULT_TERRAIN,
                FogControlSettings.DEFAULT_HORIZON_BLEND_PERCENT,
                true,
                Map.of(FogCondition.RAIN, new FogMultiplier(0.4D, 0.6D)),
                TimeOfDayFogSettings.DEFAULT,
                WaterFogSettings.DEFAULT,
                FogControlSettings.DEFAULT_NETHER,
                FogControlSettings.DEFAULT_END,
                FogControlSettings.DEFAULT_END_REMOVE_BOSS_FOG
        );
        assertEquals(0.4D, partial.multiplierFor(FogCondition.RAIN).start(), EPS);
        assertSame(FogCondition.SUNNY.defaultMultiplier(), partial.multiplierFor(FogCondition.SUNNY));

        FogControlSettings updated = partial.withConditionMultiplier(FogCondition.THUNDER, new FogMultiplier(0.2D, 0.5D));
        assertEquals(0.2D, updated.multiplierFor(FogCondition.THUNDER).start(), EPS);
        assertSame(FogCondition.THUNDER.defaultMultiplier(), partial.multiplierFor(FogCondition.THUNDER));
        assertSame(partial, partial.withConditionMultiplier(null, FogMultiplier.IDENTITY));
    }

    @Test
    void endDefaultsUseCalibratedRangeAndRemoveBossFogByDefault() {
        FogControlSettings defaults = FogControlSettings.DEFAULT;
        assertEquals(35.0D, defaults.end().startPercent(), EPS);
        assertEquals(100.0D, defaults.end().endPercent(), EPS);
        assertEquals(FogShapeMode.SPHERE, defaults.end().shape());
        assertTrue(defaults.removeEndBossFog());

        FogControlSettings keepBossFog = defaults.withRemoveEndBossFog(false);
        assertFalse(keepBossFog.removeEndBossFog());
        assertTrue(defaults.removeEndBossFog());
    }

    @Test
    void screenSpaceHorizonFogAndMorningMistSoftnessDefaultsAndClamping() {
        FogControlSettings defaults = FogControlSettings.DEFAULT;
        assertTrue(defaults.screenSpaceHorizonFogEnabled());
        assertTrue(defaults.isScreenSpaceHorizonFogActive());
        assertFalse(defaults.withEnabled(false).isScreenSpaceHorizonFogActive());
        assertFalse(defaults.withScreenSpaceHorizonFogEnabled(false).isScreenSpaceHorizonFogActive());

        TimeOfDayFogSettings tod = defaults.timeOfDay();
        assertEquals(TimeOfDayFogSettings.DEFAULT_MORNING_MIST_SOFTNESS, tod.morningMistSoftness(), EPS);
        assertEquals(0.0D, tod.withMorningMistSoftness(-0.5D).morningMistSoftness(), EPS);
        assertEquals(1.0D, tod.withMorningMistSoftness(2.5D).morningMistSoftness(), EPS);
        assertEquals(TimeOfDayFogSettings.DEFAULT_MORNING_MIST_SOFTNESS, tod.withMorningMistSoftness(Double.NaN).morningMistSoftness(), EPS);
        assertEquals(0.35D, tod.withMorningMistSoftness(0.35D).morningMistSoftness(), EPS);
    }
}
