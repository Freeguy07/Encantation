package com.encantation.lighting;

import org.joml.Vector3f;

/**
 * Pure math helpers for Minecraft 1.21.9-style End Flashes:
 * smooth cosmic intensity envelope, {@code #E580FF} lavender world illumination,
 * Ender Dragon boss fog &amp; accessibility attenuation, and sky direction vectors.
 */
public final class EndFlashMath {
    /** Exact vanilla 1.21.9+ {@code the_end} flash sky light color ({@code #E580FF}). */
    public static final float LAVENDER_LIGHT_R = 229.0F / 255.0F;
    public static final float LAVENDER_LIGHT_G = 128.0F / 255.0F;
    public static final float LAVENDER_LIGHT_B = 1.000F;
    public static final float MAX_WORLD_LIGHT_STRENGTH = 0.58F;

    /** World light attenuation multiplier when Ender Dragon boss fog is active (one-third brightness). */
    public static final float BOSS_FOG_WORLD_LIGHT_SCALE = 1.0F / 3.0F;

    private static final float RISE_END = 0.20F;
    private static final float PEAK_END = 0.36F;

    private EndFlashMath() {
    }

    /**
     * Computes the normalized flash intensity in {@code [0.0, 1.0]} for the given elapsed ticks.
     * Smoothly eases in, holds briefly at zenith, and lingers gracefully back to darkness
     * without rapid multi-pulse strobing (matching vanilla Minecraft 1.21.9+).
     */
    public static float computeIntensity(long elapsedTicks, int durationTicks) {
        if (durationTicks <= 0 || elapsedTicks < 0L || elapsedTicks >= durationTicks) {
            return 0.0F;
        }
        float u = (float) elapsedTicks / (float) durationTicks;
        if (u < RISE_END) {
            return smoothstep(u / RISE_END);
        }
        if (u <= PEAK_END) {
            return 1.0F;
        }
        float decay = 1.0F - smoothstep((u - PEAK_END) / (1.0F - PEAK_END));
        return clamp01(decay * (0.35F + 0.65F * decay));
    }

    /**
     * Computes the effective world lightmap flash intensity, respecting both vanilla's
     * Hide Lightning/Sky Flashes accessibility option and Ender Dragon boss fog attenuation.
     */
    public static float worldLightIntensity(float rawIntensity, boolean bossFogActive, boolean hideSkyFlashes) {
        if (hideSkyFlashes) {
            return 0.0F;
        }
        float clamped = clamp01(rawIntensity);
        if (clamped <= 0.0F) {
            return 0.0F;
        }
        return bossFogActive ? clamped * BOSS_FOG_WORLD_LIGHT_SCALE : clamped;
    }

    /**
     * Computes the visible sky flash flare intensity. Hidden during Ender Dragon boss fog,
     * but kept visible when Hide Sky Flashes is enabled (matching 1.21.9 behavior).
     */
    public static float skySourceIntensity(float rawIntensity, boolean bossFogActive) {
        if (bossFogActive) {
            return 0.0F;
        }
        return clamp01(rawIntensity);
    }

    /**
     * Adds luminous lavender illumination onto {@code colors} in-place for an active End flash.
     */
    public static void applyLavenderFlashLighting(Vector3f colors, float worldLightIntensity) {
        float t = clamp01(worldLightIntensity);
        if (t <= 0.0F) {
            return;
        }
        float strength = t * MAX_WORLD_LIGHT_STRENGTH;
        colors.add(
                LAVENDER_LIGHT_R * strength,
                LAVENDER_LIGHT_G * strength,
                LAVENDER_LIGHT_B * strength
        );
        colors.set(clamp01(colors.x), clamp01(colors.y), clamp01(colors.z));
    }

    /**
     * Computes the packed ARGB vertex tint for the End skybox cube during a flash.
     * Returns vanilla's {@code 0xFF282828} ({@code -14145496}) when inactive and smoothly
     * lifts toward deep lavender during a flash.
     */
    public static int endSkyboxTintArgb(float skyFlashIntensity) {
        float t = clamp01(skyFlashIntensity);
        int r = Math.round(40.0F + t * 56.0F);
        int g = Math.round(40.0F + t * 28.0F);
        int b = Math.round(40.0F + t * 92.0F);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    /**
     * Combines multiple concurrent flash intensities using bounded screen blending
     * {@code 1 - Π(1 - i_k)}, returning exact {@code i_0} for a single active flash
     * and smoothly saturating toward {@code 1.0} when multiple stars explode together.
     */
    public static float combineFlashIntensities(float[] intensities, int count) {
        if (intensities == null || count <= 0) {
            return 0.0F;
        }
        int limit = Math.min(count, intensities.length);
        float remaining = 1.0F;
        for (int i = 0; i < limit; i++) {
            remaining *= (1.0F - clamp01(intensities[i]));
        }
        return clamp01(1.0F - remaining);
    }

    /**
     * Computes the radial size multiplier for an exploding star's square core during a flash:
     * smoothly swells from {@code 1.0x} up to {@code 4.2x} through peak ignition, then contracts
     * softly as the dying star dissolves.
     */
    public static float starExpansionScale(float progressU, float intensity) {
        float u = clamp01(progressU);
        float clampedIntensity = clamp01(intensity);
        if (clampedIntensity <= 0.0F) {
            return 1.0F;
        }
        if (u <= PEAK_END) {
            float rise = smoothstep(u / PEAK_END);
            return 1.0F + rise * 3.2F;
        }
        float decayU = (u - PEAK_END) / (1.0F - PEAK_END);
        return 4.2F - smoothstep(decayU) * 3.4F;
    }

    /**
     * Computes the alpha opacity of an exploding star's square core in {@code [0.0, 1.0]}.
     * Begins seamlessly near full brightness as the star swells and fades out alongside the
     * additive supernova halo so both disappear together without a lingering core dot.
     */
    public static float starCoreAlpha(float progressU, float intensity) {
        float clampedIntensity = clamp01(intensity);
        if (clampedIntensity <= 0.0F) {
            return 0.0F;
        }
        float u = clamp01(progressU);
        if (u <= PEAK_END) {
            return Math.min(1.0F, 0.75F + 0.25F * clampedIntensity);
        }
        return clamp01(clampedIntensity * (float) Math.sqrt(clampedIntensity));
    }

    /**
     * Computes the alpha opacity of an exploding star's supernova halo in {@code [0.0, 1.0]}.
     */
    public static float haloAlpha(float progressU, float intensity) {
        return clamp01(intensity);
    }

    /**
     * Computes the tangent-plane half-size (on the radius-100 celestial sphere) of the bright
     * supernova halo radiating around the dying star: blooms outward from a tight aura around
     * the swelling star and expands gently as it fades away.
     */
    public static float haloHalfSize(float progressU, float intensity) {
        float clampedIntensity = clamp01(intensity);
        if (clampedIntensity <= 0.0F) {
            return 0.0F;
        }
        float u = clamp01(progressU);
        if (u <= PEAK_END) {
            float bloom = smoothstep(u / PEAK_END);
            return 4.0F + bloom * 36.0F;
        }
        float drift = smoothstep((u - PEAK_END) / (1.0F - PEAK_END));
        return 40.0F + drift * 8.0F;
    }

    /**
     * Computes a dead star's base-dome visibility multiplier in {@code [0.0, 1.0]} after its
     * explosion finishes: stays {@code 0.0} for {@code darkDurationTicks}, then smoothly fades
     * back to {@code 1.0} over {@code fadeInTicks}.
     */
    public static float deadStarReappearVisibility(long elapsedSinceDeath, int darkDurationTicks, int fadeInTicks) {
        if (elapsedSinceDeath < 0L || elapsedSinceDeath < darkDurationTicks) {
            return 0.0F;
        }
        if (fadeInTicks <= 0) {
            return 1.0F;
        }
        long fadeElapsed = elapsedSinceDeath - darkDurationTicks;
        if (fadeElapsed >= fadeInTicks) {
            return 1.0F;
        }
        return smoothstep((float) fadeElapsed / (float) fadeInTicks);
    }

    /**
     * Computes an orthonormal billboard basis {@code (outRight, outUp)} in view space for a halo
     * positioned at {@code (vx, vy, vz)} relative to the player camera at the origin, oriented
     * upright with camera {@code +Y} so the quad always faces the player directly with
     * {@code outRight × outUp = normalize(-v)}.
     */
    public static void buildCameraBillboardAxes(
            float vx,
            float vy,
            float vz,
            Vector3f outRight,
            Vector3f outUp
    ) {
        double lenSq = (double) vx * vx + (double) vy * vy + (double) vz * vz;
        if (lenSq <= 1.0E-12D) {
            outRight.set(1.0F, 0.0F, 0.0F);
            outUp.set(0.0F, 1.0F, 0.0F);
            return;
        }
        float invLen = (float) (1.0D / Math.sqrt(lenSq));
        float tx = -vx * invLen;
        float ty = -vy * invLen;
        float tz = -vz * invLen;

        // Reference camera up (0, 1, 0), falling back to camera forward (0, 0, -1) directly overhead/underfoot
        float rx;
        float ry;
        float rz;
        if (Math.abs(ty) < 0.995F) {
            // (0, 1, 0) x (tx, ty, tz) = (tz, 0, -tx)
            rx = tz;
            ry = 0.0F;
            rz = -tx;
        } else {
            // (0, 0, -1) x (tx, ty, tz) = (ty, -tx, 0)
            rx = ty;
            ry = -tx;
            rz = 0.0F;
        }
        float invRLen = (float) (1.0D / Math.sqrt((double) rx * rx + (double) ry * ry + (double) rz * rz));
        rx *= invRLen;
        ry *= invRLen;
        rz *= invRLen;
        outRight.set(rx, ry, rz);

        // outUp = toCamera x outRight, ensuring outRight x outUp = toCamera
        outUp.set(
                ty * rz - tz * ry,
                tz * rx - tx * rz,
                tx * ry - ty * rx
        );
    }

    /**
     * Computes the unit direction vector pointing toward the flash in the End sky,
     * matching {@code Axis.YP.rotationDegrees(yAngleDeg)} followed by
     * {@code Axis.XP.rotationDegrees(xAngleDeg)} applied to {@code (0, 0, -1)}.
     */
    public static Vector3f directionVector(float xAngleDeg, float yAngleDeg, Vector3f out) {
        double xRad = Math.toRadians(xAngleDeg);
        double yRad = Math.toRadians(yAngleDeg);
        double cosX = Math.cos(xRad);
        float dx = (float) (-cosX * Math.sin(yRad));
        float dy = (float) Math.sin(xRad);
        float dz = (float) (-cosX * Math.cos(yRad));
        return out.set(dx, dy, dz);
    }

    private static float smoothstep(float x) {
        float t = clamp01(x);
        return t * t * (3.0F - 2.0F * t);
    }

    private static float clamp01(float value) {
        if (!Float.isFinite(value) || value <= 0.0F) {
            return 0.0F;
        }
        return Math.min(1.0F, value);
    }
}
