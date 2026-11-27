package com.encantation.lighting;

import java.util.ArrayList;
import java.util.List;

/**
 * Deterministic, game-time-driven client state machine for periodic End Flashes:
 * <ul>
 *     <li>30-second ({@code 600} ticks) cycle interval</li>
 *     <li>1 primary flash per interval ({@code 100..380} ticks) plus occasional simultaneous
 *         2nd ({@code ~28%}) and rare 3rd ({@code ~8%}) overlapping flashes</li>
 *     <li>Each active flash can bind to a real End celestial catalog star that swells, ignites a
 *         fading halo, temporarily disappears upon explosion completion, and later fades back in</li>
 *     <li>1.5-second ({@code 30} ticks) audio delay before triggering each flash's directional rumble</li>
 * </ul>
 * Because every interval's schedule, multi-flash count, seeds, and fallback angles are derived
 * deterministically from {@code Math.floorDiv(gameTime, INTERVAL_TICKS)}, all players in The End
 * experience synchronized flashes without requiring server packets.
 */
public final class EndFlashState {
    public static final long INTERVAL_TICKS = 600L;
    public static final int MAX_OFFSET_TICKS = 200;
    public static final int MIN_DURATION_TICKS = 100;
    public static final int MAX_DURATION_TICKS = 380;
    public static final int SOUND_DELAY_TICKS = 30;
    public static final float MIN_X_ANGLE_DEG = 15.0F;
    public static final float MAX_X_ANGLE_DEG = 60.0F;

    public static final int MAX_CONCURRENT_FLASHES = 3;
    public static final int MAX_DEAD_STARS = 12;
    public static final float SECONDARY_FLASH_CHANCE = 0.28F;
    public static final float TERTIARY_FLASH_CHANCE_GIVEN_SECONDARY = 0.285F;
    public static final int MIN_DEAD_STAR_DARK_TICKS = 2400;
    public static final int MAX_DEAD_STAR_DARK_TICKS = 5400;
    public static final int DEAD_STAR_REAPPEAR_FADE_TICKS = 200;

    private static final long HASH_SALT = 0x5EED_E4DF_1A5B_219AL;
    private static final long GOLDEN_GAMMA = 0x9E3779B97F4A7C15L;
    private static final int LATE_ENTRY_SOUND_GRACE_TICKS = 40;
    private static final int INTERVAL_END_MARGIN_TICKS = 5;

    private final FlashSlot[] slots = new FlashSlot[MAX_CONCURRENT_FLASHES];
    private final ArrayList<DeadStar> deadStars = new ArrayList<>(MAX_DEAD_STARS);
    private final float[] intensityScratch = new float[MAX_CONCURRENT_FLASHES];

    private boolean initialized;
    private long cachedInterval = Long.MIN_VALUE;
    private long lastGameTime;

    public EndFlashState() {
        for (int i = 0; i < MAX_CONCURRENT_FLASHES; i++) {
            this.slots[i] = new FlashSlot(i);
        }
    }

    public void reset() {
        this.initialized = false;
        this.cachedInterval = Long.MIN_VALUE;
        this.lastGameTime = 0L;
        for (FlashSlot slot : this.slots) {
            slot.reset();
        }
        this.deadStars.clear();
    }

    /**
     * Advances all End flash slots and dead-star reappearance timers for the given world {@code gameTime}.
     *
     * @return {@code true} if at least one flash slot triggered its delayed rumble sound on this tick.
     */
    public boolean tick(long gameTime) {
        this.lastGameTime = gameTime;
        long interval = Math.floorDiv(gameTime, INTERVAL_TICKS);
        if (interval != this.cachedInterval) {
            // Finalize any bound exploding stars from the previous interval before loading the next.
            finalizeCompletedBoundStars();
            loadInterval(interval);
        }

        boolean anySound = false;
        boolean firstTick = !this.initialized;
        this.initialized = true;

        for (FlashSlot slot : this.slots) {
            slot.soundTriggeredThisTick = false;
            if (!slot.scheduled) {
                slot.oldIntensity = 0.0F;
                slot.intensity = 0.0F;
                slot.oldProgressU = 0.0F;
                slot.progressU = 0.0F;
                continue;
            }

            long elapsed = gameTime - slot.flashStartTick;
            float current = EndFlashMath.computeIntensity(elapsed, slot.durationTicks);
            float currentProgress = slot.durationTicks > 0 && elapsed >= 0L
                    ? Math.min(1.0F, (float) elapsed / (float) slot.durationTicks)
                    : 0.0F;

            if (firstTick) {
                slot.oldIntensity = current;
                slot.intensity = current;
                slot.oldProgressU = currentProgress;
                slot.progressU = currentProgress;
                if (elapsed > SOUND_DELAY_TICKS + LATE_ENTRY_SOUND_GRACE_TICKS) {
                    slot.lastSoundInterval = interval;
                } else if (elapsed >= SOUND_DELAY_TICKS && elapsed < slot.durationTicks) {
                    slot.lastSoundInterval = interval;
                    slot.soundTriggeredThisTick = true;
                    anySound = true;
                }
            } else {
                slot.oldIntensity = slot.intensity;
                slot.intensity = current;
                slot.oldProgressU = slot.progressU;
                slot.progressU = currentProgress;

                if (elapsed >= SOUND_DELAY_TICKS
                        && elapsed < slot.durationTicks
                        && slot.lastSoundInterval != interval) {
                    slot.lastSoundInterval = interval;
                    slot.soundTriggeredThisTick = true;
                    anySound = true;
                }
            }

            if (slot.starBound && !slot.deathRecorded && elapsed >= slot.durationTicks) {
                recordDeadStar(slot);
            }
        }

        pruneRestoredDeadStars(gameTime);
        return anySound;
    }

    /**
     * Returns the combined intensity in {@code [0.0, 1.0]} across all active concurrent flashes.
     */
    public float getIntensity(float partialTick) {
        int activeCount = 0;
        for (FlashSlot slot : this.slots) {
            float val = slot.getIntensity(partialTick);
            if (val > 0.0F) {
                this.intensityScratch[activeCount++] = val;
            }
        }
        return EndFlashMath.combineFlashIntensities(this.intensityScratch, activeCount);
    }

    public int getSlotCount() {
        return MAX_CONCURRENT_FLASHES;
    }

    public FlashSlot getSlot(int index) {
        return this.slots[index];
    }

    public int getScheduledCount() {
        int count = 0;
        for (FlashSlot slot : this.slots) {
            if (slot.scheduled) {
                count++;
            }
        }
        return count;
    }

    public List<DeadStar> getDeadStars() {
        return this.deadStars;
    }

    public long getLastGameTime() {
        return this.lastGameTime;
    }

    public boolean isStarSuppressed(int starIndex) {
        if (starIndex < 0) {
            return false;
        }
        for (FlashSlot slot : this.slots) {
            if (slot.scheduled && slot.starBound && slot.starIndex == starIndex) {
                return true;
            }
        }
        for (DeadStar dead : this.deadStars) {
            if (dead.starIndex == starIndex) {
                return true;
            }
        }
        return false;
    }

    // Primary-slot convenience getters (used for fallback & existing callers)
    public float getXAngle() {
        return this.slots[0].xAngleDeg;
    }

    public float getYAngle() {
        return this.slots[0].yAngleDeg;
    }

    public int getDurationTicks() {
        return this.slots[0].durationTicks;
    }

    public long getFlashStartTick() {
        return this.slots[0].flashStartTick;
    }

    public boolean isActive() {
        for (FlashSlot slot : this.slots) {
            if (slot.isActive()) {
                return true;
            }
        }
        return false;
    }

    private void finalizeCompletedBoundStars() {
        for (FlashSlot slot : this.slots) {
            if (slot.scheduled && slot.starBound && !slot.deathRecorded) {
                recordDeadStar(slot);
            }
        }
    }

    private void recordDeadStar(FlashSlot slot) {
        slot.deathRecorded = true;
        // Replace existing entry for the same star if present
        for (int i = this.deadStars.size() - 1; i >= 0; i--) {
            if (this.deadStars.get(i).starIndex == slot.starIndex) {
                this.deadStars.remove(i);
            }
        }
        while (this.deadStars.size() >= MAX_DEAD_STARS) {
            this.deadStars.remove(0);
        }

        long deathTick = slot.flashStartTick + slot.durationTicks;
        long seed = mix64(slot.flashSeed ^ 0x4D3A_91E7_6B2C_5F01L);
        int darkRange = (MAX_DEAD_STAR_DARK_TICKS - MIN_DEAD_STAR_DARK_TICKS) + 1;
        int darkDuration = MIN_DEAD_STAR_DARK_TICKS + (int) Long.remainderUnsigned(seed, darkRange);
        this.deadStars.add(new DeadStar(
                slot.starIndex,
                slot.ux,
                slot.uy,
                slot.uz,
                deathTick,
                darkDuration,
                DEAD_STAR_REAPPEAR_FADE_TICKS
        ));
    }

    private void pruneRestoredDeadStars(long gameTime) {
        for (int i = this.deadStars.size() - 1; i >= 0; i--) {
            DeadStar dead = this.deadStars.get(i);
            long elapsed = gameTime - dead.deathTick;
            if (elapsed >= (long) dead.darkDurationTicks + dead.fadeInTicks) {
                this.deadStars.remove(i);
            }
        }
    }

    private void loadInterval(long interval) {
        this.cachedInterval = interval;
        long intervalStart = interval * INTERVAL_TICKS;
        long intervalHardEnd = intervalStart + INTERVAL_TICKS - INTERVAL_END_MARGIN_TICKS;

        // Slot 0: primary flash (always present)
        long s0 = mix64(interval ^ HASH_SALT);
        long s1 = mix64(s0 + GOLDEN_GAMMA);
        long s2 = mix64(s1 + GOLDEN_GAMMA);

        int offsetRange = MAX_OFFSET_TICKS + 1;
        int primaryOffset = (int) Long.remainderUnsigned(s0, offsetRange);
        long primaryStart = intervalStart + primaryOffset;

        int durationRange = (MAX_DURATION_TICKS - MIN_DURATION_TICKS) + 1;
        int primaryDuration = MIN_DURATION_TICKS + (int) Long.remainderUnsigned(s1, durationRange);

        configureSlot(this.slots[0], true, s0, primaryStart, primaryDuration, s2);

        // Slot 1: occasional simultaneous secondary flash (~28%)
        long m0 = mix64(s2 + GOLDEN_GAMMA);
        boolean hasSecondary = unitFloat(m0) < SECONDARY_FLASH_CHANCE;
        if (hasSecondary) {
            long m1 = mix64(m0 + GOLDEN_GAMMA);
            long m2 = mix64(m1 + GOLDEN_GAMMA);
            int maxStagger = Math.max(10, Math.min(90, primaryDuration - 40));
            int stagger = 10 + (int) Long.remainderUnsigned(m1, (maxStagger - 10) + 1);
            long start1 = primaryStart + stagger;
            int maxDur1 = (int) Math.min(340L, intervalHardEnd - start1);
            int dur1 = maxDur1 <= MIN_DURATION_TICKS
                    ? Math.max(60, maxDur1)
                    : MIN_DURATION_TICKS + (int) Long.remainderUnsigned(m1 >>> 16, (maxDur1 - MIN_DURATION_TICKS) + 1);
            configureSlot(this.slots[1], true, m1, start1, dur1, m2);
        } else {
            this.slots[1].clearForInterval();
        }

        // Slot 2: rare simultaneous tertiary flash (~8% overall, only when secondary spawned)
        long t0 = mix64(m0 + GOLDEN_GAMMA * 3L);
        boolean hasTertiary = hasSecondary && unitFloat(t0) < TERTIARY_FLASH_CHANCE_GIVEN_SECONDARY;
        if (hasTertiary) {
            long t1 = mix64(t0 + GOLDEN_GAMMA);
            long t2 = mix64(t1 + GOLDEN_GAMMA);
            int maxStagger = Math.max(20, Math.min(130, primaryDuration - 35));
            int stagger = 20 + (int) Long.remainderUnsigned(t1, (maxStagger - 20) + 1);
            long start2 = primaryStart + stagger;
            int maxDur2 = (int) Math.min(300L, intervalHardEnd - start2);
            int dur2 = maxDur2 <= MIN_DURATION_TICKS
                    ? Math.max(60, maxDur2)
                    : MIN_DURATION_TICKS + (int) Long.remainderUnsigned(t1 >>> 16, (maxDur2 - MIN_DURATION_TICKS) + 1);
            configureSlot(this.slots[2], true, t1, start2, dur2, t2);
        } else {
            this.slots[2].clearForInterval();
        }
    }

    private static void configureSlot(
            FlashSlot slot,
            boolean scheduled,
            long flashSeed,
            long flashStartTick,
            int durationTicks,
            long angleBits
    ) {
        slot.clearForInterval();
        slot.scheduled = scheduled;
        slot.flashSeed = flashSeed;
        slot.flashStartTick = flashStartTick;
        slot.durationTicks = durationTicks;
        float xUnit = unitFloat(angleBits);
        float yUnit = unitFloat(angleBits >>> 32);
        slot.xAngleDeg = MIN_X_ANGLE_DEG + xUnit * (MAX_X_ANGLE_DEG - MIN_X_ANGLE_DEG);
        slot.yAngleDeg = yUnit * 360.0F;
    }

    private static long mix64(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    private static float unitFloat(long bits) {
        return ((bits >>> 8) & 0xFFFFFFL) / (float) 0x1000000;
    }

    public static final class FlashSlot {
        public final int slotIndex;
        boolean scheduled;
        long flashSeed;
        long flashStartTick;
        int durationTicks;
        float xAngleDeg = 35.0F;
        float yAngleDeg;

        float oldIntensity;
        float intensity;
        float oldProgressU;
        float progressU;
        long lastSoundInterval = Long.MIN_VALUE;
        boolean soundTriggeredThisTick;

        boolean starBound;
        boolean deathRecorded;
        int lastBindAttemptCatalogVersion = Integer.MIN_VALUE;
        int starIndex = -1;
        float ux;
        float uy;
        float uz;
        float baseHalfSize;
        float rollRad;
        float starR = 1.0F;
        float starG = 1.0F;
        float starB = 1.0F;

        FlashSlot(int slotIndex) {
            this.slotIndex = slotIndex;
        }

        void reset() {
            clearForInterval();
            this.lastSoundInterval = Long.MIN_VALUE;
        }

        void clearForInterval() {
            this.scheduled = false;
            this.flashSeed = 0L;
            this.flashStartTick = 0L;
            this.durationTicks = 0;
            this.xAngleDeg = 35.0F;
            this.yAngleDeg = 0.0F;
            this.oldIntensity = 0.0F;
            this.intensity = 0.0F;
            this.oldProgressU = 0.0F;
            this.progressU = 0.0F;
            this.soundTriggeredThisTick = false;
            this.starBound = false;
            this.deathRecorded = false;
            this.lastBindAttemptCatalogVersion = Integer.MIN_VALUE;
            this.starIndex = -1;
            this.ux = 0.0F;
            this.uy = 0.0F;
            this.uz = 0.0F;
            this.baseHalfSize = 0.15F;
            this.rollRad = 0.0F;
            this.starR = 1.0F;
            this.starG = 1.0F;
            this.starB = 1.0F;
        }

        public void bindStar(
                int starIndex,
                float ux,
                float uy,
                float uz,
                float baseHalfSize,
                float rollRad,
                float r,
                float g,
                float b
        ) {
            this.starBound = true;
            this.starIndex = starIndex;
            this.ux = ux;
            this.uy = uy;
            this.uz = uz;
            this.baseHalfSize = baseHalfSize;
            this.rollRad = rollRad;
            this.starR = r;
            this.starG = g;
            this.starB = b;
        }

        public boolean hasAttemptedBindForCatalog(int catalogVersion) {
            return this.lastBindAttemptCatalogVersion == catalogVersion;
        }

        public void markBindAttemptedForCatalog(int catalogVersion) {
            this.lastBindAttemptCatalogVersion = catalogVersion;
        }

        public boolean isScheduled() {
            return this.scheduled;
        }

        public boolean isActive() {
            return this.scheduled && (this.intensity > 0.0F || this.oldIntensity > 0.0F);
        }

        public boolean didTriggerSoundThisTick() {
            return this.soundTriggeredThisTick;
        }

        public boolean isStarBound() {
            return this.starBound;
        }

        public boolean isDeathRecorded() {
            return this.deathRecorded;
        }

        public int getStarIndex() {
            return this.starIndex;
        }

        public long getFlashSeed() {
            return this.flashSeed;
        }

        public long getFlashStartTick() {
            return this.flashStartTick;
        }

        public int getDurationTicks() {
            return this.durationTicks;
        }

        public float getXAngle() {
            return this.xAngleDeg;
        }

        public float getYAngle() {
            return this.yAngleDeg;
        }

        public float getUx() {
            return this.ux;
        }

        public float getUy() {
            return this.uy;
        }

        public float getUz() {
            return this.uz;
        }

        public float getBaseHalfSize() {
            return this.baseHalfSize;
        }

        public float getRollRad() {
            return this.rollRad;
        }

        public float getStarR() {
            return this.starR;
        }

        public float getStarG() {
            return this.starG;
        }

        public float getStarB() {
            return this.starB;
        }

        public float getIntensity(float partialTick) {
            if (!this.scheduled) {
                return 0.0F;
            }
            float t = Float.isFinite(partialTick) ? Math.max(0.0F, Math.min(1.0F, partialTick)) : 1.0F;
            return this.oldIntensity + (this.intensity - this.oldIntensity) * t;
        }

        public float getProgressU(float partialTick) {
            if (!this.scheduled) {
                return 0.0F;
            }
            float t = Float.isFinite(partialTick) ? Math.max(0.0F, Math.min(1.0F, partialTick)) : 1.0F;
            return this.oldProgressU + (this.progressU - this.oldProgressU) * t;
        }
    }

    public record DeadStar(
            int starIndex,
            float ux,
            float uy,
            float uz,
            long deathTick,
            int darkDurationTicks,
            int fadeInTicks
    ) {
        public float visibilityAt(long gameTime, float partialTick) {
            long elapsed = gameTime - this.deathTick;
            if (elapsed < 0L) {
                return 1.0F;
            }
            if (elapsed < this.darkDurationTicks) {
                return 0.0F;
            }
            if (this.fadeInTicks <= 0) {
                return 1.0F;
            }
            float clampedPartial = Float.isFinite(partialTick) ? Math.max(0.0F, Math.min(1.0F, partialTick)) : 0.0F;
            float fadeElapsed = (float) (elapsed - this.darkDurationTicks) + clampedPartial;
            if (fadeElapsed >= this.fadeInTicks) {
                return 1.0F;
            }
            float u = Math.max(0.0F, Math.min(1.0F, fadeElapsed / (float) this.fadeInTicks));
            return u * u * (3.0F - 2.0F * u);
        }
    }
}
