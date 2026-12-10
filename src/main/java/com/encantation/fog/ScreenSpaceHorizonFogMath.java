package com.encantation.fog;

import com.encantation.client.render.TwilightHorizonMath;
import com.encantation.weather.HighAltitudeWeatherHelper;
import net.minecraft.util.Mth;

import javax.annotation.Nullable;

/**
 * Pure, allocation-free math helper for Encantation's Overworld screen-space depth horizon fog post-pass.
 * Free of Minecraft rendering static initialization so activation rules, morning mist / storm / altitude
 * coupling, cave sky-light attenuation, horizon pitch mapping, and the fragment-shader mirror can all be
 * unit-tested directly with JUnit 5.
 *
 * <p>Consumes {@link com.encantation.client.render.FogControlManager}'s resolved fog parameters and
 * {@link TwilightHorizonMath.MutableTwilightState} as single sources of truth rather than computing a
 * parallel distance or palette model.</p>
 */
public final class ScreenSpaceHorizonFogMath {
    public static final int MIN_RENDER_DISTANCE_CHUNKS = 4;
    public static final float SUPPRESSED_VANILLA_FOG_DISTANCE = 1_000_000.0F;
    public static final float SKY_DEPTH_THRESHOLD = 0.99999F;
    public static final float FOG_SPAN_EPSILON = 0.001F;
    public static final float MAX_SKY_LIGHT = 15.0F;

    /**
     * Cave-only sky-light cutoff upper bound ({@code skyLight / 15.0}).
     * {@code 0.27 ≈ 4.05 / 15}, so deep underground caves ({@code 0..2}) stay dark in {@code BaseFogColor}
     * while standing under a roof/porch or looking through a house window ({@code skyLight >= 4}) retains
     * full sunset/sunrise horizon fog without muting.
     */
    public static final float CAVE_SKY_LIGHT_UPPER_NORM = 0.27F;

    // Early-morning pastel mist targets (soft warm gold/peach sunward, pale blue-lavender anti-solar)
    private static final float MIST_WARM_R = 0.95F;
    private static final float MIST_WARM_G = 0.80F;
    private static final float MIST_WARM_B = 0.64F;
    private static final float MIST_COOL_R = 0.68F;
    private static final float MIST_COOL_G = 0.72F;
    private static final float MIST_COOL_B = 0.84F;

    private ScreenSpaceHorizonFogMath() {
    }

    /**
     * Reusable per-frame container populated by {@link #computePostPassParamsInto} without heap allocations.
     */
    public static final class MutablePostPassParams {
        /**
         * Overall directional sky-horizon blend weight in {@code [0, 1]} (cave, void, boss, and tint toggle).
         * Does <em>not</em> double-damp rain or cloud coverage on top of {@link TwilightHorizonMath}, keeping
         * cloudy and rainy sunsets seamless against the sky dome at {@code fogFactor = 1.0}.
         */
        public float directionalWeight;
        /**
         * Mid-range early-morning mist softness in {@code [0, 1]}, tapering smoothly to {@code 0} at
         * {@code fogFactor = 1.0} so dense morning mist feels soft across terrain without creating a horizon seam.
         */
        public float morningMistDiffusion;
        /**
         * Mid-range precipitation/blizzard haze pull toward {@code BaseFogColor} in {@code [0, 1]}, modulated by
         * {@link HighAltitudeWeatherHelper} altitude and tapering smoothly to {@code 0} at {@code fogFactor = 1.0}.
         */
        public float stormHazeDiffusion;
        /**
         * Computed cave/indoor sky-exposure factor in {@code [0, 1]}.
         */
        public float caveExposure;
    }

    /**
     * Authoritative activation predicate for the Overworld screen-space depth horizon fog post-pass.
     * Whenever this returns {@code false}, Encantation falls back to the existing {@link FogHorizonBlendMath} path.
     */
    public static boolean isPostPassActive(
            boolean isOverworld,
            @Nullable FogEnvironment environment,
            @Nullable FogControlSettings settings,
            boolean hasBlindnessOrDarkness,
            boolean fabulousTransparency,
            boolean externalShaderPack,
            int renderDistanceChunks,
            boolean shaderReady
    ) {
        if (!isOverworld
                || environment != FogEnvironment.TERRAIN
                || settings == null
                || !settings.isScreenSpaceHorizonFogActive()
                || hasBlindnessOrDarkness
                || fabulousTransparency
                || externalShaderPack
                || renderDistanceChunks < MIN_RENDER_DISTANCE_CHUNKS
                || !shaderReady) {
            return false;
        }
        return true;
    }

    /**
     * Computes cave-only sky exposure in {@code [0, 1]} from smoothed {@code LightLayer.SKY} in {@code [0, 15]}.
     * Uses {@code smoothstep(0.0, 0.27, skyLight / 15.0)} so deep caves stay in {@code BaseFogColor}
     * while indoor windows, porches, and overhangs ({@code skyLight >= 4}) preserve full horizon twilight.
     */
    public static float caveSkyExposure(float smoothedSkyLight) {
        if (!Float.isFinite(smoothedSkyLight) || smoothedSkyLight <= 0.0F) {
            return 0.0F;
        }
        float norm = Mth.clamp(smoothedSkyLight / MAX_SKY_LIGHT, 0.0F, 1.0F);
        return TwilightHorizonMath.smoothstep(0.0F, CAVE_SKY_LIGHT_UPPER_NORM, norm);
    }

    /**
     * Computes early-morning mist diffusion in {@code [0, 1]} from {@link TimeOfDayFogSettings},
     * Overworld tick time, twilight envelope, and {@code rainLevel}.
     *
     * <p>Active during dawn/early morning ({@code [22800..24000)} and {@code [0..2500]}) when
     * {@link TimeOfDayFogSettings#enabled()} pulls fog closer to the player (negative start/end offset)
     * and scales smoothly with {@link TimeOfDayFogSettings#morningMistSoftness()}.</p>
     */
    public static float morningMistDiffusion(
            @Nullable TimeOfDayFogSettings todSettings,
            double timeOfDayTicks,
            float twilightEnvelope,
            float rainLevel
    ) {
        if (todSettings == null
                || !todSettings.enabled()
                || !Double.isFinite(timeOfDayTicks)
                || timeOfDayTicks < 0.0D) {
            return 0.0F;
        }
        float softness = clamp01((float) todSettings.morningMistSoftness());
        if (softness <= 1.0E-4F) {
            return 0.0F;
        }
        // Only diffuse when TimeOfDayFogSettings actually pulls morning fog closer than daytime clear fog
        double pullPercent = Math.max(0.0D, -todSettings.nightStartOffsetPercent()) * 0.75D
                + Math.max(0.0D, -todSettings.nightEndOffsetPercent()) * 0.60D;
        float densityWeight = clamp01((float) (pullPercent / 37.5D));
        if (densityWeight <= 1.0E-4F) {
            return 0.0F;
        }

        double tod = wrapTicks(timeOfDayTicks);
        // Dawn-to-morning window: ramps in across pre-dawn [22800..23600], holds through sunrise [23600..24000) & [0..2500]
        float morningWindow;
        if (tod < FogControlMath.NIGHT_FADE_END_TICK) {
            morningWindow = 1.0F;
        } else if (tod >= 22800.0D) {
            morningWindow = TwilightHorizonMath.smoothstep(22800.0F, 23600.0F, (float) tod);
        } else {
            return 0.0F;
        }

        float todCurve = clamp01((float) FogControlMath.nightFogFactorAtTicks(tod));
        float twilightGate = TwilightHorizonMath.smoothstep(0.0F, 0.15F, clamp01(twilightEnvelope));
        // Heavy rain replaces calm morning mist with storm haze
        float dryWeight = 1.0F - clamp01(rainLevel) * 0.75F;
        return clamp01(morningWindow * todCurve * densityWeight * softness * twilightGate * dryWeight);
    }

    /**
     * Computes altitude-aware mid-range precipitation/blizzard haze diffusion in {@code [0, 1]}.
     *
     * <p>Zero in clear or dry cloudy weather so dry clouds never double-damp {@link TwilightHorizonMath}.
     * In active rain/thunder, rises smoothly and stays slightly stronger inside high-altitude snowstorms
     * ({@code cloudHeight <= cameraY < maxBuildHeight}), relaxing smoothly to {@code 0} above
     * {@code maxBuildHeight} using {@link HighAltitudeWeatherHelper}.</p>
     */
    public static float stormHazeDiffusion(
            float rainLevel,
            float thunderLevel,
            boolean highAltitudeWeatherEnabled,
            float cameraY,
            float cloudHeight,
            int maxBuildHeight
    ) {
        float rain = clamp01(rainLevel);
        float thunder = clamp01(thunderLevel);
        float precip = clamp01(rain * 0.65F + thunder * 0.35F);
        if (precip <= 1.0E-4F) {
            return 0.0F;
        }

        if (!highAltitudeWeatherEnabled || !Float.isFinite(cameraY) || Float.isNaN(cloudHeight)) {
            return clamp01(precip * 0.72F);
        }

        float belowBuildLimit = HighAltitudeWeatherHelper.snowFadeOutAlpha(
                cameraY,
                (float) maxBuildHeight,
                HighAltitudeWeatherHelper.SNOW_BUILD_LIMIT_FADE_OUT_HEIGHT
        );
        if (belowBuildLimit <= 1.0E-4F) {
            return 0.0F;
        }

        float snowAboveClouds = HighAltitudeWeatherHelper.snowFadeInAlpha(
                cameraY,
                cloudHeight,
                HighAltitudeWeatherHelper.SNOW_CLOUD_FADE_IN_HEIGHT
        );
        // Slightly thicker cohesive snowstorm haze above the cloud deck (below build limit)
        float baseHaze = Mth.lerp(snowAboveClouds, 0.72F, 0.90F);
        return clamp01(precip * baseHaze * belowBuildLimit);
    }

    /**
     * Populates {@code out} with per-frame post-pass blending weights without allocating.
     */
    public static void computePostPassParamsInto(
            @Nullable TimeOfDayFogSettings todSettings,
            double timeOfDayTicks,
            float twilightEnvelope,
            boolean twilightCloudFogTintEnabled,
            float rainLevel,
            float thunderLevel,
            boolean highAltitudeWeatherEnabled,
            float cameraY,
            float cloudHeight,
            int maxBuildHeight,
            float smoothedSkyLight,
            float voidScale,
            float bossColorModifier,
            MutablePostPassParams out
    ) {
        float cave = caveSkyExposure(smoothedSkyLight);
        out.caveExposure = cave;

        if (!twilightCloudFogTintEnabled) {
            out.directionalWeight = 0.0F;
            out.morningMistDiffusion = 0.0F;
            out.stormHazeDiffusion = 0.0F;
            return;
        }

        float clampedVoid = clamp01(voidScale);
        float voidAtten = clampedVoid * clampedVoid;
        float bossAtten = clamp01(1.0F - clamp01(bossColorModifier) * 0.65F);

        // Intentionally does NOT multiply by rain/cloud damping here so cloudy/rainy sunsets
        // never double-damp TwilightHorizonMath and match the sky dome seamlessly at fogFactor = 1.0.
        out.directionalWeight = clamp01(cave * voidAtten * bossAtten);
        out.morningMistDiffusion = morningMistDiffusion(todSettings, timeOfDayTicks, twilightEnvelope, rainLevel);
        out.stormHazeDiffusion = stormHazeDiffusion(
                rainLevel,
                thunderLevel,
                highAltitudeWeatherEnabled,
                cameraY,
                cloudHeight,
                maxBuildHeight
        );
    }

    /**
     * Maps view ray elevation {@code dirY} cleanly onto {@code max(dirY, 0.0)} so downward look rays
     * project onto the exact {@code y = 0} horizon ring matching {@code twilight_horizon.fsh}.
     */
    public static float mapHorizonPitchY(float dirY) {
        if (!Float.isFinite(dirY) || dirY <= 0.0F) {
            return 0.0F;
        }
        return Math.min(dirY, 1.0F);
    }

    /**
     * Smoothly fades horizontal azimuth sensitivity within ~4.5 degrees of the zenith/nadir pole
     * (matching {@code poleAzimuthMask} in {@code twilight_horizon.fsh} and {@code horizon_depth_fog.fsh})
     * so looking straight down never produces an azimuth pinwheel while preserving exact sky-to-fog parity.
     */
    public static float nadirFade(float dirY) {
        if (!Float.isFinite(dirY)) {
            return 1.0F;
        }
        float clamped = Mth.clamp(dirY, -1.0F, 1.0F);
        float horizLen = (float) Math.sqrt(Math.max(0.0D, 1.0D - (double) clamped * clamped));
        return TwilightHorizonMath.smoothstep(0.0F, 0.08F, horizLen);
    }

    /**
     * Computes terrain fog distance matching vanilla {@code assets/minecraft/shaders/include/fog.glsl}.
     */
    public static float computeFogDistance(float dx, float dy, float dz, @Nullable FogShapeMode shape) {
        if (shape == FogShapeMode.CYLINDER) {
            float horiz = (float) Math.sqrt((double) dx * dx + (double) dz * dz);
            return Math.max(horiz, Math.abs(dy));
        }
        return (float) Math.sqrt((double) dx * dx + (double) dy * dy + (double) dz * dz);
    }

    /**
     * Computes vanilla {@code linear_fog} smoothstep fog factor in {@code [0, 1]}, explicitly guarding
     * {@code fogEnd <= fogStart + FOG_SPAN_EPSILON} to match GLSL safety rules.
     */
    public static float computeFogFactor(float fogDist, float fogStart, float fogEnd) {
        if (!Float.isFinite(fogDist) || !Float.isFinite(fogStart) || !Float.isFinite(fogEnd)) {
            return 0.0F;
        }
        if (fogEnd <= fogStart + FOG_SPAN_EPSILON) {
            return fogDist >= fogEnd ? 1.0F : 0.0F;
        }
        return TwilightHorizonMath.smoothstep(fogStart, fogEnd, fogDist);
    }

    public static final float FAR_MIE_FOG_START = 0.45F;
    public static final float FAR_MIE_FOG_END = 0.85F;
    public static final float MID_RANGE_MIST_FADE_START = 0.50F;
    public static final float MID_RANGE_MIST_FADE_END = 0.88F;

    /**
     * Pulls standard render-distance post-pass {@code FogEnd} inside the guaranteed-loaded chunk
     * border by 0.75 chunks (12 blocks) when {@code fogEnd} targets the render-distance cutoff,
     * while leaving shorter weather/mist fog and explicit beyond-render-distance configs untouched.
     */
    public static final float CHUNK_EDGE_MARGIN_CHUNKS = 0.75F;
    public static final float EXPLICIT_BEYOND_RENDER_DISTANCE_RATIO = 1.10F;
    public static final float MIN_SAFE_CHUNK_EDGE_FOG_END = 8.0F;

    /**
     * Suppresses tight solar Mie glare on foreground and midground terrain silhouettes ({@code fogFactor <= 0.45})
     * and completes ramping ({@code smoothstep(0.45, 0.85, fogFactor)^2}) to {@code 1.0} ahead of the far chunk
     * boundary so outermost ocean and ridge pixels already match full solar horizon brightness before chunks end.
     */
    public static float farTerrainMieWeight(float fogFactor) {
        float ramp = TwilightHorizonMath.smoothstep(FAR_MIE_FOG_START, FAR_MIE_FOG_END, clamp01(fogFactor));
        return ramp * ramp;
    }

    /**
     * Resolves the effective post-pass {@code FogEnd} inside the guaranteed-loaded chunk border when
     * {@code fogEnd} targets the render-distance edge, preserving shorter weather/morning fog and
     * explicit user configs pushed beyond render distance ({@code > 110%}).
     */
    public static float resolvePostPassFogEnd(float fogEnd, int renderDistanceChunks) {
        if (!Float.isFinite(fogEnd) || renderDistanceChunks <= 0) {
            return fogEnd;
        }
        float renderDistanceBlocks = renderDistanceChunks * 16.0F;
        if (fogEnd > renderDistanceBlocks * EXPLICIT_BEYOND_RENDER_DISTANCE_RATIO) {
            return fogEnd;
        }
        float chunkEdgeSafeEnd = Math.max(
                MIN_SAFE_CHUNK_EDGE_FOG_END,
                (renderDistanceChunks - CHUNK_EDGE_MARGIN_CHUNKS) * 16.0F
        );
        return Math.min(fogEnd, chunkEdgeSafeEnd);
    }

    /**
     * Resolves effective post-pass {@code [fogStart, fogEnd]} into {@code outStartEnd[0..1]} without
     * allocating. Pulls standard render-distance {@code FogEnd} inside the loaded chunk border while
     * preserving a positive transition span if a user configured a very high {@code FogStart}.
     */
    public static void resolvePostPassFogRange(
            float fogStart,
            float fogEnd,
            int renderDistanceChunks,
            float[] outStartEnd
    ) {
        if (!Float.isFinite(fogStart) || !Float.isFinite(fogEnd) || renderDistanceChunks <= 0) {
            outStartEnd[0] = fogStart;
            outStartEnd[1] = fogEnd;
            return;
        }
        float effectiveEnd = resolvePostPassFogEnd(fogEnd, renderDistanceChunks);
        float effectiveStart = fogStart;
        if (effectiveEnd < fogEnd && effectiveStart > effectiveEnd - FogControlMath.MIN_FOG_SPAN) {
            float originalSpan = Math.max(FogControlMath.MIN_FOG_SPAN, fogEnd - fogStart);
            float shiftedStart = effectiveEnd - originalSpan;
            effectiveStart = fogStart >= 0.0F
                    ? Math.max(0.0F, shiftedStart)
                    : Math.max(FogControlMath.MIN_FOG_START, shiftedStart);
            if (effectiveStart > effectiveEnd - FogControlMath.MIN_FOG_SPAN) {
                effectiveStart = Math.max(FogControlMath.MIN_FOG_START, effectiveEnd - FogControlMath.MIN_FOG_SPAN);
            }
        }
        outStartEnd[0] = effectiveStart;
        outStartEnd[1] = effectiveEnd;
    }

    /**
     * Exact CPU mirror of {@code assets/encantation/shaders/core/horizon_depth_fog.fsh} (excluding 1/255 dither)
     * with flat zenith baseline ({@code baseSky == baseFog}) for backward compatibility with existing callers.
     */
    public static void evaluatePixelFogColorInto(
            @Nullable TwilightHorizonMath.MutableTwilightState twilight,
            float baseFogR,
            float baseFogG,
            float baseFogB,
            float directionalWeight,
            float morningMistDiffusion,
            float stormHazeDiffusion,
            float fogFactor,
            float dirX,
            float dirY,
            float dirZ,
            float[] outRgb
    ) {
        float lift = TwilightHorizonMath.computeHorizonLift(
                twilight != null ? twilight.overcastDamping : 0.0F,
                morningMistDiffusion
        );
        evaluatePixelFogColorInto(
                twilight,
                baseFogR, baseFogG, baseFogB,
                baseFogR, baseFogG, baseFogB,
                lift,
                directionalWeight,
                morningMistDiffusion,
                stormHazeDiffusion,
                fogFactor,
                dirX, dirY, dirZ,
                outRgb
        );
    }

    /**
     * Exact CPU mirror of {@code assets/encantation/shaders/core/horizon_depth_fog.fsh} (excluding 1/255 dither).
     * Evaluates the continuous all-day/all-night atmospheric sky gradient (plus twilight overlay when active)
     * for camera-relative direction {@code (dirX, dirY, dirZ)} and fog factor {@code fogFactor} in {@code [0, 1]}.
     *
     * <p>Keep constants and blend order synchronized with {@code horizon_depth_fog.fsh}.</p>
     */
    public static void evaluatePixelFogColorInto(
            @Nullable TwilightHorizonMath.MutableTwilightState twilight,
            float baseFogR,
            float baseFogG,
            float baseFogB,
            float baseSkyR,
            float baseSkyG,
            float baseSkyB,
            float horizonLift,
            float directionalWeight,
            float morningMistDiffusion,
            float stormHazeDiffusion,
            float fogFactor,
            float dirX,
            float dirY,
            float dirZ,
            float[] outRgb
    ) {
        float safeBaseR = clamp01(baseFogR);
        float safeBaseG = clamp01(baseFogG);
        float safeBaseB = clamp01(baseFogB);

        if (directionalWeight <= 0.001F) {
            outRgb[0] = safeBaseR;
            outRgb[1] = safeBaseG;
            outRgb[2] = safeBaseB;
            return;
        }

        double lenSq = (double) dirX * dirX + (double) dirY * dirY + (double) dirZ * dirZ;
        if (lenSq <= 1.0E-12D) {
            outRgb[0] = safeBaseR;
            outRgb[1] = safeBaseG;
            outRgb[2] = safeBaseB;
            return;
        }
        float invLen = (float) (1.0D / Math.sqrt(lenSq));
        float vx = dirX * invLen;
        float vy = dirY * invLen;
        float vz = dirZ * invLen;

        float clampedFactor = clamp01(fogFactor);
        float farMieWeight = farTerrainMieWeight(clampedFactor);

        // Evaluate the exact canonical all-day/night horizon-clamped atmospheric model shared with
        // twilight_horizon.fsh, suppressing tight solar Mie glare on near/midground mountain silhouettes
        // while converging identically at fogFactor = 1.0.
        TwilightHorizonMath.evaluateSkyDirectionRgb(
                twilight,
                safeBaseR,
                safeBaseG,
                safeBaseB,
                baseSkyR,
                baseSkyG,
                baseSkyB,
                horizonLift,
                vx,
                vy,
                vz,
                farMieWeight,
                outRgb
        );

        float effDirWeight = clamp01(directionalWeight);
        float fogR = Mth.lerp(effDirWeight, safeBaseR, outRgb[0]);
        float fogG = Mth.lerp(effDirWeight, safeBaseG, outRgb[1]);
        float fogB = Mth.lerp(effDirWeight, safeBaseB, outRgb[2]);

        // Mid-range haze mask finishes converging ahead of the chunk edge (fogFactor = 0.88) so
        // distant oceans and ridges converge to an exact zero-seam match with twilight_horizon.fsh.
        float midRangeMask = 1.0F - TwilightHorizonMath.smoothstep(
                MID_RANGE_MIST_FADE_START, MID_RANGE_MIST_FADE_END, clampedFactor
        );

        boolean twilightActive = twilight != null && twilight.isActive();
        if (twilightActive && morningMistDiffusion > 0.001F && effDirWeight > 0.001F && midRangeMask > 0.001F) {
            float horizLen = (float) Math.sqrt((double) vx * vx + (double) vz * vz);
            float poleAzimuthMask = TwilightHorizonMath.smoothstep(0.0F, 0.08F, horizLen);
            float horizSunDot = horizontalSunDot(vx, vz, twilight.sunDirX, twilight.sunDirZ) * poleAzimuthMask;
            float solarSide = TwilightHorizonMath.smoothstep(-0.35F, 0.85F, horizSunDot);

            float pastelR = Mth.lerp(solarSide, MIST_COOL_R, MIST_WARM_R);
            float pastelG = Mth.lerp(solarSide, MIST_COOL_G, MIST_WARM_G);
            float pastelB = Mth.lerp(solarSide, MIST_COOL_B, MIST_WARM_B);

            float mistR = Mth.lerp(0.45F, safeBaseR, pastelR);
            float mistG = Mth.lerp(0.45F, safeBaseG, pastelG);
            float mistB = Mth.lerp(0.45F, safeBaseB, pastelB);

            float mistBlend = clamp01(morningMistDiffusion * midRangeMask * effDirWeight * 0.48F);
            fogR = Mth.lerp(mistBlend, fogR, mistR);
            fogG = Mth.lerp(mistBlend, fogG, mistG);
            fogB = Mth.lerp(mistBlend, fogB, mistB);
        }

        if (stormHazeDiffusion > 0.001F && midRangeMask > 0.001F) {
            float stormBlend = clamp01(stormHazeDiffusion * midRangeMask * 0.42F);
            fogR = Mth.lerp(stormBlend, fogR, safeBaseR);
            fogG = Mth.lerp(stormBlend, fogG, safeBaseG);
            fogB = Mth.lerp(stormBlend, fogB, safeBaseB);
        }

        outRgb[0] = clamp01(fogR);
        outRgb[1] = clamp01(fogG);
        outRgb[2] = clamp01(fogB);
    }

    private static float horizontalSunDot(float vx, float vz, float sunX, float sunZ) {
        float vHorizSq = vx * vx + vz * vz;
        float sHorizSq = sunX * sunX + sunZ * sunZ;
        if (vHorizSq <= 1.0E-6F || sHorizSq <= 1.0E-6F) {
            return 0.0F;
        }
        float invV = (float) (1.0D / Math.sqrt(vHorizSq));
        float invS = (float) (1.0D / Math.sqrt(sHorizSq));
        return Mth.clamp((vx * invV) * (sunX * invS) + (vz * invV) * (sunZ * invS), -1.0F, 1.0F);
    }

    private static double wrapTicks(double timeOfDayTicks) {
        double wrapped = timeOfDayTicks % FogControlMath.DAY_LENGTH_TICKS;
        return wrapped < 0.0D ? wrapped + FogControlMath.DAY_LENGTH_TICKS : wrapped;
    }

    private static float clamp01(float value) {
        if (!Float.isFinite(value) || value <= 0.0F) {
            return 0.0F;
        }
        return Math.min(1.0F, value);
    }
}
