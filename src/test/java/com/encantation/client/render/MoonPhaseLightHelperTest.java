package com.encantation.client.render;

import com.encantation.bloodmoon.BloodMoonHelper;
import com.encantation.config.EncantationConfig;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MoonPhaseLightHelperTest {
    @Test
    void moonIlluminationMatchesLunarCycleSymmetricallyWithSmoothSteps() {
        assertEquals(0.500F, MoonPhaseLightHelper.moonIllumination(0), 1.0E-6F); // Full Moon
        assertEquals(0.375F, MoonPhaseLightHelper.moonIllumination(1), 1.0E-6F); // Waning Gibbous
        assertEquals(0.250F, MoonPhaseLightHelper.moonIllumination(2), 1.0E-6F); // Last Quarter
        assertEquals(0.125F, MoonPhaseLightHelper.moonIllumination(3), 1.0E-6F); // Waning Crescent
        assertEquals(0.000F, MoonPhaseLightHelper.moonIllumination(4), 1.0E-6F); // New Moon
        assertEquals(0.125F, MoonPhaseLightHelper.moonIllumination(5), 1.0E-6F); // Waxing Crescent
        assertEquals(0.250F, MoonPhaseLightHelper.moonIllumination(6), 1.0E-6F); // First Quarter
        assertEquals(0.375F, MoonPhaseLightHelper.moonIllumination(7), 1.0E-6F); // Waxing Gibbous

        for (int phase = 0; phase < 4; phase++) {
            float delta = MoonPhaseLightHelper.moonIllumination(phase) - MoonPhaseLightHelper.moonIllumination(phase + 1);
            assertEquals(0.125F, delta, 1.0E-6F);
        }
    }

    @Test
    void fullMoonIsHalfBrightnessAndNewMoonIsZeroSkyLightAtMidnight() {
        long midnight = 18000L;
        assertEquals(0.500F, MoonPhaseLightHelper.effectiveNightScale(0, midnight, 0.0F, 0.0F), 1.0E-6F);
        assertEquals(0.375F, MoonPhaseLightHelper.effectiveNightScale(1, midnight, 0.0F, 0.0F), 1.0E-6F);
        assertEquals(0.250F, MoonPhaseLightHelper.effectiveNightScale(2, midnight, 0.0F, 0.0F), 1.0E-6F);
        assertEquals(0.125F, MoonPhaseLightHelper.effectiveNightScale(3, midnight, 0.0F, 0.0F), 1.0E-6F);
        assertEquals(0.000F, MoonPhaseLightHelper.effectiveNightScale(4, midnight, 0.0F, 0.0F), 1.0E-6F);
    }

    @Test
    void daytimeAndDayRolloverRemainAtVanillaBrightness() {
        long day4 = 4L * BloodMoonHelper.TICKS_PER_DAY;
        assertEquals(1.0F, MoonPhaseLightHelper.effectiveNightScale(4, day4 + 0L, 0.0F, 0.0F), 1.0E-6F);
        assertEquals(1.0F, MoonPhaseLightHelper.effectiveNightScale(4, day4 + 6000L, 0.0F, 0.0F), 1.0E-6F);
        assertEquals(1.0F, MoonPhaseLightHelper.effectiveNightScale(4, day4 + 12000L, 0.0F, 0.0F), 1.0E-6F);
        // Reaches 1.0 before day rollover (24000) so moon phase change at dawn never pops.
        assertEquals(1.0F, MoonPhaseLightHelper.effectiveNightScale(4, day4 + 23950L, 0.0F, 0.0F), 1.0E-6F);
        assertEquals(1.0F, MoonPhaseLightHelper.effectiveNightScale(4, day4 + 23999L, 1.0F, 0.0F), 1.0E-6F);
    }

    @Test
    void duskAndDawnTransitionSmoothly() {
        float duskMid = MoonPhaseLightHelper.effectiveNightScale(4, 12750L, 0.0F, 0.0F);
        assertEquals(0.5F, duskMid, 1.0E-5F);

        float dawnMid = MoonPhaseLightHelper.effectiveNightScale(4, 23225L, 0.0F, 0.0F);
        assertEquals(0.5F, dawnMid, 1.0E-5F);
    }

    @Test
    void summonedBloodMoonOverridesDarkPhaseVisibility() {
        assertEquals(1.0F, MoonPhaseLightHelper.effectiveNightScale(4, 18000L, 0.0F, 1.0F), 1.0E-6F);
    }

    @Test
    void nightBlueTintCoolsOverworldNightSkyLightWhilePreservingDaytimeAndBloodMoon() {
        assertEquals(0.0F, MoonPhaseLightHelper.effectiveNightBlueTint(6000L, 0.0F, 0.0F), 1.0E-6F);
        assertEquals(1.0F, MoonPhaseLightHelper.effectiveNightBlueTint(18000L, 0.0F, 0.0F), 1.0E-6F);
        assertEquals(0.5F, MoonPhaseLightHelper.effectiveNightBlueTint(12750L, 0.0F, 0.0F), 1.0E-5F);
        assertEquals(0.0F, MoonPhaseLightHelper.effectiveNightBlueTint(18000L, 0.0F, 1.0F), 1.0E-6F);

        Vector3f skyLight = new Vector3f(0.48F, 0.48F, 1.0F);
        MoonPhaseLightHelper.applyNightBlueTint(skyLight, 1.0F);

        assertEquals(MoonPhaseLightHelper.NIGHT_SKY_LIGHT_R, skyLight.x, 1.0E-6F);
        assertEquals(MoonPhaseLightHelper.NIGHT_SKY_LIGHT_G, skyLight.y, 1.0E-6F);
        assertEquals(MoonPhaseLightHelper.NIGHT_SKY_LIGHT_B, skyLight.z, 1.0E-6F);
        // Desaturated silvery-blue hue (B > G > R) matching the cloud moon highlight proportions
        assertTrue(skyLight.z > skyLight.y && skyLight.y > skyLight.x, "Expected cool silvery-blue hue (B > G > R), got " + skyLight);
        float saturation = (skyLight.z - skyLight.x) / skyLight.z;
        assertTrue(saturation > 0.25F && saturation < 0.45F, "Expected desaturated silvery-blue, got sat=" + saturation);
        assertEquals(GradientCloudMath.MOON_HIGHLIGHT_R / GradientCloudMath.MOON_HIGHLIGHT_B, skyLight.x / skyLight.z, 0.03F);
        assertEquals(GradientCloudMath.MOON_HIGHLIGHT_G / GradientCloudMath.MOON_HIGHLIGHT_B, skyLight.y / skyLight.z, 0.03F);

        // Zero amount leaves daytime / Blood Moon sky light completely unchanged
        Vector3f dayLight = new Vector3f(1.0F, 1.0F, 1.0F);
        MoonPhaseLightHelper.applyNightBlueTint(dayLight, 0.0F);
        assertEquals(1.0F, dayLight.x, 1.0E-6F);
        assertEquals(1.0F, dayLight.y, 1.0E-6F);
        assertEquals(1.0F, dayLight.z, 1.0E-6F);
    }

    @Test
    void ambientFloorPreservesNightVisionSafetyFloor() {
        assertEquals(0.0F, MoonPhaseLightHelper.ambientFloorScale(0.0F, 0.0F), 1.0E-6F);
        assertEquals(1.0F, MoonPhaseLightHelper.ambientFloorScale(0.0F, 1.0F), 1.0E-6F);
        assertEquals(0.5F, MoonPhaseLightHelper.ambientFloorScale(0.25F, 0.5F), 1.0E-6F);
        assertEquals(0.75F, MoonPhaseLightHelper.ambientFloorScale(0.75F, 0.25F), 1.0E-6F);
    }

    @Test
    void configDefaultsToMoonPhaseNightBrightnessEnabled() {
        assertTrue(EncantationConfig.getLocalMoonPhaseNightBrightnessEnabled());
    }

    @Test
    void moonIlluminationWrapsNegativeAndLargePhasesIdenticallyToFloorMod() {
        int[] samples = {Integer.MIN_VALUE, -16, -9, -8, -5, -4, -1, 0, 8, 12, 23, Integer.MAX_VALUE};
        for (int phase : samples) {
            int expectedPhase = Math.floorMod(phase, 8);
            assertEquals(
                    MoonPhaseLightHelper.moonIllumination(expectedPhase),
                    MoonPhaseLightHelper.moonIllumination(phase),
                    0.0F,
                    "Wrapped moon illumination mismatch for phase=" + phase
            );
        }
    }
}
