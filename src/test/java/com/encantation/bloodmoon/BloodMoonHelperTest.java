package com.encantation.bloodmoon;

import com.encantation.config.EncantationConfig;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BloodMoonHelperTest {
    @Test
    void excludesDayZeroEvenThoughItIsFullMoon() {
        assertFalse(BloodMoonHelper.isEligibleDay(0L));
        assertFalse(BloodMoonHelper.shouldStartBloodMoon(0L, 0.0D));
    }

    @Test
    void onlyFullMoonDaysAfterDayZeroAreEligible() {
        for (long day = 1L; day <= 24L; day++) {
            int phase = (int) (day % 8L);
            boolean expectedEligible = (phase == 0);
            assertEquals(expectedEligible, BloodMoonHelper.isEligibleDay(day),
                    "Unexpected eligibility on day " + day + " (phase " + phase + ")");
        }
        assertFalse(BloodMoonHelper.isEligibleDay(4L)); // new moon excluded
        assertTrue(BloodMoonHelper.isEligibleDay(8L));  // first non-day-0 full moon
        assertFalse(BloodMoonHelper.isEligibleDay(12L));
        assertTrue(BloodMoonHelper.isEligibleDay(16L)); // second non-day-0 full moon
    }

    @Test
    void fiftyPercentChanceOnEligibleDays() {
        assertFalse(BloodMoonHelper.shouldStartBloodMoon(4L, 0.0D));
        assertTrue(BloodMoonHelper.shouldStartBloodMoon(8L, 0.0D));
        assertTrue(BloodMoonHelper.shouldStartBloodMoon(8L, 0.4999D));
        assertFalse(BloodMoonHelper.shouldStartBloodMoon(8L, 0.5D));
        assertFalse(BloodMoonHelper.shouldStartBloodMoon(8L, 0.99D));

        assertTrue(BloodMoonHelper.shouldStartBloodMoon(16L, 0.4999D));
        assertFalse(BloodMoonHelper.shouldStartBloodMoon(16L, 0.5D));
        assertFalse(BloodMoonHelper.shouldStartBloodMoon(5L, 0.0D));
    }

    @Test
    void nightActiveWindowMatchesDuskToDawn() {
        long day4 = 4L * BloodMoonHelper.TICKS_PER_DAY;
        assertFalse(BloodMoonHelper.isNightActiveWindow(day4 + 6000L));
        assertFalse(BloodMoonHelper.isNightActiveWindow(day4 + 12499L));
        assertTrue(BloodMoonHelper.isNightActiveWindow(day4 + 12500L));
        assertTrue(BloodMoonHelper.isNightActiveWindow(day4 + 18000L));
        assertTrue(BloodMoonHelper.isNightActiveWindow(day4 + 23499L));
        assertFalse(BloodMoonHelper.isNightActiveWindow(day4 + 23500L));
    }

    @Test
    void nightIntensityFadesSmoothlyAtDuskAndDawn() {
        long day4 = 4L * BloodMoonHelper.TICKS_PER_DAY;
        assertEquals(0.0F, BloodMoonHelper.nightIntensity(day4 + 6000L, 0.0F), 1.0E-6F);
        assertEquals(0.0F, BloodMoonHelper.nightIntensity(day4 + 12000L, 0.0F), 1.0E-6F);
        assertEquals(0.5F, BloodMoonHelper.nightIntensity(day4 + 12600L, 0.0F), 1.0E-5F);
        assertEquals(1.0F, BloodMoonHelper.nightIntensity(day4 + 13200L, 0.0F), 1.0E-6F);
        assertEquals(1.0F, BloodMoonHelper.nightIntensity(day4 + 18000L, 0.5F), 1.0E-6F);
        assertEquals(1.0F, BloodMoonHelper.nightIntensity(day4 + 22800L, 0.0F), 1.0E-6F);
        assertEquals(0.5F, BloodMoonHelper.nightIntensity(day4 + 23400L, 0.0F), 1.0E-5F);
        assertEquals(0.0F, BloodMoonHelper.nightIntensity(day4 + 23999L, 1.0F), 1.0E-5F);
    }

    @Test
    void skyLightTintShiftsMoonlightToRedWithoutChangingZeroIntensity() {
        Vector3f zero = new Vector3f(0.48F, 0.48F, 1.0F);
        BloodMoonHelper.applySkyLightTint(zero, 0.0F);
        assertEquals(0.48F, zero.x, 1.0E-6F);
        assertEquals(0.48F, zero.y, 1.0E-6F);
        assertEquals(1.0F, zero.z, 1.0E-6F);

        Vector3f full = new Vector3f(0.48F, 0.48F, 1.0F);
        BloodMoonHelper.applySkyLightTint(full, 1.0F);
        assertTrue(full.x > full.y * 3.0F, "Red channel should strongly dominate green during Blood Moon");
        assertTrue(full.x > full.z * 3.0F, "Red channel should strongly dominate blue during Blood Moon");
    }

    @Test
    void skyCloudAndMoonTintsShiftCrimsonAtFullIntensity() {
        Vec3 nightSky = new Vec3(0.01D, 0.02D, 0.05D);
        Vec3 tintedSky = BloodMoonHelper.applySkyColorTint(nightSky, 1.0F);
        assertTrue(tintedSky.x > tintedSky.y && tintedSky.x > tintedSky.z);

        Vec3 nightClouds = new Vec3(0.10D, 0.10D, 0.15D);
        Vec3 tintedClouds = BloodMoonHelper.applyCloudColorTint(nightClouds, 1.0F);
        assertTrue(tintedClouds.x > tintedClouds.y && tintedClouds.x > tintedClouds.z);

        assertEquals(1.0F, BloodMoonHelper.moonRed(1.0F), 1.0E-6F);
        assertTrue(BloodMoonHelper.moonGreen(1.0F) < 0.25F);
        assertTrue(BloodMoonHelper.moonBlue(1.0F) < 0.25F);
        assertEquals(1.0F, BloodMoonHelper.moonGreen(0.0F), 1.0E-6F);
    }

    @Test
    void bloodMoonDimsMostStarsAndTintsRemainingStarsRed() {
        // Outside Blood Moon, star brightness and color are completely unchanged
        assertEquals(1.0F, BloodMoonHelper.starVisibilityScale(0.15F, 0.0F), 1.0E-6F);
        assertEquals(1.0F, BloodMoonHelper.starVisibilityScale(0.80F, 0.0F), 1.0E-6F);

        // At full Blood Moon, faint/medium stars are heavily dimmed while bright landmark stars remain visible
        float faintScale = BloodMoonHelper.starVisibilityScale(0.16F, 1.0F);
        float mediumScale = BloodMoonHelper.starVisibilityScale(0.30F, 1.0F);
        float brightScale = BloodMoonHelper.starVisibilityScale(0.60F, 1.0F);
        assertTrue(faintScale <= 0.05F, "Faint stars should be heavily dimmed during Blood Moon, got " + faintScale);
        assertTrue(brightScale > 0.80F, "Brightest landmark stars should remain clearly visible, got " + brightScale);
        assertTrue(faintScale < mediumScale && mediumScale < brightScale);

        // Surviving stars (including blue-white stars) are tinted vivid crimson red
        Vector3f blueStar = new Vector3f(0.70F, 0.82F, 1.00F);
        BloodMoonHelper.applyStarColorTint(blueStar, 1.0F);
        assertTrue(blueStar.x > blueStar.y * 4.0F && blueStar.x > blueStar.z * 4.0F,
                "Surviving blue star should be strongly red-tinted during Blood Moon: " + blueStar);

        Vector3f whiteStar = new Vector3f(1.0F, 1.0F, 1.0F);
        BloodMoonHelper.applyStarColorTint(whiteStar, 0.0F);
        assertEquals(1.0F, whiteStar.x, 1.0E-6F);
        assertEquals(1.0F, whiteStar.y, 1.0E-6F);
        assertEquals(1.0F, whiteStar.z, 1.0E-6F);
    }

    @Test
    void moonScaleTriplesAtFullBloodMoonIntensity() {
        assertEquals(1.0F, BloodMoonHelper.moonScale(0.0F), 1.0E-6F);
        assertEquals(2.0F, BloodMoonHelper.moonScale(0.5F), 1.0E-6F);
        assertEquals(3.0F, BloodMoonHelper.moonScale(1.0F), 1.0E-6F);
    }

    @Test
    void waterColorTintShiftsRedAndPreservesBiomeBrightnessDifferences() {
        int plainsWater = 0x3F76E4;
        int warmOceanWater = 0x43D5EE;
        int swampWater = 0x617B64;

        assertEquals(plainsWater, BloodMoonHelper.applyWaterColorTint(plainsWater, 0.0F));

        int bloodPlains = BloodMoonHelper.applyWaterColorTint(plainsWater, 1.0F);
        int bloodWarm = BloodMoonHelper.applyWaterColorTint(warmOceanWater, 1.0F);
        int bloodSwamp = BloodMoonHelper.applyWaterColorTint(swampWater, 1.0F);

        int plainsR = (bloodPlains >> 16) & 0xFF;
        int plainsG = (bloodPlains >> 8) & 0xFF;
        int plainsB = bloodPlains & 0xFF;
        assertTrue(plainsR > 150 && plainsR > plainsG * 4 && plainsR > plainsB * 4,
                "Blood-tinted plains water should be strongly crimson: 0x" + Integer.toHexString(bloodPlains));

        int warmR = (bloodWarm >> 16) & 0xFF;
        int swampR = (bloodSwamp >> 16) & 0xFF;
        assertTrue(warmR > swampR, "Brighter warm ocean water should stay brighter crimson than swamp water");

        // Preserves alpha channel if caller supplies ARGB.
        int argb = 0xCC3F76E4;
        assertEquals(0xCC000000, BloodMoonHelper.applyWaterColorTint(argb, 1.0F) & 0xFF000000);
    }

    @Test
    void fogColorTintTurnsOverworldNightFogCrimson() {
        Vec3 nightFog = new Vec3(0.045D, 0.055D, 0.095D);
        assertEquals(nightFog, BloodMoonHelper.applyFogColorTint(nightFog, 0.0F));

        Vec3 tinted = BloodMoonHelper.applyFogColorTint(nightFog, 1.0F);
        assertTrue(tinted.x > nightFog.x * 3.0D, "Red channel should rise strongly during Blood Moon: " + tinted);
        assertTrue(tinted.y < nightFog.y, "Green channel should drop during Blood Moon: " + tinted);
        assertTrue(tinted.z < nightFog.z, "Blue channel should drop during Blood Moon: " + tinted);
        assertTrue(tinted.x > tinted.y * 6.0D && tinted.x > tinted.z * 6.0D,
                "Tinted fog should be a pure deep crimson shade without dusty purple lift: " + tinted);
        assertTrue(Math.abs(tinted.z - tinted.y) < 0.005D,
                "Blood Moon fog G and B channels should stay closely matched like blood-tinted sea water: " + tinted);
    }

    @Test
    void waterTintStepQuantizesCleanlyAcrossIntensityRange() {
        assertEquals(0, BloodMoonHelper.quantizeWaterTintStep(0.0F));
        assertEquals(BloodMoonHelper.WATER_TINT_STEPS, BloodMoonHelper.quantizeWaterTintStep(1.0F));
        assertEquals(0.0F, BloodMoonHelper.waterTintFactorForStep(0), 1.0E-6F);
        assertEquals(1.0F, BloodMoonHelper.waterTintFactorForStep(BloodMoonHelper.WATER_TINT_STEPS), 1.0E-6F);
    }

    @Test
    void configDefaultsToBloodMoonEnabled() {
        assertTrue(EncantationConfig.getLocalEnableBloodMoon());
    }

    @Test
    void divisionFreeNightIntensityMatchesDayTimeOverload() {
        long day = 12L;
        long dayStart = day * BloodMoonHelper.TICKS_PER_DAY;
        long[] sampleTods = {0L, 6000L, 12000L, 12300L, 12600L, 13200L, 18000L, 22800L, 23400L, 23999L};
        float[] partials = {0.0F, 0.25F, 0.5F, 0.99F};
        for (long tod : sampleTods) {
            for (float partial : partials) {
                assertEquals(
                        BloodMoonHelper.nightIntensity(dayStart + tod, partial),
                        BloodMoonHelper.nightIntensityForTimeOfDay(tod, partial),
                        1.0E-6F,
                        "Mismatch at tod=" + tod + ", partial=" + partial
                );
            }
        }
    }

    @Test
    void scaledHostileGlobalCapDoublesVanillaCapAndHandlesZeroInputs() {
        // Vanilla MONSTER maxInstancesPerChunk = 70, MAGIC_NUMBER = 289 -> doubled cap = 140 at 289 chunks
        assertEquals(140, BloodMoonHelper.scaledHostileGlobalCap(70, 289));
        assertEquals(280, BloodMoonHelper.scaledHostileGlobalCap(70, 578));
        assertEquals(70, BloodMoonHelper.scaledHostileGlobalCap(70, 145));
        assertEquals(0, BloodMoonHelper.scaledHostileGlobalCap(70, 0));
        assertEquals(0, BloodMoonHelper.scaledHostileGlobalCap(0, 289));
        assertEquals(0, BloodMoonHelper.scaledHostileGlobalCap(-5, 289));
    }

    @Test
    void clientSyncStateFastPathMatchesDayAndRejectsAdjacentDays() {
        try {
            BloodMoonManager.setClientSyncedState(4L, true);
            long day4 = 4L * BloodMoonHelper.TICKS_PER_DAY;

            assertEquals(1.0F, BloodMoonManager.computeClientIntensityForDayTime(day4 + 18000L, 0.5F), 1.0E-6F);
            assertEquals(0.5F, BloodMoonManager.computeClientIntensityForDayTime(day4 + 12600L, 0.0F), 1.0E-5F);
            assertEquals(0.0F, BloodMoonManager.computeClientIntensityForDayTime(day4 - 1L, 0.0F), 1.0E-6F);
            assertEquals(0.0F, BloodMoonManager.computeClientIntensityForDayTime(day4 + BloodMoonHelper.TICKS_PER_DAY, 0.0F), 1.0E-6F);

            BloodMoonManager.setClientSyncedState(4L, false);
            assertEquals(0.0F, BloodMoonManager.computeClientIntensityForDayTime(day4 + 18000L, 0.0F), 1.0E-6F);

            // Null level never triggers a section reload and resets water tint cleanly.
            assertFalse(BloodMoonManager.updateClientWaterTint(null));
            assertEquals(0.0F, BloodMoonManager.getClientWaterTintFactor(null), 1.0E-6F);
        } finally {
            BloodMoonManager.clearClientSyncedState();
        }
    }

    @Test
    void optimizedWaterColorTintStaysWithinValidByteBoundsForExtremeColors() {
        int[] extremeColors = {0x000000, 0xFFFFFF, 0xFF0000, 0x00FF00, 0x0000FF, 0x7F3F76E4};
        float[] intensities = {0.0F, 1.0F / 3.0F, 2.0F / 3.0F, 1.0F};
        for (int rgb : extremeColors) {
            for (float intensity : intensities) {
                int tinted = BloodMoonHelper.applyWaterColorTint(rgb, intensity);
                assertEquals(rgb & 0xFF000000, tinted & 0xFF000000, "Alpha must be preserved");
                int r = (tinted >> 16) & 0xFF;
                int g = (tinted >> 8) & 0xFF;
                int b = tinted & 0xFF;
                assertTrue(r >= 0 && r <= 255 && g >= 0 && g <= 255 && b >= 0 && b <= 255);
            }
        }
    }

    @Test
    void bloodMoonDiscIsSlightlyTranslucentWhileNormalMoonStaysOpaque() {
        assertEquals(1.0F, BloodMoonHelper.moonAlphaScale(0.0F), 1.0E-6F);
        assertEquals(1.0F, BloodMoonHelper.moonAlphaScale(Float.NaN), 1.0E-6F);
        assertEquals(BloodMoonHelper.BLOOD_MOON_MIRAGE_ALPHA, BloodMoonHelper.moonAlphaScale(1.0F), 1.0E-6F);
        assertTrue(BloodMoonHelper.BLOOD_MOON_MIRAGE_ALPHA > 0.55F && BloodMoonHelper.BLOOD_MOON_MIRAGE_ALPHA < 0.85F);
    }
}
