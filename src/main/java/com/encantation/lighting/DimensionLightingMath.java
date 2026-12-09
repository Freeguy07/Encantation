package com.encantation.lighting;

import org.joml.Vector3f;

/**
 * Pure lightmap &amp; fog color math for Encantation's dimension lighting overhaul:
 * <ul>
 *     <li>Pitch-black Overworld cave ambient floor (with safe Night Vision preservation)</li>
 *     <li>Darker, deep maroon-tinted Nether lighting</li>
 *     <li>Pitch-black End base lighting with lavender End flash illumination</li>
 * </ul>
 */
public final class DimensionLightingMath {
    public static final float VANILLA_AMBIENT_FLOOR = 0.04F;

    /**
     * Overworld cave and New Moon lightmap ambient floor: resolves to {@code ~0.010} post-gamma
     * luminance ({@code ~#030303} at {@code gamma=0.25}), keeping unlit caves nearly pitch black.
     */
    public static final float CAVE_AMBIENT_FLOOR = 0.005F;

    /** Subtle minimum lightmap ambient floor for the Nether and The End (25% of vanilla's 0.04F). */
    public static final float DIM_DIMENSION_AMBIENT_FLOOR = 0.01F;

    // Deep maroon Nether ambient floor in pre-gamma linear space (~#1F080B post-gamma at gamma=0.25, floor=0.01)
    public static final float NETHER_MAROON_AMBIENT_R = 0.070F;
    public static final float NETHER_MAROON_AMBIENT_G = 0.014F;
    public static final float NETHER_MAROON_AMBIENT_B = 0.022F;

    // Base End ambient color in pre-gamma linear space (resolves to #34244F post-gamma at gamma=0.25, floor=0.01)
    public static final float END_PURPLE_AMBIENT_R = 0.120F;
    public static final float END_PURPLE_AMBIENT_G = 0.076F;
    public static final float END_PURPLE_AMBIENT_B = 0.201F;

    // Dark #34244F-hued End idle void fog scales when dark End lighting is enabled
    public static final float END_IDLE_FOG_SCALE_R = 0.38F;
    public static final float END_IDLE_FOG_SCALE_G = 0.33F;
    public static final float END_IDLE_FOG_SCALE_B = 0.58F;

    private DimensionLightingMath() {
    }

    /**
     * Vanilla zero-ambient light curve {@code f / (4 - 3f)} for light levels {@code 0..15}.
     */
    public static float zeroAmbientBrightness(int lightLevel) {
        int clamped = Math.max(0, Math.min(15, lightLevel));
        float f = clamped / 15.0F;
        return f / (4.0F - 3.0F * f);
    }

    /**
     * Computes vanilla warm block-light RGB without any {@code DimensionType.ambientLight} lift.
     */
    public static void computeZeroAmbientBlockLight(int blockLight, float blockLightScale, Vector3f out) {
        float r = zeroAmbientBrightness(blockLight) * blockLightScale;
        float g = r * ((r * 0.6F + 0.4F) * 0.6F + 0.4F);
        float b = r * (r * r * 0.6F + 0.4F);
        out.set(r, g, b);
    }

    /**
     * Computes the Overworld cave &amp; New Moon lightmap ambient floor: {@code 0.005F} normally
     * (nearly pitch-black caves), scaling smoothly up to {@code 0.04F} under Night Vision /
     * Conduit Power.
     */
    public static float pitchBlackAmbientFloor(float nightVisionScale) {
        return lerp(clamp01(nightVisionScale), CAVE_AMBIENT_FLOOR, VANILLA_AMBIENT_FLOOR);
    }

    /**
     * Computes the lightmap ambient floor for the Nether and The End: {@code 0.01F} normally,
     * scaling smoothly up to {@code 0.04F} under Night Vision / Conduit Power.
     */
    public static float dimDimensionAmbientFloor(float nightVisionScale) {
        return lerp(clamp01(nightVisionScale), DIM_DIMENSION_AMBIENT_FLOOR, VANILLA_AMBIENT_FLOOR);
    }

    /**
     * Populates {@code out} with darker, deep maroon-tinted Nether lighting for the given
     * {@code blockLight} level ({@code 0..15}), replacing vanilla's bright {@code 0.1F} beige
     * ambient and stray blue sky contribution.
     */
    public static void applyNetherMaroonLighting(
            Vector3f out,
            int blockLight,
            float blockLightScale,
            float darkenWorldAmount,
            float nightVisionScale
    ) {
        computeZeroAmbientBlockLight(blockLight, blockLightScale, out);

        float lightRatio = Math.max(0, Math.min(15, blockLight)) / 15.0F;
        float nv = clamp01(nightVisionScale);

        // Rich maroon color balance in dim/mid areas that relaxes gracefully near bright light sources
        float tintR = lerp(lightRatio, 0.96F, 1.00F);
        float tintG = lerp(lightRatio, 0.48F, 0.80F);
        float tintB = lerp(lightRatio, 0.56F, 0.84F);

        if (nv > 0.0F) {
            float relax = nv * 0.75F;
            tintR = lerp(relax, tintR, 1.0F);
            tintG = lerp(relax, tintG, 1.0F);
            tintB = lerp(relax, tintB, 1.0F);
        }
        out.mul(tintR, tintG, tintB);

        // Deep maroon ambient gloom at zero light, blended toward neutral under Night Vision
        float ambR = lerp(nv, NETHER_MAROON_AMBIENT_R, VANILLA_AMBIENT_FLOOR);
        float ambG = lerp(nv, NETHER_MAROON_AMBIENT_G, VANILLA_AMBIENT_FLOOR);
        float ambB = lerp(nv, NETHER_MAROON_AMBIENT_B, VANILLA_AMBIENT_FLOOR);
        out.add(ambR, ambG, ambB);

        applyDarkenWorldAmount(out, darkenWorldAmount);
        clampColor(out);
    }

    /**
     * Populates {@code out} with End lighting: darker, deep purple-tinted gloom matching the
     * Nether's brightness profile when {@code darkEndLighting} is {@code true} (with bright
     * torches/emissives vivid and safe Night Vision support), plus bright {@code #E580FF}
     * lavender illumination during active End flashes.
     */
    public static void applyEndLighting(
            Vector3f out,
            int blockLight,
            float blockLightScale,
            float darkenWorldAmount,
            float nightVisionScale,
            boolean darkEndLighting,
            float flashWorldIntensity
    ) {
        if (darkEndLighting) {
            computeZeroAmbientBlockLight(blockLight, blockLightScale, out);

            float lightRatio = Math.max(0, Math.min(15, blockLight)) / 15.0F;
            float nv = clamp01(nightVisionScale);

            // Subtle purple atmospheric balance in dim/mid light that relaxes near bright sources
            float tintR = lerp(lightRatio, 0.82F, 0.96F);
            float tintG = lerp(lightRatio, 0.62F, 0.90F);
            float tintB = lerp(lightRatio, 0.96F, 1.00F);

            if (nv > 0.0F) {
                float relax = nv * 0.75F;
                tintR = lerp(relax, tintR, 1.0F);
                tintG = lerp(relax, tintG, 1.0F);
                tintB = lerp(relax, tintB, 1.0F);
            }
            out.mul(tintR, tintG, tintB);

            // Deep cosmic purple ambient gloom at zero light, blended toward neutral under Night Vision
            float ambR = lerp(nv, END_PURPLE_AMBIENT_R, VANILLA_AMBIENT_FLOOR);
            float ambG = lerp(nv, END_PURPLE_AMBIENT_G, VANILLA_AMBIENT_FLOOR);
            float ambB = lerp(nv, END_PURPLE_AMBIENT_B, VANILLA_AMBIENT_FLOOR);
            out.add(ambR, ambG, ambB);

            applyDarkenWorldAmount(out, darkenWorldAmount);
        }

        if (flashWorldIntensity > 0.0F) {
            EndFlashMath.applyLavenderFlashLighting(out, flashWorldIntensity);
        }

        clampColor(out);
    }

    /**
     * Adjusts End void fog RGB into {@code outRgb} so End islands fade into a deep purple-dark
     * void when idle and softly illuminate with {@code #E580FF} lavender during End flashes.
     */
    public static void applyEndFogColor(
            float r,
            float g,
            float b,
            boolean darkEndLighting,
            float flashWorldIntensity,
            float nightVisionScale,
            float[] outRgb
    ) {
        float cr = r;
        float cg = g;
        float cb = b;
        if (darkEndLighting) {
            float nv = clamp01(nightVisionScale);
            cr *= lerp(nv, END_IDLE_FOG_SCALE_R, 1.0F);
            cg *= lerp(nv, END_IDLE_FOG_SCALE_G, 1.0F);
            cb *= lerp(nv, END_IDLE_FOG_SCALE_B, 1.0F);
        }
        float flash = clamp01(flashWorldIntensity);
        if (flash > 0.0F) {
            cr = clamp01(cr + 0.100F * flash);
            cg = clamp01(cg + 0.055F * flash);
            cb = clamp01(cb + 0.115F * flash);
        }
        outRgb[0] = clamp01(cr);
        outRgb[1] = clamp01(cg);
        outRgb[2] = clamp01(cb);
    }

    /**
     * Applies a restrained, luminance-preserving warm-amber (dusk) / warm-peach (dawn) tint bias
     * to Overworld sky light during low-sun golden hour without raising ambient brightness or
     * affecting caves ({@code skyLight == 0}).
     */
    public static void applyGoldenHourSkyLightTint(
            Vector3f skyLightColor,
            float goldenHourStrength,
            float duskWeight
    ) {
        float s = clamp01(goldenHourStrength);
        if (s <= 0.0F) {
            return;
        }
        float origR = Math.max(0.0F, skyLightColor.x);
        float origG = Math.max(0.0F, skyLightColor.y);
        float origB = Math.max(0.0F, skyLightColor.z);
        float origLum = 0.299F * origR + 0.587F * origG + 0.114F * origB;
        if (origLum <= 1.0E-6F) {
            return;
        }

        float dusk = clamp01(duskWeight);
        float rMul = 1.0F + lerp(dusk, 0.10F, 0.14F) * s;
        float gMul = 1.0F + lerp(dusk, 0.02F, 0.01F) * s;
        float bMul = 1.0F - lerp(dusk, 0.11F, 0.16F) * s;

        float tr = origR * rMul;
        float tg = origG * gMul;
        float tb = origB * bMul;
        float newLum = 0.299F * tr + 0.587F * tg + 0.114F * tb;
        if (newLum > 1.0E-6F) {
            float norm = origLum / newLum;
            tr *= norm;
            tg *= norm;
            tb *= norm;
        }
        skyLightColor.set(tr, tg, tb);
    }

    private static void applyDarkenWorldAmount(Vector3f color, float darkenWorldAmount) {
        float d = clamp01(darkenWorldAmount);
        if (d > 0.0F) {
            color.set(
                    lerp(d, color.x, color.x * 0.7F),
                    lerp(d, color.y, color.y * 0.6F),
                    lerp(d, color.z, color.z * 0.6F)
            );
        }
    }

    private static void clampColor(Vector3f color) {
        color.set(clamp01(color.x), clamp01(color.y), clamp01(color.z));
    }

    private static float lerp(float t, float a, float b) {
        return a + t * (b - a);
    }

    private static float clamp01(float value) {
        if (!Float.isFinite(value) || value <= 0.0F) {
            return 0.0F;
        }
        return Math.min(1.0F, value);
    }
}
