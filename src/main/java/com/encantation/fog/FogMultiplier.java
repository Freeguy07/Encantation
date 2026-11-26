package com.encantation.fog;

/**
 * Start and end fog distance multipliers for an atmospheric condition.
 */
public record FogMultiplier(double start, double end) {
    public static final double MIN = 0.05D;
    public static final double MAX = 2.0D;
    public static final FogMultiplier IDENTITY = new FogMultiplier(1.0D, 1.0D);

    public FogMultiplier {
        start = sanitize(start, 1.0D);
        end = sanitize(end, 1.0D);
    }

    public FogMultiplier withStart(double start) {
        return new FogMultiplier(start, this.end);
    }

    public FogMultiplier withEnd(double end) {
        return new FogMultiplier(this.start, end);
    }

    private static double sanitize(double value, double fallback) {
        if (!Double.isFinite(value)) {
            return fallback;
        }
        return Math.max(MIN, Math.min(MAX, value));
    }
}
