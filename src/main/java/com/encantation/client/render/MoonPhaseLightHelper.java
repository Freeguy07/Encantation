package com.encantation.client.render;

import com.encantation.bloodmoon.BloodMoonHelper;
import com.encantation.bloodmoon.BloodMoonManager;
import com.encantation.config.EncantationConfig;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import org.joml.Vector3f;

import javax.annotation.Nullable;

/**
 * Pure helpers for Overworld moon-phase-dependent night brightness and subtle night lighting desaturation:
 * <ul>
 *     <li>Full moon (phase 0): 0.50</li>
 *     <li>Waning / Waxing gibbous (phases 1, 7): 0.30</li>
 *     <li>Last / First quarter (phases 2, 6): 0.15</li>
 *     <li>Waning / Waxing crescent (phases 3, 5): 0.05</li>
 *     <li>New moon (phase 4): 0.00 (pitch black)</li>
 * </ul>
 */
public final class MoonPhaseLightHelper {
    public static final float DUSK_START_TICK = 12000.0F;
    public static final float DUSK_END_TICK = 13500.0F;
    public static final float DAWN_START_TICK = 22500.0F;
    public static final float DAWN_END_TICK = 23950.0F;

    /** Subtle luminance-preserving desaturation applied to Overworld night sky light (leaves Blood Moon & caves untouched). */
    public static final float NIGHT_LIGHT_DESATURATION = 0.35F;

    private static final float INV_DUSK_DURATION = 1.0F / (DUSK_END_TICK - DUSK_START_TICK);
    private static final float INV_DAWN_DURATION = 1.0F / (DAWN_END_TICK - DAWN_START_TICK);

    private static final float[] MOON_BRIGHTNESS_PER_PHASE = {
            0.50F, 0.30F, 0.15F, 0.05F, 0.00F, 0.05F, 0.15F, 0.30F
    };

    private static volatile boolean configLoaded;
    private static volatile boolean cachedConfigEnabled = true;

    private MoonPhaseLightHelper() {
    }

    public static void reloadConfig() {
        cachedConfigEnabled = EncantationConfig.getLocalMoonPhaseNightBrightnessEnabled();
        configLoaded = true;
    }

    private static boolean isConfigEnabled() {
        if (!configLoaded && EncantationConfig.SPEC.isLoaded()) {
            reloadConfig();
        }
        return cachedConfigEnabled;
    }

    public static float moonIllumination(int moonPhase) {
        return MOON_BRIGHTNESS_PER_PHASE[moonPhase & 7];
    }

    /**
     * Smooth night progression in {@code [0.0, 1.0]} across dusk and dawn, reaching {@code 0.0}
     * before tick {@code 24000} so moon-phase rollover at dawn never causes a brightness jump.
     */
    public static float nightFactor(long dayTime, float partialTick) {
        float tod = (float) BloodMoonHelper.timeOfDay(dayTime) + Mth.clamp(partialTick, 0.0F, 1.0F);
        if (tod <= DUSK_START_TICK || tod >= DAWN_END_TICK) {
            return 0.0F;
        }
        if (tod < DUSK_END_TICK) {
            return smoothstep((tod - DUSK_START_TICK) * INV_DUSK_DURATION);
        }
        if (tod <= DAWN_START_TICK) {
            return 1.0F;
        }
        return smoothstep((DAWN_END_TICK - tod) * INV_DAWN_DURATION);
    }

    /**
     * Computes the night brightness multiplier in {@code [0.0, 1.0]} for sky lighting, ambient floor,
     * horizon fog, and night clouds.
     * <p>
     * Returns {@code 1.0} during daytime, {@code 0.50} at midnight on full moons, {@code 0.00} at
     * midnight on new moons (pitch black), and smoothly scaled values for all intermediate phases.
     * When a Blood Moon is active (e.g., full moon or summoned via {@code /bloodmoon summon}),
     * guarantees full crimson visibility.
     */
    public static float effectiveNightScale(int moonPhase, long dayTime, float partialTick, float bloodMoonIntensity) {
        float night = nightFactor(dayTime, partialTick);
        if (night <= 0.0F) {
            return 1.0F;
        }
        float moon = moonIllumination(moonPhase);
        float target = Math.max(moon, Mth.clamp(bloodMoonIntensity, 0.0F, 1.0F));
        return Mth.lerp(night, 1.0F, target);
    }

    /**
     * Computes how strongly normal night sky light should be desaturated in {@code [0.0, NIGHT_LIGHT_DESATURATION]}.
     * Smoothly ramps across dusk/dawn and fades to {@code 0.0} during a Blood Moon so crimson lighting stays vivid.
     */
    public static float effectiveNightDesaturation(long dayTime, float partialTick, float bloodMoonIntensity) {
        float night = nightFactor(dayTime, partialTick);
        if (night <= 0.0F) {
            return 0.0F;
        }
        float nonBloodMoon = 1.0F - Mth.clamp(bloodMoonIntensity, 0.0F, 1.0F);
        return night * nonBloodMoon * NIGHT_LIGHT_DESATURATION;
    }

    /**
     * Desaturates {@code skyLightColor} in-place toward its Rec. 601 luminance by {@code amount} in {@code [0.0, 1.0]}.
     */
    public static void applyNightDesaturation(Vector3f skyLightColor, float amount) {
        float t = Mth.clamp(amount, 0.0F, 1.0F);
        if (t <= 0.0F) {
            return;
        }
        float luma = 0.299F * skyLightColor.x + 0.587F * skyLightColor.y + 0.114F * skyLightColor.z;
        skyLightColor.set(
                Mth.lerp(t, skyLightColor.x, luma),
                Mth.lerp(t, skyLightColor.y, luma),
                Mth.lerp(t, skyLightColor.z, luma)
        );
    }

    /**
     * Preserves vanilla's {@code 0.04F} lightmap ambient floor while Night Vision / Conduit Power is active
     * so vanilla's {@code 1.0F / maxChannel} Night Vision scaling never divides by zero and works normally
     * even on pitch-black new moons.
     */
    public static float ambientFloorScale(float effectiveNightScale, float nightVisionScale) {
        return Math.max(Mth.clamp(effectiveNightScale, 0.0F, 1.0F), Mth.clamp(nightVisionScale, 0.0F, 1.0F));
    }

    public static float getClientNightScale(@Nullable ClientLevel level, float partialTick) {
        if (!isConfigEnabled()
                || level == null
                || level.dimension() != Level.OVERWORLD) {
            return 1.0F;
        }
        long dayTime = level.getDayTime();
        float night = nightFactor(dayTime, partialTick);
        if (night <= 0.0F) {
            return 1.0F;
        }
        float moon = moonIllumination(level.getMoonPhase());
        float bloodMoonIntensity = BloodMoonManager.getClientIntensity(level, partialTick);
        float target = Math.max(moon, Mth.clamp(bloodMoonIntensity, 0.0F, 1.0F));
        return target >= 1.0F ? 1.0F : Mth.lerp(night, 1.0F, target);
    }

    /**
     * Overload for callers that already computed {@code bloodMoonIntensity} for the current frame.
     */
    public static float getClientNightScale(@Nullable ClientLevel level, float partialTick, float bloodMoonIntensity) {
        if (!isConfigEnabled()
                || level == null
                || level.dimension() != Level.OVERWORLD) {
            return 1.0F;
        }
        long dayTime = level.getDayTime();
        float night = nightFactor(dayTime, partialTick);
        if (night <= 0.0F) {
            return 1.0F;
        }
        float moon = moonIllumination(level.getMoonPhase());
        float target = Math.max(moon, Mth.clamp(bloodMoonIntensity, 0.0F, 1.0F));
        return target >= 1.0F ? 1.0F : Mth.lerp(night, 1.0F, target);
    }

    public static float getClientNightDesaturation(@Nullable ClientLevel level, float partialTick, float bloodMoonIntensity) {
        if (!isConfigEnabled()
                || level == null
                || level.dimension() != Level.OVERWORLD) {
            return 0.0F;
        }
        return effectiveNightDesaturation(level.getDayTime(), partialTick, bloodMoonIntensity);
    }

    private static float smoothstep(float x) {
        float t = Mth.clamp(x, 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }
}
