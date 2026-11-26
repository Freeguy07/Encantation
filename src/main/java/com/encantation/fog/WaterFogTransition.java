package com.encantation.fog;

/**
 * Pure, allocation-free state machine that smoothly contracts underwater fog start and end
 * distances inward from the pre-submersion air fog down to the underwater target distances.
 *
 * <p>Once submerged, fog approaches the underwater target and holds steady (no vanilla
 * {@code waterVision} expansion over time), while smoothly gliding if the target changes
 * (e.g., swimming between normal and {@code minecraft:has_closer_water_fog} biomes or
 * dragging live sliders in the Fog Control editor).
 */
public final class WaterFogTransition {
    /** Per-tick exponential approach factor (20 Hz -> ~1.2-1.4s smooth ease-out settle). */
    public static final double SMOOTH_ALPHA_PER_TICK = 0.18D;
    /** Threshold within which smoothed distances snap cleanly to their target. */
    public static final float SNAP_EPSILON = 0.05F;

    private boolean hasLastNonWater;
    private float lastNonWaterStart;
    private float lastNonWaterEnd;

    private boolean submerged;
    private float prevStart;
    private float currentStart;
    private float prevEnd;
    private float currentEnd;

    public void reset() {
        this.hasLastNonWater = false;
        this.lastNonWaterStart = 0.0F;
        this.lastNonWaterEnd = 0.0F;
        this.submerged = false;
        this.prevStart = 0.0F;
        this.currentStart = 0.0F;
        this.prevEnd = 0.0F;
        this.currentEnd = 0.0F;
    }

    public boolean isSubmerged() {
        return this.submerged;
    }

    /**
     * Records the current non-water (air/Nether/End) fog distances so that the next
     * submersion begins contracting seamlessly from them.
     */
    public void recordNonWaterFog(float start, float end) {
        this.submerged = false;
        if (Float.isFinite(start) && Float.isFinite(end)) {
            this.lastNonWaterStart = start;
            this.lastNonWaterEnd = Math.max(end, start + FogControlMath.MIN_FOG_SPAN);
            this.hasLastNonWater = true;
        }
    }

    /**
     * Marks the camera as no longer submerged without overwriting the last known air fog.
     */
    public void onSurfaced() {
        this.submerged = false;
    }

    /**
     * Advances the underwater fog transition by one client tick (20 Hz).
     */
    public void stepUnderwaterTick(float targetStart, float targetEnd, float farPlaneDistance) {
        float safeFarPlane = sanitizeFarPlane(farPlaneDistance, targetEnd);
        if (!this.submerged) {
            if (this.hasLastNonWater) {
                float entryStart = clampEntry(this.lastNonWaterStart, targetStart, safeFarPlane);
                float entryEnd = clampEntry(this.lastNonWaterEnd, targetEnd, safeFarPlane);
                if (entryEnd < entryStart + FogControlMath.MIN_FOG_SPAN) {
                    entryEnd = entryStart + FogControlMath.MIN_FOG_SPAN;
                }
                this.prevStart = entryStart;
                this.prevEnd = entryEnd;
                this.currentStart = smoothStep(entryStart, targetStart);
                this.currentEnd = smoothStep(entryEnd, targetEnd);
            } else {
                this.prevStart = targetStart;
                this.currentStart = targetStart;
                this.prevEnd = targetEnd;
                this.currentEnd = targetEnd;
            }
            this.submerged = true;
            return;
        }

        this.prevStart = this.currentStart;
        this.prevEnd = this.currentEnd;
        this.currentStart = smoothStep(this.currentStart, targetStart);
        this.currentEnd = smoothStep(this.currentEnd, targetEnd);
    }

    /**
     * Ensures the transition is initialized if the camera submerged mid-tick before the next
     * client tick ran, preventing any 1-frame snap.
     */
    public void ensureSubmergedForFrame(float targetStart, float targetEnd, float farPlaneDistance) {
        if (this.submerged) {
            return;
        }
        float safeFarPlane = sanitizeFarPlane(farPlaneDistance, targetEnd);
        if (this.hasLastNonWater) {
            float entryStart = clampEntry(this.lastNonWaterStart, targetStart, safeFarPlane);
            float entryEnd = clampEntry(this.lastNonWaterEnd, targetEnd, safeFarPlane);
            if (entryEnd < entryStart + FogControlMath.MIN_FOG_SPAN) {
                entryEnd = entryStart + FogControlMath.MIN_FOG_SPAN;
            }
            this.prevStart = entryStart;
            this.currentStart = entryStart;
            this.prevEnd = entryEnd;
            this.currentEnd = entryEnd;
        } else {
            this.prevStart = targetStart;
            this.currentStart = targetStart;
            this.prevEnd = targetEnd;
            this.currentEnd = targetEnd;
        }
        this.submerged = true;
    }

    public float sampleStart(float partialTick) {
        float t = clamp01(partialTick);
        return this.prevStart + t * (this.currentStart - this.prevStart);
    }

    public float sampleEnd(float partialTick) {
        float t = clamp01(partialTick);
        return this.prevEnd + t * (this.currentEnd - this.prevEnd);
    }

    private static float clampEntry(float lastAirValue, float targetValue, float safeFarPlane) {
        float capped = Math.min(safeFarPlane, lastAirValue);
        return Math.max(targetValue, capped);
    }

    private static float sanitizeFarPlane(float farPlaneDistance, float targetEnd) {
        float minCap = Float.isFinite(targetEnd) ? Math.max(16.0F, targetEnd) : 16.0F;
        if (!Float.isFinite(farPlaneDistance) || farPlaneDistance <= 0.0F) {
            return minCap;
        }
        return Math.max(farPlaneDistance, minCap);
    }

    private static float smoothStep(float current, float target) {
        float delta = target - current;
        if (Math.abs(delta) <= SNAP_EPSILON) {
            return target;
        }
        float next = (float) (current + delta * SMOOTH_ALPHA_PER_TICK);
        return Math.abs(target - next) <= SNAP_EPSILON ? target : next;
    }

    private static float clamp01(float value) {
        if (!Float.isFinite(value)) {
            return 0.0F;
        }
        return Math.max(0.0F, Math.min(1.0F, value));
    }
}
