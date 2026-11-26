package com.encantation.fog;

/**
 * Immutable underwater fog distance, shape, and light-level color settings.
 */
public record WaterFogSettings(
        boolean enabled,
        double startBlocks,
        double endBlocks,
        double closerBiomeEndBlocks,
        FogShapeMode shape,
        WaterLightFogSettings light
) {
    public static final WaterFogSettings DEFAULT = new WaterFogSettings(
            FogControlSettings.DEFAULT_WATER_ENABLED,
            FogControlSettings.DEFAULT_WATER_START_BLOCKS,
            FogControlSettings.DEFAULT_WATER_END_BLOCKS,
            FogControlSettings.DEFAULT_WATER_CLOSER_BIOME_END_BLOCKS,
            FogControlSettings.DEFAULT_WATER_SHAPE,
            WaterLightFogSettings.DEFAULT
    );

    public WaterFogSettings {
        startBlocks = clamp(
                startBlocks,
                FogControlSettings.MIN_WATER_START_BLOCKS,
                FogControlSettings.MAX_WATER_START_BLOCKS,
                FogControlSettings.DEFAULT_WATER_START_BLOCKS
        );
        endBlocks = clamp(
                endBlocks,
                FogControlSettings.MIN_WATER_END_BLOCKS,
                FogControlSettings.MAX_WATER_END_BLOCKS,
                FogControlSettings.DEFAULT_WATER_END_BLOCKS
        );
        closerBiomeEndBlocks = clamp(
                closerBiomeEndBlocks,
                FogControlSettings.MIN_WATER_END_BLOCKS,
                FogControlSettings.MAX_WATER_END_BLOCKS,
                FogControlSettings.DEFAULT_WATER_CLOSER_BIOME_END_BLOCKS
        );
        shape = shape != null ? shape : FogControlSettings.DEFAULT_WATER_SHAPE;
        light = light != null ? light : WaterLightFogSettings.DEFAULT;
    }

    public WaterFogSettings withEnabled(boolean value) {
        return new WaterFogSettings(value, this.startBlocks, this.endBlocks, this.closerBiomeEndBlocks, this.shape, this.light);
    }

    public WaterFogSettings withStartBlocks(double value) {
        return new WaterFogSettings(this.enabled, value, this.endBlocks, this.closerBiomeEndBlocks, this.shape, this.light);
    }

    public WaterFogSettings withEndBlocks(double value) {
        return new WaterFogSettings(this.enabled, this.startBlocks, value, this.closerBiomeEndBlocks, this.shape, this.light);
    }

    public WaterFogSettings withCloserBiomeEndBlocks(double value) {
        return new WaterFogSettings(this.enabled, this.startBlocks, this.endBlocks, value, this.shape, this.light);
    }

    public WaterFogSettings withShape(FogShapeMode value) {
        return new WaterFogSettings(this.enabled, this.startBlocks, this.endBlocks, this.closerBiomeEndBlocks, value, this.light);
    }

    public WaterFogSettings withLight(WaterLightFogSettings value) {
        return new WaterFogSettings(this.enabled, this.startBlocks, this.endBlocks, this.closerBiomeEndBlocks, this.shape, value);
    }

    private static double clamp(double value, double min, double max, double fallback) {
        if (!Double.isFinite(value)) {
            return fallback;
        }
        return Math.max(min, Math.min(max, value));
    }
}
