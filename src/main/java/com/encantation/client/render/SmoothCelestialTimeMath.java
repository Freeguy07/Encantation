package com.encantation.client.render;

import net.minecraft.util.Mth;

/**
 * Pure double-precision celestial time-of-day interpolation and client tick/sync smoother.
 *
 * <p>Vanilla's {@code LevelTimeAccess#getTimeOfDay(float)} ignores {@code partialTick} and steps
 * discretely at 20 Hz. This helper evaluates vanilla's exact {@code DimensionType#timeOfDay}
 * celestial warp using continuous wrapped {@code (wholeTicks, fracTicks)} values in {@code double}
 * precision (avoiding precision loss in multi-million-tick worlds) while smoothly damping minor
 * server {@code ClientboundSetTimePacket} drift and snapping cleanly on intentional time jumps
 * ({@code /time set}, sleeping, world load, or dimension switches).
 */
public final class SmoothCelestialTimeMath {
    public static final boolean DEFAULT_ENABLED = true;
    public static final long TICKS_PER_DAY_LONG = 24000L;
    public static final double TICKS_PER_DAY = 24000.0D;
    /**
     * Maximum absolute server-vs-visual discrepancy (in ticks) absorbed smoothly via rate damping.
     * Larger jumps (such as {@code /time set}, sleeping, or dimension switches) snap immediately.
     */
    public static final double SNAP_THRESHOLD_TICKS = 4.0D;
    /**
     * Fraction of remaining sync discrepancy absorbed per client tick (~67% converged in 0.25s,
     * ~89% in 0.50s) when smoothing minor server sync drift.
     */
    public static final double CORRECTION_GAIN = 0.20D;
    /**
     * Lower and upper multipliers applied to the nominal tick rate during sync damping so active
     * daylight cycles never visually freeze or reverse direction during minor server lag.
     */
    public static final double MIN_RATE_MULTIPLIER = 0.50D;
    public static final double MAX_RATE_MULTIPLIER = 1.75D;
    private static final double ERROR_SNAP_EPSILON = 1.0E-5D;

    private SmoothCelestialTimeMath() {
    }

    /**
     * Clamps {@code partialTick} safely into {@code [0.0, 1.0]}, mapping non-finite inputs to {@code 0.0}.
     */
    public static double sanitizePartialTick(float partialTick) {
        if (!Float.isFinite(partialTick)) {
            return 0.0D;
        }
        return Mth.clamp((double) partialTick, 0.0D, 1.0D);
    }

    /**
     * Resolves the effective day-time ticks advanced per client tick given {@code doDaylightCycle}
     * and NeoForge's {@code ClientLevel#getDayTimePerTick()} (negative means vanilla 1.0 tick/tick).
     */
    public static double resolveEffectiveTickRate(boolean daylightCycleEnabled, float dayTimePerTick) {
        if (!daylightCycleEnabled) {
            return 0.0D;
        }
        if (!Float.isFinite(dayTimePerTick) || dayTimePerTick < 0.0F) {
            return 1.0D;
        }
        return dayTimePerTick;
    }

    /**
     * Resolves NeoForge's sub-tick fractional day-time accumulator in {@code [0.0, 1.0)}, returning
     * {@code 0.0} when vanilla 1:1 mode is active ({@code dayTimePerTick < 0}).
     */
    public static double sanitizeDayTimeFraction(float dayTimeFraction, float dayTimePerTick) {
        if (!Float.isFinite(dayTimePerTick) || dayTimePerTick < 0.0F || !Float.isFinite(dayTimeFraction)) {
            return 0.0D;
        }
        double clamped = Mth.clamp((double) dayTimeFraction, 0.0D, 1.0D);
        return clamped >= 1.0D ? 0.0D : clamped;
    }

    /**
     * Evaluates vanilla's {@code DimensionType#timeOfDay} celestial curve from continuous
     * {@code (wholeTicks, fracTicks)} wrapped modulo {@code 24000L} in {@code double} precision.
     *
     * <p>Wrapping the integer tick count before converting to {@code double} preserves full 53-bit
     * fractional precision even on worlds with hundreds of millions of ticks.
     */
    public static float timeOfDayFromContinuousTicks(long wholeTicks, double fracTicks) {
        double wrappedTicks = wrappedTimeOfDayTicks(wholeTicks, fracTicks);
        double d0 = fracPositive(wrappedTicks / TICKS_PER_DAY - 0.25D);
        double d1 = 0.5D - Math.cos(d0 * Math.PI) / 2.0D;
        return (float) ((d0 * 2.0D + d1) / 3.0D);
    }

    /**
     * Convenience overload accepting a single {@code double} continuous day-time value.
     */
    public static float timeOfDayFromContinuousTicks(double continuousDayTime) {
        if (!Double.isFinite(continuousDayTime)) {
            return timeOfDayFromContinuousTicks(0L, 0.0D);
        }
        long whole = (long) Math.floor(continuousDayTime);
        double frac = continuousDayTime - whole;
        return timeOfDayFromContinuousTicks(whole, frac);
    }

    /**
     * Wraps continuous {@code (wholeTicks, fracTicks)} into {@code [0.0, 24000.0)} without
     * large-tick floating-point precision loss.
     */
    public static double wrappedTimeOfDayTicks(long wholeTicks, double fracTicks) {
        double cleanFrac = Double.isFinite(fracTicks) ? fracTicks : 0.0D;
        long carry = (long) Math.floor(cleanFrac);
        double rem = cleanFrac - carry;
        if (rem >= 1.0D || rem < 0.0D) {
            rem = 0.0D;
        }
        long wrappedWhole = Math.floorMod(wholeTicks + carry, TICKS_PER_DAY_LONG);
        double wrapped = (double) wrappedWhole + rem;
        return wrapped >= TICKS_PER_DAY ? 0.0D : wrapped;
    }

    private static double fracPositive(double value) {
        double frac = value - Math.floor(value);
        if (frac >= 1.0D || frac < 0.0D) {
            return 0.0D;
        }
        return frac;
    }

    /**
     * Per-{@code ClientLevel} allocation-free smoother tracking continuous visual day-time across
     * client ticks, render frames, server time-sync packets, custom speeds, and paused states.
     */
    public static final class Smoother {
        private boolean initialized;
        private long anchorWhole;
        private double anchorFrac;
        private double activeStepRate;

        public void reset() {
            this.initialized = false;
            this.anchorWhole = 0L;
            this.anchorFrac = 0.0D;
            this.activeStepRate = 0.0D;
        }

        public boolean isInitialized() {
            return this.initialized;
        }

        public double getActiveStepRate() {
            return this.activeStepRate;
        }

        /**
         * Advances the smoother once per client tick immediately after {@code ClientLevel#tickTime()}
         * updates {@code levelData.dayTime}.
         */
        public void onClientTick(
                long rawDayTime,
                float dayTimeFraction,
                boolean daylightCycleEnabled,
                float dayTimePerTick
        ) {
            double effFrac = sanitizeDayTimeFraction(dayTimeFraction, dayTimePerTick);
            double nominalRate = resolveEffectiveTickRate(daylightCycleEnabled, dayTimePerTick);

            if (!this.initialized) {
                snapTo(rawDayTime, effFrac, nominalRate);
                return;
            }

            advanceAnchor(this.activeStepRate);
            double error = computeError(rawDayTime, effFrac);

            if (Math.abs(error) > SNAP_THRESHOLD_TICKS) {
                snapTo(rawDayTime, effFrac, nominalRate);
                return;
            }

            if (nominalRate <= 0.0D) {
                // Frozen daylight cycle: hold exact visual position with zero drift or snap-back.
                this.activeStepRate = 0.0D;
                return;
            }

            if (Math.abs(error) < ERROR_SNAP_EPSILON) {
                setAnchor(rawDayTime, effFrac);
                this.activeStepRate = nominalRate;
                return;
            }

            double minDelta = -nominalRate * (1.0D - MIN_RATE_MULTIPLIER);
            double maxDelta = nominalRate * (MAX_RATE_MULTIPLIER - 1.0D);
            double correction = Mth.clamp(error * CORRECTION_GAIN, minDelta, maxDelta);
            this.activeStepRate = nominalRate + correction;
        }

        /**
         * Handles external {@code ClientLevel#setDayTime(long)} calls (server
         * {@code ClientboundSetTimePacket}, {@code /time set}, sleeping, and world join).
         *
         * <p>Small discrepancies ({@code |delta| <= SNAP_THRESHOLD_TICKS}) during active daylight
         * cycles are intentionally not snapped mid-tick so render frames stay smooth while the next
         * {@link #onClientTick} gently damps the error. Large jumps and frozen-time updates snap
         * immediately.
         */
        public void onExternalSync(
                long rawDayTime,
                float dayTimeFraction,
                boolean daylightCycleEnabled,
                float dayTimePerTick
        ) {
            double effFrac = sanitizeDayTimeFraction(dayTimeFraction, dayTimePerTick);
            double nominalRate = resolveEffectiveTickRate(daylightCycleEnabled, dayTimePerTick);

            if (!this.initialized) {
                snapTo(rawDayTime, effFrac, nominalRate);
                return;
            }

            if (!daylightCycleEnabled || nominalRate <= 0.0D) {
                // Entering or updating frozen time (doDaylightCycle = false): lock immediately to exact tick.
                snapTo(rawDayTime, effFrac, 0.0D);
                return;
            }

            double error = computeError(rawDayTime, effFrac);
            if (Math.abs(error) > SNAP_THRESHOLD_TICKS) {
                snapTo(rawDayTime, effFrac, nominalRate);
            }
        }

        /**
         * Returns the smoothed celestial time-of-day angle fraction in {@code [0.0, 1.0)} matching
         * vanilla's {@code DimensionType#timeOfDay} curve.
         */
        public float getTimeOfDay(
                long rawDayTime,
                float dayTimeFraction,
                boolean daylightCycleEnabled,
                float dayTimePerTick,
                float partialTick
        ) {
            ensureInitialized(rawDayTime, dayTimeFraction, daylightCycleEnabled, dayTimePerTick);
            double offset = this.anchorFrac + this.activeStepRate * sanitizePartialTick(partialTick);
            return timeOfDayFromContinuousTicks(this.anchorWhole, offset);
        }

        /**
         * Returns the integer tick component of the smoothed continuous visual day-time at
         * {@code partialTick}, paired with {@link #getVisualFracTicks}.
         */
        public long getVisualWholeTicks(
                long rawDayTime,
                float dayTimeFraction,
                boolean daylightCycleEnabled,
                float dayTimePerTick,
                float partialTick
        ) {
            ensureInitialized(rawDayTime, dayTimeFraction, daylightCycleEnabled, dayTimePerTick);
            double sum = this.anchorFrac + this.activeStepRate * sanitizePartialTick(partialTick);
            long carry = (long) Math.floor(sum);
            return this.anchorWhole + carry;
        }

        /**
         * Returns the fractional tick component in {@code [0.0, 1.0)} of the smoothed continuous
         * visual day-time at {@code partialTick}, paired with {@link #getVisualWholeTicks}.
         */
        public double getVisualFracTicks(
                long rawDayTime,
                float dayTimeFraction,
                boolean daylightCycleEnabled,
                float dayTimePerTick,
                float partialTick
        ) {
            ensureInitialized(rawDayTime, dayTimeFraction, daylightCycleEnabled, dayTimePerTick);
            double sum = this.anchorFrac + this.activeStepRate * sanitizePartialTick(partialTick);
            double frac = sum - Math.floor(sum);
            return (frac >= 1.0D || frac < 0.0D) ? 0.0D : frac;
        }

        /**
         * Returns the smoothed wrapped time-of-day in ticks within {@code [0.0, 24000.0)}.
         */
        public double getWrappedTimeOfDayTicks(
                long rawDayTime,
                float dayTimeFraction,
                boolean daylightCycleEnabled,
                float dayTimePerTick,
                float partialTick
        ) {
            ensureInitialized(rawDayTime, dayTimeFraction, daylightCycleEnabled, dayTimePerTick);
            double offset = this.anchorFrac + this.activeStepRate * sanitizePartialTick(partialTick);
            return wrappedTimeOfDayTicks(this.anchorWhole, offset);
        }

        private void ensureInitialized(
                long rawDayTime,
                float dayTimeFraction,
                boolean daylightCycleEnabled,
                float dayTimePerTick
        ) {
            if (!this.initialized) {
                double effFrac = sanitizeDayTimeFraction(dayTimeFraction, dayTimePerTick);
                double nominalRate = resolveEffectiveTickRate(daylightCycleEnabled, dayTimePerTick);
                snapTo(rawDayTime, effFrac, nominalRate);
            }
        }

        private void snapTo(long whole, double frac, double stepRate) {
            setAnchor(whole, frac);
            this.activeStepRate = stepRate;
            this.initialized = true;
        }

        private void setAnchor(long whole, double frac) {
            double cleanFrac = Double.isFinite(frac) ? frac : 0.0D;
            long carry = (long) Math.floor(cleanFrac);
            double rem = cleanFrac - carry;
            if (rem >= 1.0D || rem < 0.0D) {
                rem = 0.0D;
            }
            this.anchorWhole = whole + carry;
            this.anchorFrac = rem;
        }

        private void advanceAnchor(double deltaTicks) {
            if (deltaTicks != 0.0D && Double.isFinite(deltaTicks)) {
                setAnchor(this.anchorWhole, this.anchorFrac + deltaTicks);
            }
        }

        private double computeError(long rawDayTime, double effFrac) {
            return (double) (rawDayTime - this.anchorWhole) + (effFrac - this.anchorFrac);
        }
    }
}
