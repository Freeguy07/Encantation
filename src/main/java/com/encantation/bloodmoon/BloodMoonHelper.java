package com.encantation.bloodmoon;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

public final class BloodMoonHelper {
    public static final long TICKS_PER_DAY = 24000L;
    public static final int MOON_PHASE_COUNT = 8;
    public static final int FULL_MOON_PHASE = 0;
    public static final double BLOOD_MOON_CHANCE = 0.5D;
    public static final int BLOOD_MOON_SPAWN_MULTIPLIER = 2;
    /** Matches {@code NaturalSpawner.MAGIC_NUMBER} ({@code 17 * 17 = 289}). */
    public static final int NATURAL_SPAWNER_MAGIC_NUMBER = 17 * 17;

    /**
     * Night gameplay window during which Blood Moon mob spawns are doubled and sleeping is blocked.
     * Covers the entire Overworld night (vanilla sleep/monster window is ~12542..23460).
     */
    public static final long ACTIVE_START_TICK = 12500L;
    public static final long ACTIVE_END_TICK = 23500L;

    /**
     * Smooth dusk-to-dawn visual fade boundaries (in ticks within the 24,000-tick day).
     */
    public static final float DUSK_START_TICK = 12000.0F;
    public static final float DUSK_END_TICK = 13200.0F;
    public static final float DAWN_START_TICK = 22800.0F;
    public static final float DAWN_END_TICK = 24000.0F;

    // Sky-light tint replacing vanilla's blue night light (0.48, 0.48, 1.0) while preserving night visibility.
    private static final float BLOOD_SKY_LIGHT_R = 1.05F;
    private static final float BLOOD_SKY_LIGHT_G = 0.24F;
    private static final float BLOOD_SKY_LIGHT_B = 0.20F;

    // Deep-crimson night sky target harmonized with Blood Moon fog/water (keeps stars crisp and readable).
    private static final double BLOOD_SKY_R = 0.125D;
    private static final double BLOOD_SKY_G = 0.012D;
    private static final double BLOOD_SKY_B = 0.011D;

    // Deep-crimson mist target matched to Blood Moon ocean surface brightness and hue for a seamless sea horizon.
    private static final double BLOOD_FOG_R = 0.150D;
    private static final double BLOOD_FOG_G = 0.013D;
    private static final double BLOOD_FOG_B = 0.011D;

    public static final float BLOOD_MOON_SIZE_MULTIPLIER = 3.0F;
    public static final int WATER_TINT_STEPS = 3;

    // Moon disc tint during a Blood Moon (red channel stays 1.0F).
    private static final float BLOOD_MOON_G = 0.18F;
    private static final float BLOOD_MOON_B = 0.14F;

    // Slightly translucent Blood Moon disc alpha so it reads as an ethereal mirage rather than a physical body.
    public static final float BLOOD_MOON_MIRAGE_ALPHA = 0.72F;

    // Pre-scaled [0..255] deep-crimson water target offsets tuned to harmonize with Blood Moon horizon fog.
    private static final float WATER_TARGET_BASE_R = 115.0F;
    private static final float WATER_TARGET_BASE_G = 10.0F;
    private static final float WATER_TARGET_BASE_B = 10.0F;

    private BloodMoonHelper() {
    }

    public static long dayIndex(long dayTime) {
        return Math.floorDiv(dayTime, TICKS_PER_DAY);
    }

    public static long timeOfDay(long dayTime) {
        return Math.floorMod(dayTime, TICKS_PER_DAY);
    }

    /**
     * Every full moon (phase 0), excluding day 0, is eligible for a Blood Moon.
     */
    public static boolean isEligibleDay(long day) {
        if (day <= 0L) {
            return false;
        }
        return Math.floorMod(day, MOON_PHASE_COUNT) == FULL_MOON_PHASE;
    }

    public static boolean shouldStartBloodMoon(long day, double randomRoll) {
        return isEligibleDay(day) && randomRoll < BLOOD_MOON_CHANCE;
    }

    public static boolean isNightActiveWindow(long dayTime) {
        long tod = timeOfDay(dayTime);
        return tod >= ACTIVE_START_TICK && tod < ACTIVE_END_TICK;
    }

    /**
     * Computes the doubled global hostile mob cap matching {@code NaturalSpawner.SpawnState.canSpawnForCategory}.
     */
    public static int scaledHostileGlobalCap(int maxInstancesPerChunk, int spawnableChunkCount) {
        if (maxInstancesPerChunk <= 0 || spawnableChunkCount <= 0) {
            return 0;
        }
        return (maxInstancesPerChunk * BLOOD_MOON_SPAWN_MULTIPLIER * spawnableChunkCount)
                / NATURAL_SPAWNER_MAGIC_NUMBER;
    }

    /**
     * Smooth dusk/dawn visual intensity in {@code [0.0, 1.0]} for a Blood Moon day.
     */
    public static float nightIntensity(long dayTime, float partialTick) {
        return nightIntensityForTimeOfDay(timeOfDay(dayTime), partialTick);
    }

    /**
     * Division-free overload when {@code timeOfDay} in {@code [0, TICKS_PER_DAY)} is already known.
     */
    public static float nightIntensityForTimeOfDay(long timeOfDay, float partialTick) {
        float tod = (float) timeOfDay + Mth.clamp(partialTick, 0.0F, 1.0F);
        if (tod <= DUSK_START_TICK || tod >= DAWN_END_TICK) {
            return 0.0F;
        }
        if (tod < DUSK_END_TICK) {
            return smoothstep((tod - DUSK_START_TICK) / (DUSK_END_TICK - DUSK_START_TICK));
        }
        if (tod <= DAWN_START_TICK) {
            return 1.0F;
        }
        return smoothstep((DAWN_END_TICK - tod) / (DAWN_END_TICK - DAWN_START_TICK));
    }

    /**
     * Mutates the Overworld sky-light color vector in-place (used by {@code LightTexture} only for sky light,
     * leaving {@code skyLight == 0} cave lighting completely unaffected).
     */
    public static void applySkyLightTint(Vector3f skyLightColor, float intensity) {
        float t = Mth.clamp(intensity, 0.0F, 1.0F);
        if (t <= 0.0F) {
            return;
        }
        skyLightColor.set(
                Mth.lerp(t, skyLightColor.x, BLOOD_SKY_LIGHT_R),
                Mth.lerp(t, skyLightColor.y, BLOOD_SKY_LIGHT_G),
                Mth.lerp(t, skyLightColor.z, BLOOD_SKY_LIGHT_B)
        );
    }

    /**
     * Applies a subtle crimson tint to Overworld night sky and horizon fog during a Blood Moon.
     */
    public static Vec3 applySkyColorTint(Vec3 baseSkyColor, float intensity) {
        float t = Mth.clamp(intensity, 0.0F, 1.0F);
        if (t <= 0.0F) {
            return baseSkyColor;
        }
        double blend = 0.88D * t;
        double r = Mth.lerp(blend, baseSkyColor.x, Math.max(baseSkyColor.x, BLOOD_SKY_R));
        double g = Mth.lerp(blend, baseSkyColor.y, Math.min(baseSkyColor.y, BLOOD_SKY_G));
        double b = Mth.lerp(blend, baseSkyColor.z, Math.min(baseSkyColor.z, BLOOD_SKY_B));
        return new Vec3(Mth.clamp(r, 0.0D, 1.0D), Mth.clamp(g, 0.0D, 1.0D), Mth.clamp(b, 0.0D, 1.0D));
    }

    /**
     * Applies a fitting dark-crimson tint to Overworld air/terrain fog during a Blood Moon,
     * harmonizing with the crimson night sky and ocean water while preserving dusk/dawn and weather darkening.
     */
    public static Vec3 applyFogColorTint(Vec3 baseFogColor, float intensity) {
        float t = Mth.clamp(intensity, 0.0F, 1.0F);
        if (t <= 0.0F) {
            return baseFogColor;
        }
        double blend = 0.94D * t;
        double r = Mth.lerp(blend, baseFogColor.x, Math.max(baseFogColor.x, BLOOD_FOG_R));
        double g = Mth.lerp(blend, baseFogColor.y, Math.min(baseFogColor.y, BLOOD_FOG_G));
        double b = Mth.lerp(blend, baseFogColor.z, Math.min(baseFogColor.z, BLOOD_FOG_B));
        return new Vec3(Mth.clamp(r, 0.0D, 1.0D), Mth.clamp(g, 0.0D, 1.0D), Mth.clamp(b, 0.0D, 1.0D));
    }

    /**
     * Applies a moody crimson tint to Overworld night clouds during a Blood Moon.
     */
    public static Vec3 applyCloudColorTint(Vec3 baseCloudColor, float intensity) {
        float t = Mth.clamp(intensity, 0.0F, 1.0F);
        if (t <= 0.0F) {
            return baseCloudColor;
        }
        double targetR = Math.min(1.0D, baseCloudColor.x * 1.35D + 0.09D);
        double targetG = baseCloudColor.y * 0.34D;
        double targetB = baseCloudColor.z * 0.30D;
        return new Vec3(
                Mth.clamp(Mth.lerp(t, baseCloudColor.x, targetR), 0.0D, 1.0D),
                Mth.clamp(Mth.lerp(t, baseCloudColor.y, targetG), 0.0D, 1.0D),
                Mth.clamp(Mth.lerp(t, baseCloudColor.z, targetB), 0.0D, 1.0D)
        );
    }

    /**
     * Tints a biome water RGB/ARGB color toward blood-red while preserving per-biome brightness variation.
     */
    public static int applyWaterColorTint(int baseRgb, float intensity) {
        float t = Mth.clamp(intensity, 0.0F, 1.0F);
        if (t <= 0.0F) {
            return baseRgb;
        }
        int r = (baseRgb >> 16) & 0xFF;
        int g = (baseRgb >> 8) & 0xFF;
        int b = baseRgb & 0xFF;

        // Directly operate in [0..255] space: target channels are strictly bounded inside [10.0, 229.75],
        // so lerped channels never overflow [0, 255] and need zero per-channel clamps or divisions.
        float lum = 0.299F * r + 0.587F * g + 0.114F * b;
        float targetR = WATER_TARGET_BASE_R + lum * 0.45F;
        float targetG = WATER_TARGET_BASE_G + lum * 0.09F;
        float targetB = WATER_TARGET_BASE_B + lum * 0.09F;

        int outR = (int) (r + t * (targetR - r) + 0.5F);
        int outG = (int) (g + t * (targetG - g) + 0.5F);
        int outB = (int) (b + t * (targetB - b) + 0.5F);
        return (baseRgb & 0xFF000000) | (outR << 16) | (outG << 8) | outB;
    }

    public static int quantizeWaterTintStep(float intensity) {
        return Math.round(Mth.clamp(intensity, 0.0F, 1.0F) * WATER_TINT_STEPS);
    }

    public static float waterTintFactorForStep(int step) {
        return Mth.clamp(step, 0, WATER_TINT_STEPS) / (float) WATER_TINT_STEPS;
    }

    public static float moonScale(float intensity) {
        return Mth.lerp(Mth.clamp(intensity, 0.0F, 1.0F), 1.0F, BLOOD_MOON_SIZE_MULTIPLIER);
    }

    public static float moonRed(float intensity) {
        return 1.0F;
    }

    public static float moonGreen(float intensity) {
        return Mth.lerp(Mth.clamp(intensity, 0.0F, 1.0F), 1.0F, BLOOD_MOON_G);
    }

    public static float moonBlue(float intensity) {
        return Mth.lerp(Mth.clamp(intensity, 0.0F, 1.0F), 1.0F, BLOOD_MOON_B);
    }

    /**
     * Returns the alpha multiplier for the main red Blood Moon disc in {@code [BLOOD_MOON_MIRAGE_ALPHA, 1.0]},
     * making the Blood Moon slightly translucent so it reads as an ethereal mirage rather than a solid body.
     */
    public static float moonAlphaScale(float intensity) {
        if (!Float.isFinite(intensity) || intensity <= 0.0F) {
            return 1.0F;
        }
        return Mth.lerp(Mth.clamp(intensity, 0.0F, 1.0F), 1.0F, BLOOD_MOON_MIRAGE_ALPHA);
    }

    /**
     * CPU mirror of {@code celestial_stars.vsh}'s Blood Moon star dimming curve:
     * heavily suppresses faint and medium stars ({@code baseBrightness <= 0.20 -> 0.04}) while preserving
     * the brightest landmark stars ({@code baseBrightness >= 0.42 -> 0.88}).
     */
    public static float starVisibilityScale(float baseBrightness, float intensity) {
        float t = Mth.clamp(intensity, 0.0F, 1.0F);
        if (t <= 0.0F) {
            return 1.0F;
        }
        float keep = smoothstep((baseBrightness - 0.20F) / (0.42F - 0.20F));
        float bloodDim = Mth.lerp(keep, 0.04F, 0.88F);
        return Mth.lerp(t, 1.0F, bloodDim);
    }

    /**
     * CPU mirror of {@code celestial_stars.vsh}'s Blood Moon star red tint, shifting surviving stars
     * into vivid crimson/blood-red in-place.
     */
    public static void applyStarColorTint(Vector3f starRgb, float intensity) {
        float t = Mth.clamp(intensity, 0.0F, 1.0F);
        if (t <= 0.0F) {
            return;
        }
        float targetR = Math.min(1.0F, starRgb.x * 0.45F + 0.55F);
        float targetG = starRgb.y * 0.22F;
        float targetB = starRgb.z * 0.16F;
        starRgb.set(
                Mth.lerp(t, starRgb.x, targetR),
                Mth.lerp(t, starRgb.y, targetG),
                Mth.lerp(t, starRgb.z, targetB)
        );
    }

    private static float smoothstep(float x) {
        float t = Mth.clamp(x, 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }
}
