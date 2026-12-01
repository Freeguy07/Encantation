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

    private final int radius;
    private final int span;
    private final int offset;
    private float[] progress;
    private float[] scratchProgress;
    private final boolean[] target;
    private final boolean[] steady;
    private final int[] activeIndices;

    private boolean initialized;
    private int centerCellX;
    private int centerCellZ;
    private int activeCount;
    private int steadyCount;
    private boolean steadySetChanged;

    // Tight bounds (in centered cell offsets dx, dz in [-radius, radius]) of renderable animating cells
    private int renderMinDx = Integer.MAX_VALUE;
    private int renderMaxDx = Integer.MIN_VALUE;
    private int renderMinDz = Integer.MAX_VALUE;
    private int renderMaxDz = Integer.MIN_VALUE;
    private int renderMinDist = Integer.MAX_VALUE;
    private int renderMaxDist = Integer.MIN_VALUE;

    public CloudCellAnimator(int radius) {
        this.radius = radius;
        this.span = radius * 2 + 3;
        this.offset = radius + 1;
        int size = this.span * this.span;
        this.progress = new float[size];
        this.scratchProgress = new float[size];
        this.target = new boolean[size];
        this.steady = new boolean[size];
        this.activeIndices = new int[size];
    }

    public void reset() {
        this.initialized = false;
        this.activeCount = 0;
        this.steadyCount = 0;
        clearRenderBounds();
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
            int steadyTotal = 0;
            for (int i = 0; i < len; i++) {
                boolean occ = newTarget[i];
                this.target[i] = occ;
                this.progress[i] = occ ? 1.0F : 0.0F;
                this.steady[i] = occ;
                if (occ) {
                    steadyTotal++;
                }
            }
            this.centerCellX = cellX;
            this.centerCellZ = cellZ;
            this.initialized = true;
            this.activeCount = 0;
            this.steadyCount = steadyTotal;
            clearRenderBounds();
            this.steadySetChanged = true;
            return;
        }

        if (shiftX != 0 || shiftZ != 0) {
            int copyStartNew = Math.max(0, -shiftX);
            int copyEndNew = Math.min(this.span, this.span - shiftX);
            int copyLen = copyEndNew - copyStartNew;
            int copyStartOld = copyStartNew + shiftX;

            for (int lz = 0; lz < this.span; lz++) {
                int oldLz = lz + shiftZ;
                int rowStart = lz * this.span;
                if (oldLz < 0 || oldLz >= this.span) {
                    for (int lx = 0; lx < this.span; lx++) {
                        int idx = rowStart + lx;
                        this.scratchProgress[idx] = newTarget[idx] ? 1.0F : 0.0F;
                    }
                } else {
                    for (int lx = 0; lx < copyStartNew; lx++) {
                        int idx = rowStart + lx;
                        this.scratchProgress[idx] = newTarget[idx] ? 1.0F : 0.0F;
                    }
                    if (copyLen > 0) {
                        System.arraycopy(
                                this.progress,
                                oldLz * this.span + copyStartOld,
                                this.scratchProgress,
                                rowStart + copyStartNew,
                                copyLen
                        );
                    }
                    for (int lx = copyEndNew; lx < this.span; lx++) {
                        int idx = rowStart + lx;
                        this.scratchProgress[idx] = newTarget[idx] ? 1.0F : 0.0F;
                    }
                }
            }
            // O(1) swap avoids copying the entire progress array on every cell shift
            float[] tmp = this.progress;
            this.progress = this.scratchProgress;
            this.scratchProgress = tmp;
            this.centerCellX = cellX;
            this.centerCellZ = cellZ;
            this.steadySetChanged = true;
        }

        clearRenderBounds();
        int count = 0;
        int steadyTotal = 0;
        for (int lz = 0; lz < this.span; lz++) {
            int rowStart = lz * this.span;
            int dz = lz - this.offset;
            boolean zRenderable = dz >= -this.radius && dz <= this.radius;
            for (int lx = 0; lx < this.span; lx++) {
                int idx = rowStart + lx;
                boolean occ = newTarget[idx];
                this.target[idx] = occ;
                float p = this.progress[idx];
                boolean nowSteady = occ && p >= 1.0F;
                if (nowSteady) {
                    steadyTotal++;
                }
                if (this.steady[idx] != nowSteady) {
                    this.steady[idx] = nowSteady;
                    this.steadySetChanged = true;
                }
                float goal = occ ? 1.0F : 0.0F;
                if (p != goal) {
                    this.activeIndices[count++] = idx;
                    if (zRenderable) {
                        int dx = lx - this.offset;
                        if (dx >= -this.radius && dx <= this.radius) {
                            expandRenderBounds(dx, dz);
                        }
                    }
                }
            }
        }
        this.activeCount = count;
        this.steadyCount = steadyTotal;
    }

    /**
     * Advances all active cell animations by {@code dtSeconds} in O(activeCells).
     *
     * @return {@code true} if any cell's animation progress changed.
     */
    public boolean step(float dtSeconds) {
        if (this.activeCount == 0 || dtSeconds <= 0.0F) {
            return false;
        }

        float baseStep = dtSeconds / BASE_ANIMATION_DURATION_SECONDS;
        boolean anyChanged = false;
        int write = 0;
        clearRenderBounds();

        for (int i = 0; i < this.activeCount; i++) {
            int idx = this.activeIndices[i];
            boolean occ = this.target[idx];
            float goal = occ ? 1.0F : 0.0F;
            float p = this.progress[idx];
            if (p == goal) {
                continue;
            }

            int lz = idx / this.span;
            int lx = idx - lz * this.span;
            int dx = lx - this.offset;
            int dz = lz - this.offset;
            int gx = this.centerCellX + dx;
            int gz = this.centerCellZ + dz;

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
                this.steadyCount += nowSteady ? 1 : -1;
                this.steadySetChanged = true;
            }
            if (p != goal) {
                this.activeIndices[write++] = idx;
                if (dx >= -this.radius && dx <= this.radius && dz >= -this.radius && dz <= this.radius) {
                    expandRenderBounds(dx, dz);
                }
            }
        }

        this.activeCount = write;
        return anyChanged;
    }

    public boolean[] getSteadyGrid() {
        return this.steady;
    }

    public boolean hasSteadyCells() {
        return this.steadyCount > 0;
    }

    public float getProgress(int index) {
        return this.progress[index];
    }

    public boolean isSteady(int index) {
        return this.steady[index];
    }

    public boolean hasAnimatingCells() {
        return this.activeCount > 0;
    }

    public int getActiveCount() {
        return this.activeCount;
    }

    public int getActiveIndex(int i) {
        return this.activeIndices[i];
    }

    public boolean hasRenderableAnimatingCells() {
        return this.renderMinDx <= this.renderMaxDx;
    }

    public int getRenderMinDx() {
        return this.renderMinDx;
    }

    public int getRenderMaxDx() {
        return this.renderMaxDx;
    }

    public int getRenderMinDz() {
        return this.renderMinDz;
    }

    public int getRenderMaxDz() {
        return this.renderMaxDz;
    }

    public int getRenderMinDist() {
        return this.renderMinDist;
    }

    public int getRenderMaxDist() {
        return this.renderMaxDist;
    }

    public boolean consumeSteadySetChanged() {
        boolean changed = this.steadySetChanged;
        this.steadySetChanged = false;
        return changed;
    }

    private void clearRenderBounds() {
        this.renderMinDx = Integer.MAX_VALUE;
        this.renderMaxDx = Integer.MIN_VALUE;
        this.renderMinDz = Integer.MAX_VALUE;
        this.renderMaxDz = Integer.MIN_VALUE;
        this.renderMinDist = Integer.MAX_VALUE;
        this.renderMaxDist = Integer.MIN_VALUE;
    }

    private void expandRenderBounds(int dx, int dz) {
        if (dx < this.renderMinDx) {
            this.renderMinDx = dx;
        }
        if (dx > this.renderMaxDx) {
            this.renderMaxDx = dx;
        }
        if (dz < this.renderMinDz) {
            this.renderMinDz = dz;
        }
        if (dz > this.renderMaxDz) {
            this.renderMaxDz = dz;
        }
        int dist = Math.abs(dx) + Math.abs(dz);
        if (dist < this.renderMinDist) {
            this.renderMinDist = dist;
        }
        if (dist > this.renderMaxDist) {
            this.renderMaxDist = dist;
        }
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
