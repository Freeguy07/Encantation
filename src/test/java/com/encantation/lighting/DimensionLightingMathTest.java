package com.encantation.lighting;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DimensionLightingMathTest {
    private static final float EPS = 1.0E-4F;

    @Test
    void caveAndNewMoonAmbientFloorMatchesBaseNetherDarknessAndScalesUnderNightVision() {
        assertEquals(DimensionLightingMath.CAVE_AMBIENT_FLOOR, DimensionLightingMath.pitchBlackAmbientFloor(0.0F), EPS);
        assertEquals(0.035F, DimensionLightingMath.pitchBlackAmbientFloor(0.5F), EPS);
        assertEquals(DimensionLightingMath.VANILLA_AMBIENT_FLOOR, DimensionLightingMath.pitchBlackAmbientFloor(1.0F), EPS);
        assertEquals(DimensionLightingMath.CAVE_AMBIENT_FLOOR, DimensionLightingMath.pitchBlackAmbientFloor(-1.0F), EPS);

        // Verify post-gamma luminance parity with base Nether lighting at gamma=0.25
        float caveOut = simulateLightTextureChannel(0.0F, 0.25F, DimensionLightingMath.CAVE_AMBIENT_FLOOR);
        float netherR = simulatePostAdjustChannel(DimensionLightingMath.NETHER_MAROON_AMBIENT_R, 0.25F, DimensionLightingMath.DIM_DIMENSION_AMBIENT_FLOOR);
        float netherG = simulatePostAdjustChannel(DimensionLightingMath.NETHER_MAROON_AMBIENT_G, 0.25F, DimensionLightingMath.DIM_DIMENSION_AMBIENT_FLOOR);
        float netherB = simulatePostAdjustChannel(DimensionLightingMath.NETHER_MAROON_AMBIENT_B, 0.25F, DimensionLightingMath.DIM_DIMENSION_AMBIENT_FLOOR);
        float netherLuma = 0.299F * netherR + 0.587F * netherG + 0.114F * netherB;
        assertEquals(netherLuma, caveOut, 0.002F);
    }

    @Test
    void netherAndEndAmbientFloorIsOnePercentNormallyAndScalesUnderNightVision() {
        assertEquals(0.01F, DimensionLightingMath.dimDimensionAmbientFloor(0.0F), EPS);
        assertEquals(0.025F, DimensionLightingMath.dimDimensionAmbientFloor(0.5F), EPS);
        assertEquals(DimensionLightingMath.VANILLA_AMBIENT_FLOOR, DimensionLightingMath.dimDimensionAmbientFloor(1.0F), EPS);
        assertEquals(0.01F, DimensionLightingMath.dimDimensionAmbientFloor(-1.0F), EPS);
    }

    @Test
    void netherLightingIsDarkerThanVanillaWithDeepMaroonTint() {
        Vector3f unlit = new Vector3f();
        DimensionLightingMath.applyNetherMaroonLighting(unlit, 0, 1.5F, 0.0F, 0.0F);

        // Deep maroon gloom: non-zero so silhouettes remain faintly visible, much darker than vanilla (0.16, 0.12, 0.09)
        assertTrue(unlit.x > 0.04F && unlit.x < 0.10F, "Expected dark red base, got " + unlit);
        assertTrue(unlit.x > unlit.z && unlit.z > unlit.y, "Expected maroon hue (R > B > G), got " + unlit);
        double luma = 0.299D * unlit.x + 0.587D * unlit.y + 0.114D * unlit.z;
        assertTrue(luma < 0.045D, "Expected much darker linear luminance than vanilla Nether, got " + luma);

        // Bright lava/glowstone/torchlight stays bright and warm while retaining cohesion
        Vector3f bright = new Vector3f();
        DimensionLightingMath.applyNetherMaroonLighting(bright, 15, 1.5F, 0.0F, 0.0F);
        assertEquals(1.0F, bright.x, EPS);
        assertTrue(bright.y > 0.75F && bright.z > 0.75F, "Expected bright light sources to remain vivid, got " + bright);

        // Night Vision neutralizes the maroon ambient floor so visibility isn't pure crimson
        Vector3f nightVision = new Vector3f();
        DimensionLightingMath.applyNetherMaroonLighting(nightVision, 0, 1.5F, 0.0F, 1.0F);
        assertEquals(nightVision.x, nightVision.y, EPS);
        assertEquals(nightVision.y, nightVision.z, EPS);
        assertTrue(nightVision.x > 0.0F);
    }

    @Test
    void endLightingIsDarkPurpleWhenIdleAndBrightLavenderDuringFlashes() {
        Vector3f idle = new Vector3f(0.5F, 0.5F, 0.5F);
        DimensionLightingMath.applyEndLighting(idle, 0, 1.5F, 0.0F, 0.0F, true, 0.0F);
        // Base End ambient color resolves to #34244F (52, 36, 79) after LightTexture's gamma=0.25 + 0.01 floor
        assertEquals(DimensionLightingMath.END_PURPLE_AMBIENT_R, idle.x, EPS);
        assertEquals(DimensionLightingMath.END_PURPLE_AMBIENT_G, idle.y, EPS);
        assertEquals(DimensionLightingMath.END_PURPLE_AMBIENT_B, idle.z, EPS);
        assertEquals(0x34, Math.round(simulateLightTextureChannel(idle.x, 0.25F, 0.01F) * 255.0F));
        assertEquals(0x24, Math.round(simulateLightTextureChannel(idle.y, 0.25F, 0.01F) * 255.0F));
        assertEquals(0x4F, Math.round(simulateLightTextureChannel(idle.z, 0.25F, 0.01F) * 255.0F));

        // Fullbright emissives / torches still shine vividly in dark purple End
        Vector3f fullBright = new Vector3f();
        DimensionLightingMath.applyEndLighting(fullBright, 15, 1.5F, 0.0F, 0.0F, true, 0.0F);
        assertTrue(fullBright.x > 0.95F && fullBright.y > 0.85F && fullBright.z > 0.95F,
                "Expected bright light sources to stay vivid, got " + fullBright);

        // During an End flash, unlit terrain brightens strongly with #E580FF lavender (B > R > G)
        Vector3f flash = new Vector3f();
        DimensionLightingMath.applyEndLighting(flash, 0, 1.5F, 0.0F, 0.0F, true, 1.0F);
        assertTrue(flash.z > flash.x && flash.x > flash.y, "Expected lavender hue (B > R > G), got " + flash);
        assertTrue(flash.z > idle.z + 0.50F && flash.y > 0.30F, "Expected clearly visible lavender flash, got " + flash);

        // Night Vision neutralizes the purple ambient base just like the Nether
        Vector3f nvIdle = new Vector3f();
        DimensionLightingMath.applyEndLighting(nvIdle, 0, 1.5F, 0.0F, 1.0F, true, 0.0F);
        assertEquals(nvIdle.x, nvIdle.y, EPS);
        assertEquals(nvIdle.y, nvIdle.z, EPS);
        assertTrue(nvIdle.x > 0.0F);
    }

    @Test
    void endFogIsDeepPurpleWhenIdleAndGlowsLavenderDuringFlashes() {
        float[] idleOut = new float[3];
        DimensionLightingMath.applyEndFogColor(0.094F, 0.075F, 0.094F, true, 0.0F, 0.0F, idleOut);
        assertTrue(idleOut[2] > idleOut[0] && idleOut[0] > idleOut[1], "Expected dark purple idle End fog");
        assertTrue(idleOut[0] < 0.05F && idleOut[1] < 0.04F && idleOut[2] < 0.07F);

        float[] flashOut = new float[3];
        DimensionLightingMath.applyEndFogColor(0.094F, 0.075F, 0.094F, true, 1.0F, 0.0F, flashOut);
        assertTrue(flashOut[2] > flashOut[0] && flashOut[0] > flashOut[1], "Expected #E580FF lavender End fog during flash");
        assertTrue(flashOut[2] > idleOut[2] + 0.10F && flashOut[2] < 0.22F, "Expected subtle End fog glow that preserves void contrast");
    }

    private static float simulateLightTextureChannel(float linear, float gamma, float ambientFloor) {
        float c1 = linear + ambientFloor * (0.75F - linear);
        float inv = 1.0F - c1;
        float notGamma = 1.0F - inv * inv * inv * inv;
        float c2 = c1 + gamma * (notGamma - c1);
        return c2 + ambientFloor * (0.75F - c2);
    }

    private static float simulatePostAdjustChannel(float linear, float gamma, float ambientFloor) {
        float inv = 1.0F - linear;
        float notGamma = 1.0F - inv * inv * inv * inv;
        float c2 = linear + gamma * (notGamma - linear);
        return c2 + ambientFloor * (0.75F - c2);
    }
}
