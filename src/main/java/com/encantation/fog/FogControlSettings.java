package com.encantation.fog;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/**
 * Immutable configuration snapshot for authoritative fog overrides,
 * weather/overlay condition multipliers, time-of-day shifts, and per-environment overrides.
 */
public record FogControlSettings(
        boolean enabled,
        DimensionFogSettings terrain,
        double horizonBlendPercent,
        boolean screenSpaceHorizonFogEnabled,
        boolean distantWaterOpacityEnabled,
        double distantWaterFresnelStrength,
        boolean weatherMultipliersEnabled,
        Map<FogCondition, FogMultiplier> conditionMultipliers,
        TimeOfDayFogSettings timeOfDay,
        WaterFogSettings water,
        DimensionFogSettings nether,
        DimensionFogSettings end,
        boolean removeEndBossFog
) {
    public static final double MIN_START_PERCENT = 0.0D;
    public static final double MAX_START_PERCENT = 200.0D;
    public static final double MIN_END_PERCENT = 5.0D;
    public static final double MAX_END_PERCENT = 300.0D;

    public static final double MIN_HORIZON_BLEND_PERCENT = FogHorizonBlendMath.MIN_HORIZON_BLEND_PERCENT;
    public static final double MAX_HORIZON_BLEND_PERCENT = FogHorizonBlendMath.MAX_HORIZON_BLEND_PERCENT;
    public static final double DEFAULT_HORIZON_BLEND_PERCENT = FogHorizonBlendMath.DEFAULT_HORIZON_BLEND_PERCENT;
    public static final boolean DEFAULT_SCREEN_SPACE_HORIZON_FOG_ENABLED = true;
    public static final boolean DEFAULT_DISTANT_WATER_OPACITY_ENABLED = DistantWaterOpacityMath.DEFAULT_ENABLED;
    public static final double MIN_DISTANT_WATER_FRESNEL_STRENGTH = DistantWaterOpacityMath.MIN_FRESNEL_STRENGTH;
    public static final double MAX_DISTANT_WATER_FRESNEL_STRENGTH = DistantWaterOpacityMath.MAX_FRESNEL_STRENGTH;
    public static final double DEFAULT_DISTANT_WATER_FRESNEL_STRENGTH = DistantWaterOpacityMath.DEFAULT_FRESNEL_STRENGTH;

    public static final double MIN_WATER_START_BLOCKS = -64.0D;
    public static final double MAX_WATER_START_BLOCKS = 128.0D;
    public static final double MIN_WATER_END_BLOCKS = 4.0D;
    public static final double MAX_WATER_END_BLOCKS = 512.0D;

    public static final double MIN_TIME_OFFSET_PERCENT = -50.0D;
    public static final double MAX_TIME_OFFSET_PERCENT = 50.0D;

    public static final boolean DEFAULT_ENABLED = true;

    public static final boolean DEFAULT_TERRAIN_ENABLED = true;
    public static final double DEFAULT_TERRAIN_START_PERCENT = 55.0D;
    public static final double DEFAULT_TERRAIN_END_PERCENT = 100.0D;
    public static final FogShapeMode DEFAULT_TERRAIN_SHAPE = FogShapeMode.SPHERE;

    public static final boolean DEFAULT_WEATHER_MULTIPLIERS_ENABLED = true;

    public static final boolean DEFAULT_TIME_OF_DAY_FOG_ENABLED = true;
    public static final double DEFAULT_NIGHT_START_OFFSET_PERCENT = -50.0D;
    public static final double DEFAULT_NIGHT_END_OFFSET_PERCENT = 0.0D;

    public static final boolean DEFAULT_WATER_ENABLED = true;
    public static final double DEFAULT_WATER_START_BLOCKS = -8.0D;
    public static final double DEFAULT_WATER_END_BLOCKS = 50.0D;
    public static final double DEFAULT_WATER_CLOSER_BIOME_END_BLOCKS = 30.0D;
    public static final FogShapeMode DEFAULT_WATER_SHAPE = FogShapeMode.SPHERE;

    public static final boolean DEFAULT_NETHER_ENABLED = true;
    public static final double DEFAULT_NETHER_START_PERCENT = 5.0D;
    public static final double DEFAULT_NETHER_END_PERCENT = 80.0D;
    public static final FogShapeMode DEFAULT_NETHER_SHAPE = FogShapeMode.SPHERE;

    public static final boolean DEFAULT_END_ENABLED = true;
    public static final double DEFAULT_END_START_PERCENT = 35.0D;
    public static final double DEFAULT_END_END_PERCENT = 100.0D;
    public static final FogShapeMode DEFAULT_END_SHAPE = FogShapeMode.SPHERE;
    public static final boolean DEFAULT_END_REMOVE_BOSS_FOG = true;

    public static final DimensionFogSettings DEFAULT_TERRAIN = new DimensionFogSettings(
            DEFAULT_TERRAIN_ENABLED,
            DEFAULT_TERRAIN_START_PERCENT,
            DEFAULT_TERRAIN_END_PERCENT,
            DEFAULT_TERRAIN_SHAPE
    );

    public static final DimensionFogSettings DEFAULT_NETHER = new DimensionFogSettings(
            DEFAULT_NETHER_ENABLED,
            DEFAULT_NETHER_START_PERCENT,
            DEFAULT_NETHER_END_PERCENT,
            DEFAULT_NETHER_SHAPE
    );

    public static final DimensionFogSettings DEFAULT_END = new DimensionFogSettings(
            DEFAULT_END_ENABLED,
            DEFAULT_END_START_PERCENT,
            DEFAULT_END_END_PERCENT,
            DEFAULT_END_SHAPE
    );

    public static final FogControlSettings DEFAULT = new FogControlSettings(
            DEFAULT_ENABLED,
            DEFAULT_TERRAIN,
            DEFAULT_HORIZON_BLEND_PERCENT,
            DEFAULT_SCREEN_SPACE_HORIZON_FOG_ENABLED,
            DEFAULT_DISTANT_WATER_OPACITY_ENABLED,
            DEFAULT_DISTANT_WATER_FRESNEL_STRENGTH,
            DEFAULT_WEATHER_MULTIPLIERS_ENABLED,
            defaultConditionMultipliers(),
            TimeOfDayFogSettings.DEFAULT,
            WaterFogSettings.DEFAULT,
            DEFAULT_NETHER,
            DEFAULT_END,
            DEFAULT_END_REMOVE_BOSS_FOG
    );

    public FogControlSettings(
            boolean enabled,
            DimensionFogSettings terrain,
            double horizonBlendPercent,
            boolean weatherMultipliersEnabled,
            Map<FogCondition, FogMultiplier> conditionMultipliers,
            TimeOfDayFogSettings timeOfDay,
            WaterFogSettings water,
            DimensionFogSettings nether,
            DimensionFogSettings end,
            boolean removeEndBossFog
    ) {
        this(
                enabled,
                terrain,
                horizonBlendPercent,
                DEFAULT_SCREEN_SPACE_HORIZON_FOG_ENABLED,
                DEFAULT_DISTANT_WATER_OPACITY_ENABLED,
                DEFAULT_DISTANT_WATER_FRESNEL_STRENGTH,
                weatherMultipliersEnabled,
                conditionMultipliers,
                timeOfDay,
                water,
                nether,
                end,
                removeEndBossFog
        );
    }

    public FogControlSettings(
            boolean enabled,
            DimensionFogSettings terrain,
            double horizonBlendPercent,
            boolean screenSpaceHorizonFogEnabled,
            boolean weatherMultipliersEnabled,
            Map<FogCondition, FogMultiplier> conditionMultipliers,
            TimeOfDayFogSettings timeOfDay,
            WaterFogSettings water,
            DimensionFogSettings nether,
            DimensionFogSettings end,
            boolean removeEndBossFog
    ) {
        this(
                enabled,
                terrain,
                horizonBlendPercent,
                screenSpaceHorizonFogEnabled,
                DEFAULT_DISTANT_WATER_OPACITY_ENABLED,
                DEFAULT_DISTANT_WATER_FRESNEL_STRENGTH,
                weatherMultipliersEnabled,
                conditionMultipliers,
                timeOfDay,
                water,
                nether,
                end,
                removeEndBossFog
        );
    }

    public FogControlSettings {
        terrain = terrain != null ? terrain : DEFAULT_TERRAIN;
        horizonBlendPercent = FogHorizonBlendMath.sanitizeBlendPercent(horizonBlendPercent);
        distantWaterFresnelStrength = DistantWaterOpacityMath.sanitizeFresnelStrength(distantWaterFresnelStrength);
        conditionMultipliers = normalizeMultipliers(conditionMultipliers);
        timeOfDay = timeOfDay != null ? timeOfDay : TimeOfDayFogSettings.DEFAULT;
        water = water != null ? water : WaterFogSettings.DEFAULT;
        nether = nether != null ? nether : DEFAULT_NETHER;
        end = end != null ? end : DEFAULT_END;
    }

    /**
     * Returns whether underwater light-level fog tinting should run.
     * Gated on the master {@link #enabled()} toggle as well as {@link WaterLightFogSettings#enabled()}.
     */
    public boolean isWaterLightActive() {
        return this.enabled && this.water.light().enabled();
    }

    /**
     * Returns whether terrain fog color horizon blending should run.
     * Gated on the master {@link #enabled()} toggle and a positive {@link #horizonBlendPercent()}.
     */
    public boolean isHorizonBlendActive() {
        return this.enabled && this.horizonBlendPercent > 0.0D;
    }

    /**
     * Returns whether the Overworld screen-space depth horizon fog post-pass is enabled.
     * Gated on the master {@link #enabled()} toggle as well as {@link #screenSpaceHorizonFogEnabled()}.
     */
    public boolean isScreenSpaceHorizonFogActive() {
        return this.enabled && this.screenSpaceHorizonFogEnabled;
    }

    /**
     * Returns whether distance-based water opacity in the screen-space horizon depth fog post-pass is active.
     * Gated on {@link #isScreenSpaceHorizonFogActive()} as well as {@link #distantWaterOpacityEnabled()}.
     */
    public boolean isDistantWaterOpacityActive() {
        return isScreenSpaceHorizonFogActive() && this.distantWaterOpacityEnabled;
    }

    public FogMultiplier multiplierFor(FogCondition condition) {
        if (condition == null) {
            return FogMultiplier.IDENTITY;
        }
        FogMultiplier mult = this.conditionMultipliers.get(condition);
        return mult != null ? mult : condition.defaultMultiplier();
    }

    public FogControlSettings withEnabled(boolean value) {
        return new FogControlSettings(
                value, terrain, horizonBlendPercent, screenSpaceHorizonFogEnabled, distantWaterOpacityEnabled, distantWaterFresnelStrength, weatherMultipliersEnabled, conditionMultipliers, timeOfDay, water, nether, end, removeEndBossFog
        );
    }

    public FogControlSettings withTerrain(DimensionFogSettings value) {
        return new FogControlSettings(
                enabled, value, horizonBlendPercent, screenSpaceHorizonFogEnabled, distantWaterOpacityEnabled, distantWaterFresnelStrength, weatherMultipliersEnabled, conditionMultipliers, timeOfDay, water, nether, end, removeEndBossFog
        );
    }

    public FogControlSettings withHorizonBlendPercent(double value) {
        return new FogControlSettings(
                enabled, terrain, value, screenSpaceHorizonFogEnabled, distantWaterOpacityEnabled, distantWaterFresnelStrength, weatherMultipliersEnabled, conditionMultipliers, timeOfDay, water, nether, end, removeEndBossFog
        );
    }

    public FogControlSettings withScreenSpaceHorizonFogEnabled(boolean value) {
        return new FogControlSettings(
                enabled, terrain, horizonBlendPercent, value, distantWaterOpacityEnabled, distantWaterFresnelStrength, weatherMultipliersEnabled, conditionMultipliers, timeOfDay, water, nether, end, removeEndBossFog
        );
    }

    public FogControlSettings withDistantWaterOpacityEnabled(boolean value) {
        return new FogControlSettings(
                enabled, terrain, horizonBlendPercent, screenSpaceHorizonFogEnabled, value, distantWaterFresnelStrength, weatherMultipliersEnabled, conditionMultipliers, timeOfDay, water, nether, end, removeEndBossFog
        );
    }

    public FogControlSettings withDistantWaterFresnelStrength(double value) {
        return new FogControlSettings(
                enabled, terrain, horizonBlendPercent, screenSpaceHorizonFogEnabled, distantWaterOpacityEnabled, value, weatherMultipliersEnabled, conditionMultipliers, timeOfDay, water, nether, end, removeEndBossFog
        );
    }

    public FogControlSettings withWeatherMultipliersEnabled(boolean value) {
        return new FogControlSettings(
                enabled, terrain, horizonBlendPercent, screenSpaceHorizonFogEnabled, distantWaterOpacityEnabled, distantWaterFresnelStrength, value, conditionMultipliers, timeOfDay, water, nether, end, removeEndBossFog
        );
    }

    public FogControlSettings withConditionMultiplier(FogCondition condition, FogMultiplier multiplier) {
        if (condition == null) {
            return this;
        }
        EnumMap<FogCondition, FogMultiplier> updated = new EnumMap<>(FogCondition.class);
        updated.putAll(this.conditionMultipliers);
        updated.put(condition, multiplier != null ? multiplier : condition.defaultMultiplier());
        return new FogControlSettings(
                enabled, terrain, horizonBlendPercent, screenSpaceHorizonFogEnabled, distantWaterOpacityEnabled, distantWaterFresnelStrength, weatherMultipliersEnabled, updated, timeOfDay, water, nether, end, removeEndBossFog
        );
    }

    public FogControlSettings withTimeOfDay(TimeOfDayFogSettings value) {
        return new FogControlSettings(
                enabled, terrain, horizonBlendPercent, screenSpaceHorizonFogEnabled, distantWaterOpacityEnabled, distantWaterFresnelStrength, weatherMultipliersEnabled, conditionMultipliers, value, water, nether, end, removeEndBossFog
        );
    }

    public FogControlSettings withWater(WaterFogSettings value) {
        return new FogControlSettings(
                enabled, terrain, horizonBlendPercent, screenSpaceHorizonFogEnabled, distantWaterOpacityEnabled, distantWaterFresnelStrength, weatherMultipliersEnabled, conditionMultipliers, timeOfDay, value, nether, end, removeEndBossFog
        );
    }

    public FogControlSettings withNether(DimensionFogSettings value) {
        return new FogControlSettings(
                enabled, terrain, horizonBlendPercent, screenSpaceHorizonFogEnabled, distantWaterOpacityEnabled, distantWaterFresnelStrength, weatherMultipliersEnabled, conditionMultipliers, timeOfDay, water, value, end, removeEndBossFog
        );
    }

    public FogControlSettings withEnd(DimensionFogSettings value) {
        return new FogControlSettings(
                enabled, terrain, horizonBlendPercent, screenSpaceHorizonFogEnabled, distantWaterOpacityEnabled, distantWaterFresnelStrength, weatherMultipliersEnabled, conditionMultipliers, timeOfDay, water, nether, value, removeEndBossFog
        );
    }

    public FogControlSettings withRemoveEndBossFog(boolean value) {
        return new FogControlSettings(
                enabled, terrain, horizonBlendPercent, screenSpaceHorizonFogEnabled, distantWaterOpacityEnabled, distantWaterFresnelStrength, weatherMultipliersEnabled, conditionMultipliers, timeOfDay, water, nether, end, value
        );
    }

    public static Map<FogCondition, FogMultiplier> defaultConditionMultipliers() {
        EnumMap<FogCondition, FogMultiplier> map = new EnumMap<>(FogCondition.class);
        for (FogCondition condition : FogCondition.cachedValues()) {
            map.put(condition, condition.defaultMultiplier());
        }
        return Collections.unmodifiableMap(map);
    }

    private static Map<FogCondition, FogMultiplier> normalizeMultipliers(Map<FogCondition, FogMultiplier> input) {
        EnumMap<FogCondition, FogMultiplier> map = new EnumMap<>(FogCondition.class);
        for (FogCondition condition : FogCondition.cachedValues()) {
            FogMultiplier mult = input != null ? input.get(condition) : null;
            map.put(condition, mult != null ? mult : condition.defaultMultiplier());
        }
        return Collections.unmodifiableMap(map);
    }
}
