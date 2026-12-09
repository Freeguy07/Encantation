package com.encantation.spawning;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;

/**
 * Per-mob attachment holding the transient and active state of a ground-emerging spawn animation.
 *
 * <p>Only persisted to NBT when {@link #isActive()} is {@code true} (zero NBT cost for completed
 * or non-emerging mobs). On chunk reload, values are clamped safely so an emerging mob always
 * resumes and finishes cleanly rather than getting permanently stuck.
 */
public final class SpawnAnimationState {
    public static final Codec<SpawnAnimationState> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.fieldOf("elapsed_ticks").forGetter(SpawnAnimationState::elapsedTicks),
            Codec.INT.fieldOf("total_ticks").forGetter(SpawnAnimationState::totalTicks),
            BlockPos.CODEC.fieldOf("ground_pos").forGetter(SpawnAnimationState::groundPos)
    ).apply(instance, SpawnAnimationState::fromSerialized));

    private boolean active;
    private int elapsedTicks;
    private int totalTicks;
    private BlockPos groundPos = BlockPos.ZERO;
    private boolean pendingNaturalSpawn;

    public SpawnAnimationState() {
    }

    public static SpawnAnimationState fromSerialized(int elapsedTicks, int totalTicks, BlockPos groundPos) {
        SpawnAnimationState state = new SpawnAnimationState();
        int safeTotal = SpawnAnimationMath.clampInt(
                totalTicks,
                SpawnAnimationMath.MIN_OVERRIDE_DURATION_TICKS,
                SpawnAnimationMath.MAX_OVERRIDE_DURATION_TICKS
        );
        int safeElapsed = SpawnAnimationMath.clampInt(elapsedTicks, 0, safeTotal);
        if (safeElapsed < safeTotal) {
            state.active = true;
            state.elapsedTicks = safeElapsed;
            state.totalTicks = safeTotal;
            state.groundPos = groundPos != null ? groundPos.immutable() : BlockPos.ZERO;
        }
        return state;
    }

    public boolean isActive() {
        return this.active && this.totalTicks > 0;
    }

    public int elapsedTicks() {
        return this.elapsedTicks;
    }

    public int totalTicks() {
        return this.totalTicks;
    }

    public BlockPos groundPos() {
        return this.groundPos;
    }

    public void markPendingNaturalSpawn() {
        this.pendingNaturalSpawn = true;
    }

    public boolean consumePendingNaturalSpawn() {
        if (!this.pendingNaturalSpawn) {
            return false;
        }
        this.pendingNaturalSpawn = false;
        return true;
    }

    public boolean hasPendingNaturalSpawn() {
        return this.pendingNaturalSpawn;
    }

    public void start(int totalTicks, BlockPos groundPos) {
        int safeTotal = SpawnAnimationMath.clampInt(
                totalTicks,
                SpawnAnimationMath.MIN_OVERRIDE_DURATION_TICKS,
                SpawnAnimationMath.MAX_OVERRIDE_DURATION_TICKS
        );
        this.active = true;
        this.elapsedTicks = 0;
        this.totalTicks = safeTotal;
        this.groundPos = groundPos.immutable();
        this.pendingNaturalSpawn = false;
    }

    public void applyClientSync(int elapsedTicks, int totalTicks, BlockPos groundPos) {
        int safeTotal = SpawnAnimationMath.clampInt(
                totalTicks,
                SpawnAnimationMath.MIN_OVERRIDE_DURATION_TICKS,
                SpawnAnimationMath.MAX_OVERRIDE_DURATION_TICKS
        );
        int safeElapsed = SpawnAnimationMath.clampInt(elapsedTicks, 0, safeTotal);
        this.active = true;
        this.elapsedTicks = safeElapsed;
        this.totalTicks = safeTotal;
        this.groundPos = groundPos.immutable();
        this.pendingNaturalSpawn = false;
    }

    public int incrementElapsed() {
        this.elapsedTicks++;
        return this.elapsedTicks;
    }

    public void clear() {
        this.active = false;
        this.elapsedTicks = 0;
        this.totalTicks = 0;
        this.groundPos = BlockPos.ZERO;
        this.pendingNaturalSpawn = false;
    }
}
