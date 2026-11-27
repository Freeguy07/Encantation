package com.encantation.fog;

import javax.annotation.Nullable;

/**
 * Pure, stateless math for computing authoritative fog start/end distances and shape,
 * including smooth weather blending, multiplicative atmospheric overlays (Blood Moon, etc.),
 * and smooth time-of-day shifts (night and early morning mist).
 */
public final class FogControlMath {
    public static final float MIN_FOG_START = -64.0F;
    public static final float MIN_FOG_END = 2.0F;
    public static final float MIN_FOG_SPAN = 1.0F;
    public static final double MIN_COMBINED_MULTIPLIER = 0.05D;
    public static final double MAX_COMBINED_MULTIPLIER = 4.0D;
    public static final double END_DRAGON_FOG_END_PERCENT = 75.0D;

    // Overworld time-of-day transition boundaries (in ticks within [0, 24000)).
    public static final double MORNING_PEAK_END_TICK = 1000.0D;
    public static final double MORNING_FADE_END_TICK = 2500.0D;
    public static final double DUSK_START_TICK = 12000.0D;
    public static final double DUSK_END_TICK = 13500.0D;
    public static final double DAWN_START_TICK = 22500.0D;
    public static final double MORNING_PEAK_START_TICK = 23500.0D;
    public static final double DAWN_END_TICK = 24000.0D;

    private FogControlMath() {
    }

    public record CombinedMultiplier(double start, double end) {
        public static final CombinedMultiplier IDENTITY = new CombinedMultiplier(1.0D, 1.0D);
    }

    public record TimeOfDayOffset(double startOffsetPercent, double endOffsetPercent) {
        public static final TimeOfDayOffset ZERO = new TimeOfDayOffset(0.0D, 0.0D);
    }

    public record FogResult(float start, float end, FogShapeMode shape) {
    }

    /**
     * Reusable render-thread output struct for zero-allocation per-frame fog evaluation.
     */
    public static final class MutableFogResult {
        public float start;
        public float end;
        public FogShapeMode shape = FogShapeMode.SPHERE;
    }

    /**
     * Computes the combined terrain fog start/end multipliers for the given weather &amp; overlay state.
     *
     * <p>Minecraft ramps {@code rain} to {@code 1.0} whenever {@code thunder > 0}, so thunder
     * cleanly takes precedence over rain without double-counting:
     * <ul>
     *     <li>{@code thunderWeight = thunder}</li>
     *     <li>{@code rainWeight = max(0, rain - thunder)}</li>
     *     <li>{@code nonPrecipScale = 1 - max(rain, thunder)}</li>
     *     <li>{@code sunnyWeight = sunny * nonPrecipScale}</li>
     *     <li>{@code cloudyWeight = cloudy * nonPrecipScale}</li>
     * </ul>
     * Overlay conditions (such as {@link FogCondition#BLOOD_MOON}) then stack multiplicatively.
     */
    public static CombinedMultiplier combinedConditionMultiplier(
            FogControlSettings settings,
            FogWeatherState state
    ) {
        if (settings == null || !settings.weatherMultipliersEnabled() || state == null) {
            return CombinedMultiplier.IDENTITY;
        }
        double sunny = clamp01(state.sunny());
        double cloudy = clamp01(state.cloudy());
        double rain = clamp01(state.rain());
        double thunder = clamp01(state.thunder());
        double bloodMoon = clamp01(state.bloodMoon());

        double startMult = computeCombinedMultiplierAxis(settings, sunny, cloudy, rain, thunder, bloodMoon, true);
        double endMult = computeCombinedMultiplierAxis(settings, sunny, cloudy, rain, thunder, bloodMoon, false);
        return new CombinedMultiplier(startMult, endMult);
    }

    /**
     * Computes smooth percentage-point shifts for night ({@code -5%} start &amp; end) and
     * early morning mist (an additional {@code -5%} on start, peaking across sunrise and burning
     * off smoothly by mid-morning), regardless of weather.
     */
    public static TimeOfDayOffset timeOfDayOffset(
            FogControlSettings settings,
            FogWeatherState state
    ) {
        if (settings == null || !settings.timeOfDay().enabled() || state == null || !state.hasTimeOfDay()) {
            return TimeOfDayOffset.ZERO;
        }
        TimeOfDayFogSettings todSettings = settings.timeOfDay();
        double tod = state.timeOfDayTicks();
        double startOffset = computeTimeOfDayStartOffset(todSettings, tod);
        double endOffset = computeTimeOfDayEndOffset(todSettings, tod);
        return new TimeOfDayOffset(startOffset, endOffset);
    }

    @Nullable
    public static FogResult compute(
            FogControlSettings settings,
            FogEnvironment environment,
            float farPlaneDistance,
            FogWeatherState weatherState
    ) {
        return compute(settings, environment, farPlaneDistance, weatherState, false, WaterLightFogMath.MAX_LIGHT_LEVEL);
    }

    /**
     * Computes the authoritative fog distances and shape for the given environment.
     *
     * @param closerWaterFogBiome whether the camera is in a biome tagged {@code minecraft:has_closer_water_fog}
     * @return the computed {@link FogResult}, or {@code null} if fog control is disabled for this environment.
     */
    @Nullable
    public static FogResult compute(
            FogControlSettings settings,
            FogEnvironment environment,
            float farPlaneDistance,
            FogWeatherState weatherState,
            boolean closerWaterFogBiome
    ) {
        return compute(settings, environment, farPlaneDistance, weatherState, closerWaterFogBiome, WaterLightFogMath.MAX_LIGHT_LEVEL);
    }

    /**
     * Computes the authoritative fog distances and shape for the given environment.
     *
     * @param closerWaterFogBiome whether the camera is in a biome tagged {@code minecraft:has_closer_water_fog}
     * @param waterLightLevel     effective underwater light level in {@code [0.0, 15.0]}
     * @return the computed {@link FogResult}, or {@code null} if fog control is disabled for this environment.
     */
    @Nullable
    public static FogResult compute(
            FogControlSettings settings,
            FogEnvironment environment,
            float farPlaneDistance,
            FogWeatherState weatherState,
            boolean closerWaterFogBiome,
            double waterLightLevel
    ) {
        return compute(settings, environment, farPlaneDistance, weatherState, closerWaterFogBiome, waterLightLevel, 0.0D);
    }

    /**
     * Computes the authoritative fog distances and shape for the given environment.
     *
     * @param closerWaterFogBiome whether the camera is in a biome tagged {@code minecraft:has_closer_water_fog}
     * @param waterLightLevel     effective underwater light level in {@code [0.0, 15.0]}
     * @param endDragonPresence   Ender Dragon atmosphere presence in {@code [0.0, 1.0]} ({@code 1.0} pulls End fog end to {@code 75%})
     * @return the computed {@link FogResult}, or {@code null} if fog control is disabled for this environment.
     */
    @Nullable
    public static FogResult compute(
            FogControlSettings settings,
            FogEnvironment environment,
            float farPlaneDistance,
            FogWeatherState weatherState,
            boolean closerWaterFogBiome,
            double waterLightLevel,
            double endDragonPresence
    ) {
        FogWeatherState safeState = weatherState != null ? weatherState : FogWeatherState.CLEAR;
        MutableFogResult scratch = new MutableFogResult();
        boolean active = computeInto(
                settings,
                environment,
                farPlaneDistance,
                safeState.sunny(),
                safeState.cloudy(),
                safeState.rain(),
                safeState.thunder(),
                safeState.bloodMoon(),
                safeState.timeOfDayTicks(),
                closerWaterFogBiome,
                waterLightLevel,
                endDragonPresence,
                scratch
        );
        return active ? new FogResult(scratch.start, scratch.end, scratch.shape) : null;
    }

    /**
     * Zero-allocation variant of {@link #compute} for hot render-frame paths.
     *
     * @return {@code true} if fog control is active and {@code out} was populated; {@code false} if disabled.
     */
    public static boolean computeInto(
            @Nullable FogControlSettings settings,
            @Nullable FogEnvironment environment,
            float farPlaneDistance,
            double sunny,
            double cloudy,
            double rain,
            double thunder,
            double bloodMoon,
            double timeOfDayTicks,
            boolean closerWaterFogBiome,
            double waterLightLevel,
            MutableFogResult out
    ) {
        return computeInto(
                settings,
                environment,
                farPlaneDistance,
                sunny,
                cloudy,
                rain,
                thunder,
                bloodMoon,
                timeOfDayTicks,
                closerWaterFogBiome,
                waterLightLevel,
                0.0D,
                out
        );
    }

    /**
     * Zero-allocation variant of {@link #compute} for hot render-frame paths.
     *
     * @param endDragonPresence Ender Dragon atmosphere presence in {@code [0.0, 1.0]}
     * @return {@code true} if fog control is active and {@code out} was populated; {@code false} if disabled.
     */
    public static boolean computeInto(
            @Nullable FogControlSettings settings,
            @Nullable FogEnvironment environment,
            float farPlaneDistance,
            double sunny,
            double cloudy,
            double rain,
            double thunder,
            double bloodMoon,
            double timeOfDayTicks,
            boolean closerWaterFogBiome,
            double waterLightLevel,
            double endDragonPresence,
            MutableFogResult out
    ) {
        if (settings == null || environment == null || out == null || !settings.enabled()) {
            return false;
        }
        float safeFarPlane = Float.isFinite(farPlaneDistance) && farPlaneDistance > 0.0F
                ? farPlaneDistance
                : 16.0F;

        return switch (environment) {
            case TERRAIN -> {
                DimensionFogSettings terrain = settings.terrain();
                if (!terrain.enabled()) {
                    yield false;
                }
                double startMult = 1.0D;
                double endMult = 1.0D;
                if (settings.weatherMultipliersEnabled()) {
                    double s = clamp01(sunny);
                    double c = clamp01(cloudy);
                    double r = clamp01(rain);
                    double th = clamp01(thunder);
                    double bm = clamp01(bloodMoon);
                    startMult = computeCombinedMultiplierAxis(settings, s, c, r, th, bm, true);
                    endMult = computeCombinedMultiplierAxis(settings, s, c, r, th, bm, false);
                }

                double startOffset = 0.0D;
                double endOffset = 0.0D;
                TimeOfDayFogSettings todSettings = settings.timeOfDay();
                if (todSettings.enabled() && Double.isFinite(timeOfDayTicks) && timeOfDayTicks >= 0.0D) {
                    double tod = normalizeTimeOfDay(timeOfDayTicks);
                    startOffset = computeTimeOfDayStartOffset(todSettings, tod);
                    endOffset = computeTimeOfDayEndOffset(todSettings, tod);
                }

                double startPercent = Math.max(0.0D, terrain.startPercent() * startMult + startOffset);
                double endPercent = Math.max(FogControlSettings.MIN_END_PERCENT, terrain.endPercent() * endMult + endOffset);
                double start = safeFarPlane * (startPercent / 100.0D);
                double end = safeFarPlane * (endPercent / 100.0D);
                writeFinalizedResult(start, end, terrain.shape(), out);
                yield true;
            }
            case WATER -> {
                WaterFogSettings water = settings.water();
                if (!water.enabled()) {
                    yield false;
                }
                double maxEndBlocks = closerWaterFogBiome ? water.closerBiomeEndBlocks() : water.endBlocks();
                double lightScale = WaterLightFogMath.distanceScale(waterLightLevel, water.light());
                double scaledStart = water.startBlocks() > 0.0D ? water.startBlocks() * lightScale : water.startBlocks();
                double clampedEnd = Math.min(safeFarPlane, maxEndBlocks * lightScale);
                writeFinalizedResult(scaledStart, clampedEnd, water.shape(), out);
                yield true;
            }
            case NETHER -> {
                DimensionFogSettings nether = settings.nether();
                if (!nether.enabled()) {
                    yield false;
                }
                double start = safeFarPlane * (nether.startPercent() / 100.0D);
                double end = safeFarPlane * (nether.endPercent() / 100.0D);
                writeFinalizedResult(start, end, nether.shape(), out);
                yield true;
            }
            case END -> {
                DimensionFogSettings endCfg = settings.end();
                if (!endCfg.enabled()) {
                    yield false;
                }
                double dragonPresence = clamp01(endDragonPresence);
                double baseEndPercent = endCfg.endPercent();
                double effectiveEndPercent = lerp(
                        dragonPresence,
                        baseEndPercent,
                        Math.min(baseEndPercent, END_DRAGON_FOG_END_PERCENT)
                );
                double start = safeFarPlane * (endCfg.startPercent() / 100.0D);
                double end = safeFarPlane * (effectiveEndPercent / 100.0D);
                writeFinalizedResult(start, end, endCfg.shape(), out);
                yield true;
            }
        };
    }

    /**
     * Smoothly moves {@code current} toward {@code target} by at most {@code maxStep}.
     */
    public static double approach(double current, double target, double maxStep) {
        if (!Double.isFinite(current)) {
            return clamp01(target);
        }
        double clampedTarget = clamp01(target);
        double step = Math.max(0.0D, maxStep);
        if (current < clampedTarget) {
            return Math.min(clampedTarget, current + step);
        }
        if (current > clampedTarget) {
            return Math.max(clampedTarget, current - step);
        }
        return clampedTarget;
    }

    private static double computeCombinedMultiplierAxis(
            FogControlSettings settings,
            double sunny,
            double cloudy,
            double rain,
            double thunder,
            double bloodMoon,
            boolean startAxis
    ) {
        double precipLevel = Math.max(rain, thunder);
        double thunderWeight = thunder;
        double rainWeight = Math.max(0.0D, rain - thunder);
        double nonPrecipScale = 1.0D - precipLevel;
        double sunnyWeight = sunny * nonPrecipScale;
        double cloudyWeight = cloudy * nonPrecipScale;

        double nonPrecipTotal = sunnyWeight + cloudyWeight;
        if (nonPrecipTotal > nonPrecipScale && nonPrecipTotal > 0.0D) {
            double norm = nonPrecipScale / nonPrecipTotal;
            sunnyWeight *= norm;
            cloudyWeight *= norm;
        }

        FogMultiplier sunnyMult = settings.multiplierFor(FogCondition.SUNNY);
        FogMultiplier cloudyMult = settings.multiplierFor(FogCondition.CLOUDY);
        FogMultiplier rainMult = settings.multiplierFor(FogCondition.RAIN);
        FogMultiplier thunderMult = settings.multiplierFor(FogCondition.THUNDER);

        double sVal = startAxis ? sunnyMult.start() : sunnyMult.end();
        double cVal = startAxis ? cloudyMult.start() : cloudyMult.end();
        double rVal = startAxis ? rainMult.start() : rainMult.end();
        double tVal = startAxis ? thunderMult.start() : thunderMult.end();

        double mult = 1.0D
                + sunnyWeight * (sVal - 1.0D)
                + cloudyWeight * (cVal - 1.0D)
                + rainWeight * (rVal - 1.0D)
                + thunderWeight * (tVal - 1.0D);

        for (FogCondition condition : FogCondition.overlayConditions()) {
            double intensity = condition == FogCondition.BLOOD_MOON ? bloodMoon : 0.0D;
            if (intensity > 0.0D) {
                FogMultiplier overlayMult = settings.multiplierFor(condition);
                double oVal = startAxis ? overlayMult.start() : overlayMult.end();
                mult *= lerp(intensity, 1.0D, oVal);
            }
        }

        return clamp(mult, MIN_COMBINED_MULTIPLIER, MAX_COMBINED_MULTIPLIER);
    }

    private static double computeTimeOfDayStartOffset(TimeOfDayFogSettings settings, double tod) {
        double nightStart = settings.nightStartOffsetPercent();
        double morningPeakStart = nightStart + settings.morningExtraStartOffsetPercent();

        if (tod <= MORNING_PEAK_END_TICK) {
            return morningPeakStart;
        }
        if (tod < MORNING_FADE_END_TICK) {
            double t = smoothstep((tod - MORNING_PEAK_END_TICK) / (MORNING_FADE_END_TICK - MORNING_PEAK_END_TICK));
            return lerp(t, morningPeakStart, 0.0D);
        }
        if (tod <= DUSK_START_TICK) {
            return 0.0D;
        }
        if (tod < DUSK_END_TICK) {
            double t = smoothstep((tod - DUSK_START_TICK) / (DUSK_END_TICK - DUSK_START_TICK));
            return lerp(t, 0.0D, nightStart);
        }
        if (tod <= DAWN_START_TICK) {
            return nightStart;
        }
        if (tod < MORNING_PEAK_START_TICK) {
            double t = smoothstep((tod - DAWN_START_TICK) / (MORNING_PEAK_START_TICK - DAWN_START_TICK));
            return lerp(t, nightStart, morningPeakStart);
        }
        return morningPeakStart;
    }

    private static double computeTimeOfDayEndOffset(TimeOfDayFogSettings settings, double tod) {
        double nightEnd = settings.nightEndOffsetPercent();

        if (tod <= DUSK_START_TICK) {
            return 0.0D;
        }
        if (tod < DUSK_END_TICK) {
            double t = smoothstep((tod - DUSK_START_TICK) / (DUSK_END_TICK - DUSK_START_TICK));
            return lerp(t, 0.0D, nightEnd);
        }
        if (tod <= DAWN_START_TICK) {
            return nightEnd;
        }
        double t = smoothstep((tod - DAWN_START_TICK) / (DAWN_END_TICK - DAWN_START_TICK));
        return lerp(t, nightEnd, 0.0D);
    }

    private static double normalizeTimeOfDay(double timeOfDayTicks) {
        double wrapped = timeOfDayTicks % DAWN_END_TICK;
        return wrapped < 0.0D ? wrapped + DAWN_END_TICK : wrapped;
    }

    private static void writeFinalizedResult(
            double rawStart,
            double rawEnd,
            FogShapeMode shape,
            MutableFogResult out
    ) {
        float start = Double.isFinite(rawStart) ? (float) rawStart : 0.0F;
        float end = Double.isFinite(rawEnd) ? (float) rawEnd : MIN_FOG_END;
        start = Math.max(MIN_FOG_START, start);
        end = Math.max(MIN_FOG_END, end);
        if (end < start + MIN_FOG_SPAN) {
            end = start + MIN_FOG_SPAN;
        }
        out.start = start;
        out.end = end;
        out.shape = shape != null ? shape : FogShapeMode.SPHERE;
    }

    private static double smoothstep(double t) {
        double c = clamp01(t);
        return c * c * (3.0D - 2.0D * c);
    }

    private static double lerp(double delta, double a, double b) {
        return a + delta * (b - a);
    }

    private static double clamp01(double value) {
        if (!Double.isFinite(value)) {
            return 0.0D;
        }
        return Math.max(0.0D, Math.min(1.0D, value));
    }

    private static double clamp(double value, double min, double max) {
        if (!Double.isFinite(value)) {
            return 1.0D;
        }
        return Math.max(min, Math.min(max, value));
    }
}
