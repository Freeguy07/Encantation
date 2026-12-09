package com.encantation.client.render;

import net.minecraft.util.Mth;

import javax.annotation.Nullable;

/**
 * Pure, allocation-free math and color-palette model for Overworld sunrise, sunset,
 * and horizon twilight atmosphere. Free of Minecraft rendering static initialization
 * so every phase curve, palette stop, weather/Blood Moon modulation, and fragment-shader
 * mirror can be tested directly with JUnit 5.
 *
 * <p>Uses Minecraft's world-space sky convention ({@code +X} East, {@code +Y} Zenith,
 * {@code -Z} North) matching {@link GradientCloudMath#sunDirX(float)} and
 * {@link GradientCloudMath#sunDirY(float)}:</p>
 * <ul>
 *     <li>Noon ({@code timeOfDay = 0.0}): {@code sunDir = (0, +1, 0)}</li>
 *     <li>Sunset / Dusk ({@code timeOfDay = 0.25}): {@code sunDir = (-1, 0, 0)} (West)</li>
 *     <li>Midnight ({@code timeOfDay = 0.50}): {@code sunDir = (0, -1, 0)}</li>
 *     <li>Sunrise / Dawn ({@code timeOfDay = 0.75}): {@code sunDir = (+1, 0, 0)} (East)</li>
 * </ul>
 */
public final class TwilightHorizonMath {
    public static final float MIN_INTENSITY = 0.0F;
    public static final float MAX_INTENSITY = 2.0F;
    public static final float DEFAULT_INTENSITY = 1.0F;

    /**
     * Sun elevation sine bounds where twilight effects begin and end:
     * {@code +0.42} (~+24.8 deg golden-hour onset) down to {@code -0.31} (~-18.1 deg astronomical twilight cutoff,
     * keeping civil-to-nautical afterglow visibly active past {@code -15 deg} / {@code -0.2588}).
     */
    public static final float GOLDEN_HOUR_UPPER_SIN = 0.42F;
    public static final float AFTERGLOW_LOWER_SIN = -0.31F;
    public static final float ENVELOPE_ACTIVE_EPSILON = 0.001F;

    /**
     * 5-ray sun-disk visibility sampling and tight-glare smoothing constants.
     */
    public static final int SUN_DISK_SAMPLE_COUNT = 5;
    public static final float SUN_DISK_HALF_ANGLE_RAD = (float) Math.toRadians(2.0D);
    public static final float SUN_VISIBILITY_TIME_CONSTANT_SECONDS = 0.14F;
    public static final float SUN_GLARE_INDIRECT_FLOOR = 0.15F;
    public static final float SUN_OCCLUSION_MIN_SUN_Y = -0.05F;
    public static final double SUN_OCCLUSION_MAX_RAY_DISTANCE = 256.0D;

    // Dawn palette (cooler, crisper rose / peach / gold + lavender zenith)
    private static final float DAWN_HORIZON_HIGH_R = 0.97F;
    private static final float DAWN_HORIZON_HIGH_G = 0.68F;
    private static final float DAWN_HORIZON_HIGH_B = 0.44F;
    private static final float DAWN_HORIZON_DEEP_R = 0.80F;
    private static final float DAWN_HORIZON_DEEP_G = 0.43F;
    private static final float DAWN_HORIZON_DEEP_B = 0.49F;

    private static final float DAWN_MID_HIGH_R = 0.84F;
    private static final float DAWN_MID_HIGH_G = 0.50F;
    private static final float DAWN_MID_HIGH_B = 0.59F;
    private static final float DAWN_MID_DEEP_R = 0.49F;
    private static final float DAWN_MID_DEEP_G = 0.31F;
    private static final float DAWN_MID_DEEP_B = 0.49F;

    private static final float DAWN_ZENITH_HIGH_R = 0.31F;
    private static final float DAWN_ZENITH_HIGH_G = 0.34F;
    private static final float DAWN_ZENITH_HIGH_B = 0.59F;
    private static final float DAWN_ZENITH_DEEP_R = 0.13F;
    private static final float DAWN_ZENITH_DEEP_G = 0.16F;
    private static final float DAWN_ZENITH_DEEP_B = 0.34F;

    private static final float DAWN_MIE_R = 1.00F;
    private static final float DAWN_MIE_G = 0.88F;
    private static final float DAWN_MIE_B = 0.68F;

    private static final float DAWN_SHADOW_R = 0.17F;
    private static final float DAWN_SHADOW_G = 0.24F;
    private static final float DAWN_SHADOW_B = 0.38F;
    private static final float DAWN_BELT_R = 0.68F;
    private static final float DAWN_BELT_G = 0.47F;
    private static final float DAWN_BELT_B = 0.60F;

    // Dusk palette (deeper, richer burnt-amber / copper-crimson + deep indigo-violet zenith)
    private static final float DUSK_HORIZON_HIGH_R = 0.95F;
    private static final float DUSK_HORIZON_HIGH_G = 0.44F;
    private static final float DUSK_HORIZON_HIGH_B = 0.19F;
    private static final float DUSK_HORIZON_DEEP_R = 0.74F;
    private static final float DUSK_HORIZON_DEEP_G = 0.24F;
    private static final float DUSK_HORIZON_DEEP_B = 0.18F;

    private static final float DUSK_MID_HIGH_R = 0.64F;
    private static final float DUSK_MID_HIGH_G = 0.27F;
    private static final float DUSK_MID_HIGH_B = 0.36F;
    private static final float DUSK_MID_DEEP_R = 0.35F;
    private static final float DUSK_MID_DEEP_G = 0.17F;
    private static final float DUSK_MID_DEEP_B = 0.32F;

    private static final float DUSK_ZENITH_HIGH_R = 0.16F;
    private static final float DUSK_ZENITH_HIGH_G = 0.15F;
    private static final float DUSK_ZENITH_HIGH_B = 0.35F;
    private static final float DUSK_ZENITH_DEEP_R = 0.07F;
    private static final float DUSK_ZENITH_DEEP_G = 0.08F;
    private static final float DUSK_ZENITH_DEEP_B = 0.20F;

    private static final float DUSK_MIE_R = 1.00F;
    private static final float DUSK_MIE_G = 0.72F;
    private static final float DUSK_MIE_B = 0.38F;

    private static final float DUSK_SHADOW_R = 0.11F;
    private static final float DUSK_SHADOW_G = 0.15F;
    private static final float DUSK_SHADOW_B = 0.29F;
    private static final float DUSK_BELT_R = 0.58F;
    private static final float DUSK_BELT_G = 0.35F;
    private static final float DUSK_BELT_B = 0.49F;

    // Blood Moon crimson-rust bias targets
    private static final float BLOOD_HORIZON_R = 0.64F;
    private static final float BLOOD_HORIZON_G = 0.12F;
    private static final float BLOOD_HORIZON_B = 0.10F;
    private static final float BLOOD_MID_R = 0.34F;
    private static final float BLOOD_MID_G = 0.07F;
    private static final float BLOOD_MID_B = 0.09F;
    private static final float BLOOD_ZENITH_R = 0.11F;
    private static final float BLOOD_ZENITH_G = 0.025F;
    private static final float BLOOD_ZENITH_B = 0.035F;
    private static final float BLOOD_MIE_R = 0.88F;
    private static final float BLOOD_MIE_G = 0.22F;
    private static final float BLOOD_MIE_B = 0.14F;
    private static final float BLOOD_SHADOW_R = 0.12F;
    private static final float BLOOD_SHADOW_G = 0.03F;
    private static final float BLOOD_SHADOW_B = 0.04F;
    private static final float BLOOD_BELT_R = 0.42F;
    private static final float BLOOD_BELT_G = 0.11F;
    private static final float BLOOD_BELT_B = 0.13F;

    private TwilightHorizonMath() {
    }

    /**
     * Reusable per-frame container populated by {@link #computeInto} without heap allocations.
     */
    public static final class MutableTwilightState {
        public float sunDirX;
        public float sunDirY;
        public float sunDirZ;
        public float duskWeight;
        public float goldenHourWeight;
        public float horizonCrossingWeight;
        public float afterglowWeight;
        public float envelope;
        public float solarGlow;
        public float antiSolarStrength;
        public float mieStrength;
        public float mieTightness;
        public float overcastDamping;
        public float dramaIntensity;
        public float bloodMoonIntensity;
        /**
         * Smoothed sun-disk visibility in {@code [0, 1]} ({@code 1.0} = unobstructed, {@code 0.0} = occluded).
         */
        public float sunVisibility = 1.0F;

        public float horizonR, horizonG, horizonB;
        public float midSkyR, midSkyG, midSkyB;
        public float zenithR, zenithG, zenithB;
        public float antiSolarShadowR, antiSolarShadowG, antiSolarShadowB;
        public float antiSolarBeltR, antiSolarBeltG, antiSolarBeltB;
        public float mieHaloR, mieHaloG, mieHaloB;

        public float cloudTwilightStrength;
        public float cloudWarmR, cloudWarmG, cloudWarmB;
        public float cloudCoolR, cloudCoolG, cloudCoolB;
        public float cloudAmbientR, cloudAmbientG, cloudAmbientB;
        public float cloudBounceR, cloudBounceG, cloudBounceB;

        private final float[] colorScratch = new float[3];

        public boolean isActive() {
            return this.envelope > ENVELOPE_ACTIVE_EPSILON;
        }
    }

    public static float sunDirX(float timeOfDay) {
        float safe = Float.isFinite(timeOfDay) ? timeOfDay : 0.0F;
        return -Mth.sin(safe * Mth.TWO_PI);
    }

    public static float sunDirY(float timeOfDay) {
        float safe = Float.isFinite(timeOfDay) ? timeOfDay : 0.0F;
        return Mth.cos(safe * Mth.TWO_PI);
    }

    /**
     * Populates {@code outDirs15} ({@code 5 * 3} floats) with 5 unit-length ray directions covering the
     * vanilla sun disk: center ray along {@code sunDir} plus 4 orthogonal edge rays tilted by
     * {@code halfAngleRad} around an orthonormal basis perpendicular to {@code sunDir}.
     */
    public static void computeSunDiskSampleDirections(
            float sunDirX,
            float sunDirY,
            float sunDirZ,
            float halfAngleRad,
            float[] outDirs15
    ) {
        float invLen = invLength(sunDirX, sunDirY, sunDirZ);
        float sx;
        float sy;
        float sz;
        if (invLen > 0.0F) {
            sx = sunDirX * invLen;
            sy = sunDirY * invLen;
            sz = sunDirZ * invLen;
        } else {
            sx = 0.0F;
            sy = 1.0F;
            sz = 0.0F;
        }

        // Choose a non-collinear reference vector to avoid gimbal degeneracy near zenith/nadir
        float refX;
        float refY;
        float refZ;
        if (Math.abs(sy) < 0.9F) {
            refX = 0.0F;
            refY = 1.0F;
            refZ = 0.0F;
        } else {
            refX = 0.0F;
            refY = 0.0F;
            refZ = 1.0F;
        }

        // u = normalize(cross(ref, s))
        float ux = refY * sz - refZ * sy;
        float uy = refZ * sx - refX * sz;
        float uz = refX * sy - refY * sx;
        float invU = invLength(ux, uy, uz);
        ux *= invU;
        uy *= invU;
        uz *= invU;

        // v = normalize(cross(s, u))
        float vx = sy * uz - sz * uy;
        float vy = sz * ux - sx * uz;
        float vz = sx * uy - sy * ux;
        float invV = invLength(vx, vy, vz);
        vx *= invV;
        vy *= invV;
        vz *= invV;

        float safeAngle = Float.isFinite(halfAngleRad)
                ? Mth.clamp(halfAngleRad, 0.0F, (float) (Math.PI * 0.25D))
                : SUN_DISK_HALF_ANGLE_RAD;
        float cosA = (float) Math.cos(safeAngle);
        float sinA = (float) Math.sin(safeAngle);

        // 0: center ray
        outDirs15[0] = sx;
        outDirs15[1] = sy;
        outDirs15[2] = sz;
        // 1: +u edge
        writeNormalizedSample(cosA * sx + sinA * ux, cosA * sy + sinA * uy, cosA * sz + sinA * uz, outDirs15, 3);
        // 2: -u edge
        writeNormalizedSample(cosA * sx - sinA * ux, cosA * sy - sinA * uy, cosA * sz - sinA * uz, outDirs15, 6);
        // 3: +v edge
        writeNormalizedSample(cosA * sx + sinA * vx, cosA * sy + sinA * vy, cosA * sz + sinA * vz, outDirs15, 9);
        // 4: -v edge
        writeNormalizedSample(cosA * sx - sinA * vx, cosA * sy - sinA * vy, cosA * sz - sinA * vz, outDirs15, 12);
    }

    private static void writeNormalizedSample(float x, float y, float z, float[] out, int offset) {
        float inv = invLength(x, y, z);
        if (inv > 0.0F) {
            out[offset] = x * inv;
            out[offset + 1] = y * inv;
            out[offset + 2] = z * inv;
        } else {
            out[offset] = 0.0F;
            out[offset + 1] = 1.0F;
            out[offset + 2] = 0.0F;
        }
    }

    /**
     * Frame-rate-independent exponential smoothing for sun visibility in {@code [0, 1]}.
     */
    public static float smoothSunVisibility(float current, float target, float deltaSeconds, float timeConstant) {
        float safeCurrent = clamp01(current);
        float safeTarget = clamp01(target);
        if (!Float.isFinite(deltaSeconds) || deltaSeconds <= 0.0F) {
            return safeCurrent;
        }
        if (!Float.isFinite(timeConstant) || timeConstant <= 1.0E-5F) {
            return safeTarget;
        }
        float alpha = 1.0F - (float) Math.exp(-(double) deltaSeconds / (double) timeConstant);
        return clamp01(safeCurrent + (safeTarget - safeCurrent) * alpha);
    }

    /**
     * Maps sun-disk visibility {@code [0, 1]} to a tight-glare multiplier in {@code [0.15, 1.0]} so an
     * obstructed sun still leaves subtle indirect scatter peeking over a ridge without blinding glare.
     * Keep synchronized with {@code twilight_horizon.fsh}, {@code horizon_depth_fog.fsh}, and {@code gradient_clouds.fsh}.
     */
    public static float sunGlareMultiplier(float sunVisibility) {
        return SUN_GLARE_INDIRECT_FLOOR + (1.0F - SUN_GLARE_INDIRECT_FLOOR) * clamp01(sunVisibility);
    }

    /**
     * Smooth dawn-to-dusk blend factor: {@code 0.0} at sunrise ({@code sunDirX = +1}),
     * {@code 1.0} at sunset ({@code sunDirX = -1}), smoothly {@code 0.5} at zenith/nadir.
     */
    public static float duskWeight(float sunDirX) {
        if (!Float.isFinite(sunDirX)) {
            return 0.5F;
        }
        return 1.0F - smoothstep(-0.20F, 0.20F, sunDirX);
    }

    /**
     * Smooth golden-hour weight peaking when the sun is slightly above the horizon
     * (~+8 deg, {@code sunDirY ≈ 0.14}), fading cleanly to 0 at midday ({@code >= 0.42})
     * and shortly below the horizon ({@code <= -0.04}).
     */
    public static float goldenHourWeight(float sunDirY) {
        if (!Float.isFinite(sunDirY) || sunDirY <= -0.04F || sunDirY >= GOLDEN_HOUR_UPPER_SIN) {
            return 0.0F;
        }
        float rise = smoothstep(-0.04F, 0.13F, sunDirY);
        float fall = 1.0F - smoothstep(0.15F, GOLDEN_HOUR_UPPER_SIN, sunDirY);
        return clamp01(rise * fall);
    }

    /**
     * Smooth horizon-crossing weight peaking at {@code sunDirY = 0.0}, spanning {@code [-0.14, +0.20]}.
     */
    public static float horizonCrossingWeight(float sunDirY) {
        if (!Float.isFinite(sunDirY) || sunDirY <= -0.14F || sunDirY >= 0.20F) {
            return 0.0F;
        }
        float rise = smoothstep(-0.14F, -0.01F, sunDirY);
        float fall = 1.0F - smoothstep(0.01F, 0.20F, sunDirY);
        return clamp01(rise * fall);
    }

    /**
     * Smooth civil-to-nautical afterglow weight lingering past sunset / ahead of sunrise
     * down past {@code -15 deg} ({@code sin(-15 deg) = -0.2588}) and smoothly vanishing by
     * {@code -18.1 deg} ({@code sunDirY = -0.31}).
     */
    public static float afterglowWeight(float sunDirY) {
        if (!Float.isFinite(sunDirY) || sunDirY <= AFTERGLOW_LOWER_SIN || sunDirY >= 0.07F) {
            return 0.0F;
        }
        float lower = smoothstep(AFTERGLOW_LOWER_SIN, -0.09F, sunDirY);
        float upper = 1.0F - smoothstep(-0.06F, 0.07F, sunDirY);
        return clamp01(lower * upper);
    }

    /**
     * Smooth anti-solar Earth's shadow &amp; Belt of Venus phase weight peaking near horizon crossing
     * and civil twilight ({@code sunDirY ∈ [-0.18, +0.16]}), fading out before astronomical night.
     */
    public static float antiSolarWeight(float sunDirY) {
        if (!Float.isFinite(sunDirY) || sunDirY <= -0.18F || sunDirY >= 0.16F) {
            return 0.0F;
        }
        float lower = smoothstep(-0.18F, -0.03F, sunDirY);
        float upper = 1.0F - smoothstep(0.01F, 0.16F, sunDirY);
        return clamp01(lower * upper);
    }

    /**
     * Combined C1-smooth twilight activity envelope in {@code [0, 1]}.
     * Strictly {@code 0.0} at full day ({@code sunDirY >= 0.42}) and deep night ({@code sunDirY <= -0.31}).
     */
    public static float twilightEnvelope(float sunDirY) {
        float g = goldenHourWeight(sunDirY);
        float c = horizonCrossingWeight(sunDirY);
        float a = afterglowWeight(sunDirY);
        float combined = 1.0F - (1.0F - g * 0.80F) * (1.0F - c * 0.98F) * (1.0F - a * 0.92F);
        return clamp01(combined);
    }

    /**
     * Computes smooth overcast/weather damping in {@code [0, 1]} from precipitation and cloud coverage
     * ({@code 0.0} = crystal clear / sunny, {@code ~0.13} = cloudy, {@code 0.65..1.0} = rain / thunderstorm).
     */
    public static float overcastDamping(float rainLevel, float thunderLevel, double cloudCoverage) {
        float rain = clamp01(rainLevel);
        float thunder = clamp01(thunderLevel);
        float cov = Double.isFinite(cloudCoverage) ? clamp01((float) cloudCoverage) : 0.25F;

        float cloudFactor = smoothstep(0.25F, 1.0F, cov) * 0.42F;
        float precipFactor = clamp01(rain * 0.62F + thunder * 0.38F);
        float dominant = Math.max(cloudFactor, precipFactor);
        float secondary = Math.min(cloudFactor, precipFactor);
        return clamp01(dominant + secondary * 0.25F);
    }

    public static float sanitizeIntensity(double intensityScalar) {
        if (!Double.isFinite(intensityScalar)) {
            return DEFAULT_INTENSITY;
        }
        return Mth.clamp((float) intensityScalar, MIN_INTENSITY, MAX_INTENSITY);
    }

    /**
     * Populates {@code out} with all atmospheric twilight parameters and palette stops for the current frame.
     */
    public static void computeInto(
            float timeOfDay,
            float rainLevel,
            float thunderLevel,
            double cloudCoverage,
            float bloodMoonIntensity,
            double intensityScalar,
            boolean antiSolarEnabled,
            MutableTwilightState out
    ) {
        float sx = sunDirX(timeOfDay);
        float sy = sunDirY(timeOfDay);
        float dusk = duskWeight(sx);
        float golden = goldenHourWeight(sy);
        float crossing = horizonCrossingWeight(sy);
        float afterglow = afterglowWeight(sy);
        float rawEnvelope = twilightEnvelope(sy);
        float overcast = overcastDamping(rainLevel, thunderLevel, cloudCoverage);
        float blood = clamp01(bloodMoonIntensity);
        float drama = sanitizeIntensity(intensityScalar);

        // Scale overall visibility smoothly with drama scalar (0.0 -> off, 1.0 -> full, up to 2.0 -> heightened)
        float dramaEnvelopeScale = drama <= 1.0F ? drama : 1.0F + (drama - 1.0F) * 0.14F;
        float envelope = clamp01(rawEnvelope * dramaEnvelopeScale * (1.0F - overcast * 0.28F));

        out.sunDirX = sx;
        out.sunDirY = sy;
        out.sunDirZ = 0.0F;
        out.duskWeight = dusk;
        out.goldenHourWeight = golden;
        out.horizonCrossingWeight = crossing;
        out.afterglowWeight = afterglow;
        out.overcastDamping = overcast;
        out.dramaIntensity = drama;
        out.bloodMoonIntensity = blood;
        out.envelope = envelope;
        out.sunVisibility = 1.0F;

        // Deep-phase progression shifts golden/crossing stops smoothly into richer civil/nautical afterglow stops
        float deepPhase = clamp01(afterglow * 0.85F + (1.0F - smoothstep(-0.10F, 0.08F, sy)) * 0.35F);
        float solarGlow = clamp01((golden * 0.62F + crossing * 1.00F + afterglow * 0.72F) * (1.0F - overcast * 0.38F));
        out.solarGlow = solarGlow;

        float antiBase = antiSolarEnabled ? antiSolarWeight(sy) : 0.0F;
        out.antiSolarStrength = clamp01(antiBase * (1.0F - overcast * 0.85F) * Math.min(drama, 1.35F));

        // Forward-scattering Mie halo behind the sun disk: strongest near crossing/golden hour, softens into haze when stormy
        float sunAboveFade = smoothstep(-0.14F, 0.04F, sy);
        float mieBase = (golden * 0.78F + crossing * 1.00F + afterglow * 0.30F) * sunAboveFade;
        float dramaMieBoost = drama <= 1.0F ? drama : 1.0F + (drama - 1.0F) * 0.35F;
        out.mieStrength = clamp01(mieBase * (1.0F - overcast * 0.65F) * dramaMieBoost);
        out.mieTightness = Mth.lerp(overcast, 16.0F, 5.5F);

        // Interpolate Dawn <-> Dusk palettes and high <-> deep phase stops
        float dHorR = Mth.lerp(deepPhase, DAWN_HORIZON_HIGH_R, DAWN_HORIZON_DEEP_R);
        float dHorG = Mth.lerp(deepPhase, DAWN_HORIZON_HIGH_G, DAWN_HORIZON_DEEP_G);
        float dHorB = Mth.lerp(deepPhase, DAWN_HORIZON_HIGH_B, DAWN_HORIZON_DEEP_B);
        float uHorR = Mth.lerp(deepPhase, DUSK_HORIZON_HIGH_R, DUSK_HORIZON_DEEP_R);
        float uHorG = Mth.lerp(deepPhase, DUSK_HORIZON_HIGH_G, DUSK_HORIZON_DEEP_G);
        float uHorB = Mth.lerp(deepPhase, DUSK_HORIZON_HIGH_B, DUSK_HORIZON_DEEP_B);

        float horR = Mth.lerp(dusk, dHorR, uHorR);
        float horG = Mth.lerp(dusk, dHorG, uHorG);
        float horB = Mth.lerp(dusk, dHorB, uHorB);

        float dMidR = Mth.lerp(deepPhase, DAWN_MID_HIGH_R, DAWN_MID_DEEP_R);
        float dMidG = Mth.lerp(deepPhase, DAWN_MID_HIGH_G, DAWN_MID_DEEP_G);
        float dMidB = Mth.lerp(deepPhase, DAWN_MID_HIGH_B, DAWN_MID_DEEP_B);
        float uMidR = Mth.lerp(deepPhase, DUSK_MID_HIGH_R, DUSK_MID_DEEP_R);
        float uMidG = Mth.lerp(deepPhase, DUSK_MID_HIGH_G, DUSK_MID_DEEP_G);
        float uMidB = Mth.lerp(deepPhase, DUSK_MID_HIGH_B, DUSK_MID_DEEP_B);

        float midR = Mth.lerp(dusk, dMidR, uMidR);
        float midG = Mth.lerp(dusk, dMidG, uMidG);
        float midB = Mth.lerp(dusk, dMidB, uMidB);

        float dZenR = Mth.lerp(deepPhase, DAWN_ZENITH_HIGH_R, DAWN_ZENITH_DEEP_R);
        float dZenG = Mth.lerp(deepPhase, DAWN_ZENITH_HIGH_G, DAWN_ZENITH_DEEP_G);
        float dZenB = Mth.lerp(deepPhase, DAWN_ZENITH_HIGH_B, DAWN_ZENITH_DEEP_B);
        float uZenR = Mth.lerp(deepPhase, DUSK_ZENITH_HIGH_R, DUSK_ZENITH_DEEP_R);
        float uZenG = Mth.lerp(deepPhase, DUSK_ZENITH_HIGH_G, DUSK_ZENITH_DEEP_G);
        float uZenB = Mth.lerp(deepPhase, DUSK_ZENITH_HIGH_B, DUSK_ZENITH_DEEP_B);

        float zenR = Mth.lerp(dusk, dZenR, uZenR);
        float zenG = Mth.lerp(dusk, dZenG, uZenG);
        float zenB = Mth.lerp(dusk, dZenB, uZenB);

        float mieR = Mth.lerp(dusk, DAWN_MIE_R, DUSK_MIE_R);
        float mieG = Mth.lerp(dusk, DAWN_MIE_G, DUSK_MIE_G);
        float mieB = Mth.lerp(dusk, DAWN_MIE_B, DUSK_MIE_B);

        float shR = Mth.lerp(dusk, DAWN_SHADOW_R, DUSK_SHADOW_R);
        float shG = Mth.lerp(dusk, DAWN_SHADOW_G, DUSK_SHADOW_G);
        float shB = Mth.lerp(dusk, DAWN_SHADOW_B, DUSK_SHADOW_B);

        float beltR = Mth.lerp(dusk, DAWN_BELT_R, DUSK_BELT_R);
        float beltG = Mth.lerp(dusk, DAWN_BELT_G, DUSK_BELT_G);
        float beltB = Mth.lerp(dusk, DAWN_BELT_B, DUSK_BELT_B);

        // Apply Blood Moon crimson-rust atmospheric bias
        if (blood > 0.0F) {
            float bloodBias = blood * 0.88F;
            horR = Mth.lerp(bloodBias, horR, BLOOD_HORIZON_R);
            horG = Mth.lerp(bloodBias, horG, BLOOD_HORIZON_G);
            horB = Mth.lerp(bloodBias, horB, BLOOD_HORIZON_B);

            midR = Mth.lerp(bloodBias, midR, BLOOD_MID_R);
            midG = Mth.lerp(bloodBias, midG, BLOOD_MID_G);
            midB = Mth.lerp(bloodBias, midB, BLOOD_MID_B);

            zenR = Mth.lerp(bloodBias, zenR, BLOOD_ZENITH_R);
            zenG = Mth.lerp(bloodBias, zenG, BLOOD_ZENITH_G);
            zenB = Mth.lerp(bloodBias, zenB, BLOOD_ZENITH_B);

            mieR = Mth.lerp(bloodBias, mieR, BLOOD_MIE_R);
            mieG = Mth.lerp(bloodBias, mieG, BLOOD_MIE_G);
            mieB = Mth.lerp(bloodBias, mieB, BLOOD_MIE_B);

            shR = Mth.lerp(bloodBias, shR, BLOOD_SHADOW_R);
            shG = Mth.lerp(bloodBias, shG, BLOOD_SHADOW_G);
            shB = Mth.lerp(bloodBias, shB, BLOOD_SHADOW_B);

            beltR = Mth.lerp(bloodBias, beltR, BLOOD_BELT_R);
            beltG = Mth.lerp(bloodBias, beltG, BLOOD_BELT_G);
            beltB = Mth.lerp(bloodBias, beltB, BLOOD_BELT_B);
        }

        // Apply intensity/drama saturation boost (> 1.0 enriches without neon blowout)
        float satBoost = drama > 1.0F ? 1.0F + (drama - 1.0F) * 0.28F : Mth.lerp(drama, 0.55F, 1.0F);
        // Apply weather/overcast desaturation and moody darkening so stormy sunsets never look neon
        float desat = overcast * 0.68F;
        float dim = 1.0F - overcast * 0.42F;

        float[] tmp = out.colorScratch;
        modulateColor(horR, horG, horB, satBoost, desat, dim, tmp);
        out.horizonR = tmp[0];
        out.horizonG = tmp[1];
        out.horizonB = tmp[2];

        modulateColor(midR, midG, midB, satBoost, desat, dim, tmp);
        out.midSkyR = tmp[0];
        out.midSkyG = tmp[1];
        out.midSkyB = tmp[2];

        modulateColor(zenR, zenG, zenB, satBoost, desat * 0.85F, dim, tmp);
        out.zenithR = tmp[0];
        out.zenithG = tmp[1];
        out.zenithB = tmp[2];

        modulateColor(mieR, mieG, mieB, satBoost, desat * 0.55F, 1.0F - overcast * 0.30F, tmp);
        out.mieHaloR = tmp[0];
        out.mieHaloG = tmp[1];
        out.mieHaloB = tmp[2];

        modulateColor(shR, shG, shB, 1.0F, desat * 0.75F, dim, tmp);
        out.antiSolarShadowR = tmp[0];
        out.antiSolarShadowG = tmp[1];
        out.antiSolarShadowB = tmp[2];

        modulateColor(beltR, beltG, beltB, satBoost, desat * 0.80F, dim, tmp);
        out.antiSolarBeltR = tmp[0];
        out.antiSolarBeltG = tmp[1];
        out.antiSolarBeltB = tmp[2];

        // Cloud twilight warm (sunward base/edge), cool (anti-solar shade), chromatic sky-lit ambient, and horizon bounce
        out.cloudTwilightStrength = clamp01(envelope * (0.58F + 0.42F * solarGlow) * (1.0F - overcast * 0.22F));
        out.cloudWarmR = clamp01(Mth.lerp(0.35F, out.horizonR, out.mieHaloR));
        out.cloudWarmG = clamp01(Mth.lerp(0.35F, out.horizonG, out.mieHaloG));
        out.cloudWarmB = clamp01(Mth.lerp(0.35F, out.horizonB, out.mieHaloB));

        out.cloudCoolR = clamp01(Mth.lerp(0.55F, out.zenithR, out.antiSolarBeltR));
        out.cloudCoolG = clamp01(Mth.lerp(0.55F, out.zenithG, out.antiSolarBeltG));
        out.cloudCoolB = clamp01(Mth.lerp(0.55F, out.zenithB, out.antiSolarBeltB));

        float skyFillR = Mth.lerp(0.58F, out.zenithR, out.midSkyR);
        float skyFillG = Mth.lerp(0.58F, out.zenithG, out.midSkyG);
        float skyFillB = Mth.lerp(0.58F, out.zenithB, out.midSkyB);
        float liftTargetR = Mth.lerp(0.28F, out.antiSolarBeltR, out.horizonR);
        float liftTargetG = Mth.lerp(0.28F, out.antiSolarBeltG, out.horizonG);
        float liftTargetB = Mth.lerp(0.28F, out.antiSolarBeltB, out.horizonB);
        float ambientLift = 0.25F * (0.40F + 0.60F * solarGlow);
        out.cloudAmbientR = clamp01(Mth.lerp(ambientLift, skyFillR, liftTargetR));
        out.cloudAmbientG = clamp01(Mth.lerp(ambientLift, skyFillG, liftTargetG));
        out.cloudAmbientB = clamp01(Mth.lerp(ambientLift, skyFillB, liftTargetB));

        out.cloudBounceR = clamp01(Mth.lerp(0.52F, out.midSkyR, out.horizonR));
        out.cloudBounceG = clamp01(Mth.lerp(0.52F, out.midSkyG, out.horizonG));
        out.cloudBounceB = clamp01(Mth.lerp(0.52F, out.midSkyB, out.horizonB));
    }

    /**
     * Exact CPU mirror of {@code twilight_horizon.fsh}, {@code horizon_depth_fog.fsh}, and
     * {@code gradient_clouds.fsh}'s canonical horizon-clamped atmospheric gradient evaluation for a unit
     * view direction {@code (dirX, dirY, dirZ)} over {@code (baseSkyR, baseSkyG, baseSkyB)}.
     *
     * <p>Downward rays ({@code dirY < 0}) are projected cleanly onto the {@code y = 0} horizon ring so
     * sky dome, ocean/terrain depth fog, and distant clouds share an identical horizon color with zero
     * below-horizon drop-off band or chunk-edge seam. Keep constants synchronized across all three shaders.</p>
     */
    public static void evaluateSkyDirectionRgb(
            MutableTwilightState state,
            float baseSkyR,
            float baseSkyG,
            float baseSkyB,
            float dirX,
            float dirY,
            float dirZ,
            float[] outRgb
    ) {
        evaluateSkyDirectionRgb(state, baseSkyR, baseSkyG, baseSkyB, dirX, dirY, dirZ, 1.0F, outRgb);
    }

    /**
     * Evaluates the canonical horizon-clamped atmospheric gradient with an explicit distance weight
     * {@code tightMieDistanceWeight} in {@code [0, 1]} applied only to the tight forward-scattering solar
     * Mie glare core (mirroring {@code horizon_depth_fog.fsh}'s near/mid-range terrain glare suppression).
     */
    public static void evaluateSkyDirectionRgb(
            MutableTwilightState state,
            float baseFogR,
            float baseFogG,
            float baseFogB,
            float dirX,
            float dirY,
            float dirZ,
            float tightMieDistanceWeight,
            float[] outRgb
    ) {
        float lift = state != null ? state.overcastDamping : 0.0F;
        evaluateSkyDirectionRgb(
                state,
                baseFogR, baseFogG, baseFogB,
                baseFogR, baseFogG, baseFogB,
                lift,
                dirX, dirY, dirZ,
                tightMieDistanceWeight,
                outRgb
        );
    }

    /**
     * Decodes a normalized sRGB channel in {@code [0, 1]} into approximate linear light ({@code pow(c, 2.2)}),
     * preserving exact {@code 0.0} and guarding against non-finite or negative inputs.
     */
    public static float srgbToLinear(float c) {
        float clamped = clamp01(c);
        if (clamped <= 0.0F) {
            return 0.0F;
        }
        return (float) Math.pow(Math.max(clamped, 1.0E-6F), 2.2D);
    }

    /**
     * Encodes a linear-light channel in {@code [0, 1]} back into approximate sRGB ({@code pow(c, 1/2.2)}),
     * preserving exact {@code 0.0} and guarding against non-finite or negative inputs.
     */
    public static float linearToSrgb(float c) {
        float clamped = clamp01(c);
        if (clamped <= 0.0F) {
            return 0.0F;
        }
        return clamp01((float) Math.pow(Math.max(clamped, 1.0E-6F), 1.0D / 2.2D));
    }

    /**
     * Interpolates two sRGB channel values {@code a} and {@code b} in linear light space by {@code t}
     * in {@code [0, 1]}, eliminating muddy mid-bands in deep blue and dark night skies.
     */
    public static float mixLinearSrgb(float a, float b, float t) {
        float weight = clamp01(t);
        float linA = srgbToLinear(a);
        float linB = srgbToLinear(b);
        return linearToSrgb(linA + (linB - linA) * weight);
    }

    /**
     * Computes the shared weather/mist horizon-widening lift factor in {@code [0, 1]}.
     * Clear air yields {@code 0.0}; overcast weather, rain, and morning mist raise the atmospheric
     * horizon skirt naturally without creating a hard shelf.
     */
    public static float computeHorizonLift(float overcastDamping, float morningMistDiffusion) {
        return clamp01(Math.max(clamp01(overcastDamping), clamp01(morningMistDiffusion) * 0.75F));
    }

    /**
     * Evaluates the continuous wide-skirt atmospheric horizon weight in {@code [0, 1]} over
     * clamped elevation {@code elevPos = clamp(evalDir.y, 0, 1)}:
     * {@code 1.0} at the horizon ({@code elevPos == 0}), {@code 0.0} at zenith ({@code elevPos == 1}),
     * with strictly monotonic C-infinity falloff combining a broad Rayleigh skirt and a gentle lower veil.
     *
     * <p>Keep constants synchronized with {@code twilight_horizon.fsh}, {@code horizon_depth_fog.fsh},
     * and {@code gradient_clouds.fsh}.</p>
     */
    public static float atmosphereHorizonWeight(float elevPos, float horizonLift) {
        float e = clamp01(elevPos);
        float oneMinusE = 1.0F - e;
        if (oneMinusE <= 0.0F) {
            return 0.0F;
        }
        float lift = clamp01(horizonLift);
        float broadExp = Mth.lerp(lift, 2.6F, 1.85F);
        float veilExp = Mth.lerp(lift, 7.0F, 4.5F);
        float veilShare = Mth.lerp(lift, 0.28F, 0.36F);
        float safeBase = Math.max(oneMinusE, 1.0E-6F);
        float broad = (float) Math.pow(safeBase, broadExp);
        float veil = (float) Math.pow(safeBase, veilExp);
        return clamp01((1.0F - veilShare) * broad + veilShare * veil);
    }

    /**
     * Evaluates the continuous all-day/all-night base atmospheric gradient from horizon {@code baseFog}
     * ({@code elevPos = 0}) up to live biome zenith {@code baseSky} ({@code elevPos = 1}) in linear light space.
     */
    public static void evaluateBaseAtmosphereRgb(
            float baseFogR,
            float baseFogG,
            float baseFogB,
            float baseSkyR,
            float baseSkyG,
            float baseSkyB,
            float elevPos,
            float horizonLift,
            float[] outRgb
    ) {
        float horizonWeight = atmosphereHorizonWeight(elevPos, horizonLift);
        outRgb[0] = mixLinearSrgb(baseSkyR, baseFogR, horizonWeight);
        outRgb[1] = mixLinearSrgb(baseSkyG, baseFogG, horizonWeight);
        outRgb[2] = mixLinearSrgb(baseSkyB, baseFogB, horizonWeight);
    }

    /**
     * Canonical all-day/all-night Overworld sky evaluation synchronized identically across
     * {@code twilight_horizon.fsh}, {@code horizon_depth_fog.fsh}, and {@code gradient_clouds.fsh}.
     *
     * <p>Projects downward directions ({@code dirY < 0}) onto the exact {@code y = 0} horizon ring,
     * evaluates the continuous wide-skirt linear-space gradient from {@code baseFog} to live zenith
     * {@code baseSky}, and layers the directional twilight palette smoothly on top when active.</p>
     */
    public static void evaluateSkyDirectionRgb(
            @Nullable MutableTwilightState state,
            float baseFogR,
            float baseFogG,
            float baseFogB,
            float baseSkyR,
            float baseSkyG,
            float baseSkyB,
            float horizonLift,
            float dirX,
            float dirY,
            float dirZ,
            float tightMieDistanceWeight,
            float[] outRgb
    ) {
        float safeFogR = clamp01(baseFogR);
        float safeFogG = clamp01(baseFogG);
        float safeFogB = clamp01(baseFogB);
        float safeSkyR = clamp01(baseSkyR);
        float safeSkyG = clamp01(baseSkyG);
        float safeSkyB = clamp01(baseSkyB);

        float invLen = invLength(dirX, dirY, dirZ);
        if (invLen <= 0.0F) {
            outRgb[0] = safeFogR;
            outRgb[1] = safeFogG;
            outRgb[2] = safeFogB;
            return;
        }
        float vx = dirX * invLen;
        float vy = dirY * invLen;
        float vz = dirZ * invLen;

        float horizLenSq = vx * vx + vz * vz;
        float horizLen = (float) Math.sqrt(horizLenSq);
        // Smooth azimuth damping only within ~4.5 deg of zenith/nadir pole to avoid pole pinwheel artifacts
        float poleAzimuthMask = smoothstep(0.0F, 0.08F, horizLen);

        float elevPos = Math.max(vy, 0.0F);
        evaluateBaseAtmosphereRgb(safeFogR, safeFogG, safeFogB, safeSkyR, safeSkyG, safeSkyB, elevPos, horizonLift, outRgb);
        if (state == null || !state.isActive()) {
            return;
        }

        float baseAtmoR = outRgb[0];
        float baseAtmoG = outRgb[1];
        float baseAtmoB = outRgb[2];

        float ex;
        float ey;
        float ez;
        if (vy >= 0.0F) {
            ex = vx;
            ey = vy;
            ez = vz;
        } else if (horizLenSq > 1.0E-8F) {
            float invHoriz = 1.0F / horizLen;
            ex = vx * invHoriz;
            ey = 0.0F;
            ez = vz * invHoriz;
        } else {
            ex = 0.0F;
            ey = 1.0F;
            ez = 0.0F;
        }

        float sunDot = ex * state.sunDirX + ey * state.sunDirY + ez * state.sunDirZ;
        if (vy < 0.0F) {
            sunDot *= poleAzimuthMask;
        }

        // Horizontal azimuth alignment with the sun (safe near zenith/nadir when |dir.xz| -> 0)
        float horizSunDot = horizontalSunDot(vx, vz, state.sunDirX, state.sunDirZ) * poleAzimuthMask;
        float solarSide = smoothstep(-0.35F, 0.85F, horizSunDot);
        float antiSolarSide = smoothstep(0.15F, 0.92F, -horizSunDot);

        // Multi-stop vertical gradient (horizon -> mid-sky -> zenith), lifted wider along the solar azimuth
        float midPivot = Mth.lerp(solarSide, 0.14F, 0.28F);
        float lowT = smoothstep(0.0F, midPivot, elevPos);
        float highT = smoothstep(midPivot * 0.65F, 0.82F, elevPos);

        float gradR = Mth.lerp(lowT, state.horizonR, state.midSkyR);
        float gradG = Mth.lerp(lowT, state.horizonG, state.midSkyG);
        float gradB = Mth.lerp(lowT, state.horizonB, state.midSkyB);

        gradR = Mth.lerp(highT, gradR, state.zenithR);
        gradG = Mth.lerp(highT, gradG, state.zenithG);
        gradB = Mth.lerp(highT, gradB, state.zenithB);

        // Directional solar horizon band widening (keeps lateral & anti-solar horizon calmer)
        float solarBandLift = (1.0F - smoothstep(0.0F, 0.34F, elevPos)) * solarSide * state.solarGlow;
        float warmHorizonBoost = solarBandLift * 0.42F;
        gradR = Mth.lerp(warmHorizonBoost, gradR, state.horizonR);
        gradG = Mth.lerp(warmHorizonBoost, gradG, state.horizonG);
        gradB = Mth.lerp(warmHorizonBoost, gradB, state.horizonB);

        // Anti-solar Earth's shadow wedge + Belt of Venus rose-violet arch
        if (state.antiSolarStrength > 0.001F && antiSolarSide > 0.001F) {
            float shadowMask = (1.0F - smoothstep(0.015F, 0.12F, elevPos)) * antiSolarSide * state.antiSolarStrength;
            float beltRise = smoothstep(0.035F, 0.115F, elevPos);
            float beltFall = 1.0F - smoothstep(0.125F, 0.26F, elevPos);
            float beltMask = beltRise * beltFall * antiSolarSide * state.antiSolarStrength;

            float shadowBlend = clamp01(shadowMask * 0.78F);
            gradR = Mth.lerp(shadowBlend, gradR, state.antiSolarShadowR);
            gradG = Mth.lerp(shadowBlend, gradG, state.antiSolarShadowG);
            gradB = Mth.lerp(shadowBlend, gradB, state.antiSolarShadowB);

            float beltBlend = clamp01(beltMask * 0.62F);
            gradR = Mth.lerp(beltBlend, gradR, state.antiSolarBeltR);
            gradG = Mth.lerp(beltBlend, gradG, state.antiSolarBeltG);
            gradB = Mth.lerp(beltBlend, gradB, state.antiSolarBeltB);
        }

        // Forward-scattering Mie halo behind the sun disk: tight solar glare scales by sun visibility
        // and terrain fog distance weight, while the broad twilight lobe preserves warm atmospheric haze.
        if (state.mieStrength > 0.001F && sunDot > 0.0F) {
            float aligned = Math.min(sunDot, 1.0F);
            float tight = (float) Math.pow(aligned, state.mieTightness);
            float broad = (float) Math.pow(aligned, Math.max(2.5F, state.mieTightness * 0.28F));
            float tightScale = sunGlareMultiplier(state.sunVisibility) * clamp01(tightMieDistanceWeight);
            float mieAdd = (tight * 0.52F * tightScale + broad * 0.24F) * state.mieStrength;
            gradR += state.mieHaloR * mieAdd;
            gradG += state.mieHaloG * mieAdd;
            gradB += state.mieHaloB * mieAdd;
        }

        // Blend atmospheric twilight over continuous base sky gradient in linear light space
        float horizonCoverage = 1.0F - smoothstep(0.05F, 0.72F, elevPos);
        float directionalCoverage = Mth.lerp(horizonCoverage, 0.58F, 0.94F)
                + solarSide * horizonCoverage * 0.06F;
        float alpha = clamp01(state.envelope * directionalCoverage);

        float clampedGradR = clamp01(gradR);
        float clampedGradG = clamp01(gradG);
        float clampedGradB = clamp01(gradB);

        outRgb[0] = mixLinearSrgb(baseAtmoR, clampedGradR, alpha);
        outRgb[1] = mixLinearSrgb(baseAtmoG, clampedGradG, alpha);
        outRgb[2] = mixLinearSrgb(baseAtmoB, clampedGradB, alpha);
    }

    /**
     * Evaluates the directional horizon sky RGB at {@code elev = 0} along horizontal look vector
     * {@code (lookX, lookZ)} so terrain horizon fog matches the sky dome seamlessly at every azimuth.
     */
    public static void computeDirectionalHorizonRgb(
            MutableTwilightState state,
            float baseSkyR,
            float baseSkyG,
            float baseSkyB,
            float lookX,
            float lookZ,
            float[] outRgb
    ) {
        float horizLenSq = lookX * lookX + lookZ * lookZ;
        float lx;
        float lz;
        if (horizLenSq > 1.0E-6F) {
            float inv = (float) (1.0D / Math.sqrt(horizLenSq));
            lx = lookX * inv;
            lz = lookZ * inv;
        } else {
            lx = 0.0F;
            lz = 1.0F;
        }
        evaluateSkyDirectionRgb(state, baseSkyR, baseSkyG, baseSkyB, lx, 0.0F, lz, outRgb);
    }

    /**
     * Computes a subtle warm horizon tint for the vanilla blocky sun sprite as it approaches the horizon
     * (pure white {@code (1, 1, 1)} at midday, gently warming to golden-amber / copper-rose near the horizon).
     */
    public static void computeSunSpriteTintRgb(MutableTwilightState state, float[] outRgb) {
        float lowSun = smoothstep(0.32F, 0.0F, state.sunDirY) * smoothstep(-0.12F, 0.0F, state.sunDirY);
        float strength = clamp01(lowSun * Math.min(state.dramaIntensity, 1.35F) * (1.0F - state.overcastDamping * 0.55F));
        if (strength <= 0.001F) {
            outRgb[0] = 1.0F;
            outRgb[1] = 1.0F;
            outRgb[2] = 1.0F;
            return;
        }
        float warmR = Mth.lerp(state.duskWeight, 1.00F, 1.00F);
        float warmG = Mth.lerp(state.duskWeight, 0.86F, 0.74F);
        float warmB = Mth.lerp(state.duskWeight, 0.68F, 0.48F);
        if (state.bloodMoonIntensity > 0.0F) {
            float b = state.bloodMoonIntensity * 0.75F;
            warmG = Mth.lerp(b, warmG, 0.36F);
            warmB = Mth.lerp(b, warmB, 0.24F);
        }
        outRgb[0] = clamp01(Mth.lerp(strength, 1.0F, warmR));
        outRgb[1] = clamp01(Mth.lerp(strength, 1.0F, warmG));
        outRgb[2] = clamp01(Mth.lerp(strength, 1.0F, warmB));
    }

    /**
     * Computes star washout strength in {@code [0, 1]} for {@code celestial_stars.vsh} so low stars
     * directly inside the bright solar twilight glow wash out naturally while zenith stars emerge cleanly.
     */
    public static float computeStarTwilightSuppression(MutableTwilightState state) {
        if (!state.isActive()) {
            return 0.0F;
        }
        float glow = Math.max(state.solarGlow, state.afterglowWeight * 0.75F);
        return clamp01(glow * state.envelope * (1.0F - state.overcastDamping * 0.35F));
    }

    /**
     * Computes the subtle golden-hour lightmap tint strength in {@code [0, 1]} (zero at noon, night,
     * heavy rain, or full Blood Moon).
     */
    public static float computeGoldenHourLightStrength(MutableTwilightState state) {
        if (!state.isActive()) {
            return 0.0F;
        }
        float phase = clamp01(state.goldenHourWeight * 0.90F + state.horizonCrossingWeight * 0.65F);
        float weatherClear = 1.0F - state.overcastDamping * 0.72F;
        float nonBlood = 1.0F - state.bloodMoonIntensity * 0.85F;
        float dramaScale = Math.min(state.dramaIntensity, 1.4F);
        return clamp01(phase * weatherClear * nonBlood * dramaScale);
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

    private static void modulateColor(
            float r,
            float g,
            float b,
            float satBoost,
            float desat,
            float dim,
            float[] out
    ) {
        float lum = 0.299F * r + 0.587F * g + 0.114F * b;
        float sr = lum + (r - lum) * satBoost;
        float sg = lum + (g - lum) * satBoost;
        float sb = lum + (b - lum) * satBoost;

        float lum2 = 0.299F * sr + 0.587F * sg + 0.114F * sb;
        // Overcast mood leans slightly cool slate-gray rather than flat neutral gray
        float overcastR = lum2 * 0.94F;
        float overcastG = lum2 * 0.97F;
        float overcastB = lum2 * 1.05F;

        out[0] = clamp01(Mth.lerp(desat, sr, overcastR) * dim);
        out[1] = clamp01(Mth.lerp(desat, sg, overcastG) * dim);
        out[2] = clamp01(Mth.lerp(desat, sb, overcastB) * dim);
    }

    private static float invLength(float x, float y, float z) {
        double lenSq = (double) x * x + (double) y * y + (double) z * z;
        return lenSq > 1.0E-12D ? (float) (1.0D / Math.sqrt(lenSq)) : 0.0F;
    }

    public static float smoothstep(float edge0, float edge1, float x) {
        float denom = edge1 - edge0;
        if (Math.abs(denom) < 1.0E-6F) {
            return x >= edge1 ? 1.0F : 0.0F;
        }
        float t = clamp01((x - edge0) / denom);
        return t * t * (3.0F - 2.0F * t);
    }

    private static float clamp01(float value) {
        if (!Float.isFinite(value) || value <= 0.0F) {
            return 0.0F;
        }
        return Math.min(1.0F, value);
    }
}
