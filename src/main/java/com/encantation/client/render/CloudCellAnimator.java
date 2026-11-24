package com.encantation.client.render;

import net.minecraft.util.Mth;

/**
 * Tracks per-cell inflate/shrink and fade-in/out animation progress for the blocky
 * cloud grid without per-frame heap allocations.
 */
public final class CloudCellAnimator {
    public static final float BASE_ANIMATION_DURATION_SECONDS = 1.5F;
    public static final float MIN_SCALE_XZ = 0.15F;
    public static final float MIN_SCALE_Y = 0.10F;
    public static final float MAX_ANIMATING_SCALE = 0.996F;
    public static final float MIN_SPEED_MULTIPLIER = 0.75F;
    public static final float MAX_SPEED_MULTIPLIER = 1.30F;

    private final int span;
    private final int offset;
    private final float[] progress;
    private final float[] scratchProgress;
    private final boolean[] target;
    private final boolean[] steady;

    private boolean initialized;
    private int centerCellX;
    private int centerCellZ;
    private boolean hasAnimatingCells;
    private boolean steadySetChanged;

    public CloudCellAnimator(int radius) {
        this.span = radius * 2 + 3;
        this.offset = radius + 1;
        int size = this.span * this.span;
        this.progress = new float[size];
        this.scratchProgress = new float[size];
        this.target = new boolean[size];
        this.steady = new boolean[size];
    }

    public void reset() {
        this.initialized = false;
        this.hasAnimatingCells = false;
        this.steadySetChanged = true;
    }

    /**
     * Synchronizes target occupancy for the grid centered at {@code (cellX, cellZ)}.
     * Preserves in-flight cell progress across world-space grid shifts and snaps newly
     * entering horizon cells directly to their target state.
     */
    public void syncTarget(int cellX, int cellZ, boolean[] newTarget, boolean snapImmediately) {
        int len = this.progress.length;
        if (newTarget.length < len) {
            throw new IllegalArgumentException("Expected target grid of at least " + len + " entries, got " + newTarget.length);
        }

        int shiftX = cellX - this.centerCellX;
        int shiftZ = cellZ - this.centerCellZ;

        if (!this.initialized || snapImmediately || Math.abs(shiftX) >= this.span || Math.abs(shiftZ) >= this.span) {
            for (int i = 0; i < len; i++) {
                boolean occ = newTarget[i];
                this.target[i] = occ;
                this.progress[i] = occ ? 1.0F : 0.0F;
                this.steady[i] = occ;
            }
            this.centerCellX = cellX;
            this.centerCellZ = cellZ;
            this.initialized = true;
            this.hasAnimatingCells = false;
            this.steadySetChanged = true;
            return;
        }

        if (shiftX != 0 || shiftZ != 0) {
            for (int lz = 0; lz < this.span; lz++) {
                int oldLz = lz + shiftZ;
                int rowStart = lz * this.span;
                boolean zInBounds = oldLz >= 0 && oldLz < this.span;
                int oldRowStart = oldLz * this.span;
                for (int lx = 0; lx < this.span; lx++) {
                    int idx = rowStart + lx;
                    int oldLx = lx + shiftX;
                    if (zInBounds && oldLx >= 0 && oldLx < this.span) {
                        this.scratchProgress[idx] = this.progress[oldRowStart + oldLx];
                    } else {
                        this.scratchProgress[idx] = newTarget[idx] ? 1.0F : 0.0F;
                    }
                }
            }
            System.arraycopy(this.scratchProgress, 0, this.progress, 0, len);
            this.centerCellX = cellX;
            this.centerCellZ = cellZ;
            this.steadySetChanged = true;
        }

        boolean anyAnimating = false;
        for (int i = 0; i < len; i++) {
            boolean occ = newTarget[i];
            this.target[i] = occ;
            float p = this.progress[i];
            boolean nowSteady = occ && p >= 1.0F;
            if (this.steady[i] != nowSteady) {
                this.steady[i] = nowSteady;
                this.steadySetChanged = true;
            }
            float goal = occ ? 1.0F : 0.0F;
            if (p != goal) {
                anyAnimating = true;
            }
        }
        this.hasAnimatingCells = anyAnimating;
    }

    /**
     * Advances all active cell animations by {@code dtSeconds}.
     *
     * @return {@code true} if any cell's animation progress changed.
     */
    public boolean step(float dtSeconds) {
        if (!this.hasAnimatingCells || dtSeconds <= 0.0F) {
            return false;
        }

        float baseStep = dtSeconds / BASE_ANIMATION_DURATION_SECONDS;
        boolean anyChanged = false;
        boolean stillAnimating = false;

        for (int lz = 0; lz < this.span; lz++) {
            int gz = this.centerCellZ + (lz - this.offset);
            int rowStart = lz * this.span;
            for (int lx = 0; lx < this.span; lx++) {
                int idx = rowStart + lx;
                boolean occ = this.target[idx];
                float goal = occ ? 1.0F : 0.0F;
                float p = this.progress[idx];
                if (p == goal) {
                    continue;
                }

                int gx = this.centerCellX + (lx - this.offset);
                float delta = baseStep * cellSpeedMultiplier(gx, gz);
                if (p < goal) {
                    p = Math.min(1.0F, p + delta);
                } else {
                    p = Math.max(0.0F, p - delta);
                }
                this.progress[idx] = p;
                anyChanged = true;

                boolean nowSteady = occ && p >= 1.0F;
                if (this.steady[idx] != nowSteady) {
                    this.steady[idx] = nowSteady;
                    this.steadySetChanged = true;
                }
                if (p != goal) {
                    stillAnimating = true;
                }
            }
        }

        this.hasAnimatingCells = stillAnimating;
        return anyChanged;
    }

    public boolean[] getSteadyGrid() {
        return this.steady;
    }

    public float getProgress(int index) {
        return this.progress[index];
    }

    public boolean isSteady(int index) {
        return this.steady[index];
    }

    public boolean hasAnimatingCells() {
        return this.hasAnimatingCells;
    }

    public boolean consumeSteadySetChanged() {
        boolean changed = this.steadySetChanged;
        this.steadySetChanged = false;
        return changed;
    }

    public static float easeSmoothstep(float progress) {
        float t = Mth.clamp(progress, 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    public static float horizontalScale(float progress) {
        return Mth.lerp(easeSmoothstep(progress), MIN_SCALE_XZ, MAX_ANIMATING_SCALE);
    }

    public static float verticalScale(float progress) {
        return Mth.lerp(easeSmoothstep(progress), MIN_SCALE_Y, MAX_ANIMATING_SCALE);
    }

    public static float fadeAlpha(float progress) {
        return easeSmoothstep(progress);
    }

    /**
     * Deterministic per-world-cell speed multiplier so neighboring cloud blocks
     * inflate and shrink organically rather than in lockstep.
     */
    public static float cellSpeedMultiplier(int gx, int gz) {
        int h = gx * 0x27d4eb2d ^ gz * 0x165667b1;
        h ^= h >>> 15;
        h *= 0x85ebca6b;
        h ^= h >>> 13;
        float unit = (h & 0xFFFF) / 65535.0F;
        return MIN_SPEED_MULTIPLIER + unit * (MAX_SPEED_MULTIPLIER - MIN_SPEED_MULTIPLIER);
    }
}
