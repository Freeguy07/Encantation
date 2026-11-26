package com.encantation.fog;

/**
 * Immutable percentage-based fog configuration shared by terrain, Nether, and End environments.
 */
public record DimensionFogSettings(
        boolean enabled,
        double startPercent,
        double endPercent,
        FogShapeMode shape
) {
    public DimensionFogSettings {
        startPercent = clamp(
                startPercent,
                FogControlSettings.MIN_START_PERCENT,
                FogControlSettings.MAX_START_PERCENT,
                FogControlSettings.DEFAULT_TERRAIN_START_PERCENT
        );
        endPercent = clamp(
                endPercent,
                FogControlSettings.MIN_END_PERCENT,
                FogControlSettings.MAX_END_PERCENT,
                FogControlSettings.DEFAULT_TERRAIN_END_PERCENT
        );
        shape = shape != null ? shape : FogShapeMode.SPHERE;
    }

    public DimensionFogSettings withEnabled(boolean value) {
        return new DimensionFogSettings(value, this.startPercent, this.endPercent, this.shape);
    }

    public DimensionFogSettings withStartPercent(double value) {
        return new DimensionFogSettings(this.enabled, value, this.endPercent, this.shape);
    }

    public DimensionFogSettings withEndPercent(double value) {
        return new DimensionFogSettings(this.enabled, this.startPercent, value, this.shape);
    }

    public DimensionFogSettings withShape(FogShapeMode value) {
        return new DimensionFogSettings(this.enabled, this.startPercent, this.endPercent, value);
    }

    private static double clamp(double value, double min, double max, double fallback) {
        if (!Double.isFinite(value)) {
            return fallback;
        }
        return Math.max(min, Math.min(max, value));
    }
}
