package com.encantation.stealth;

import com.encantation.config.EncantationConfig;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StealthMathTest {
    private static final double EPS = 1.0E-6D;

    @Test
    void sanitizeAndCosHalfFovClampAndHandleNonFinite() {
        assertEquals(StealthMath.DEFAULT_FOV_DEGREES, StealthMath.sanitizeFovDegrees(Double.NaN), EPS);
        assertEquals(StealthMath.DEFAULT_FOV_DEGREES, StealthMath.sanitizeFovDegrees(Double.POSITIVE_INFINITY), EPS);
        assertEquals(StealthMath.MIN_FOV_DEGREES, StealthMath.sanitizeFovDegrees(5.0D), EPS);
        assertEquals(StealthMath.MAX_FOV_DEGREES, StealthMath.sanitizeFovDegrees(360.0D), EPS);

        assertEquals(0.5D, StealthMath.cosHalfFov(120.0D), EPS);
        assertEquals(0.0D, StealthMath.cosHalfFov(180.0D), EPS);
        assertEquals(Math.cos(Math.toRadians(15.0D)), StealthMath.cosHalfFov(30.0D), EPS);
    }

    @Test
    void cardinalYawDirectionsMatchMinecraftCoordinates() {
        double cosHalf = StealthMath.cosHalfFov(120.0D);

        // Yaw 0 faces +Z (South)
        assertTrue(StealthMath.isWithinFieldOfVision(0.0F, 0.0F, 0.0D, 0.0D, 5.0D, cosHalf));
        assertFalse(StealthMath.isWithinFieldOfVision(0.0F, 0.0F, 0.0D, 0.0D, -5.0D, cosHalf));

        // Yaw 90 faces -X (West)
        assertTrue(StealthMath.isWithinFieldOfVision(90.0F, 0.0F, -5.0D, 0.0D, 0.0D, cosHalf));
        assertFalse(StealthMath.isWithinFieldOfVision(90.0F, 0.0F, 5.0D, 0.0D, 0.0D, cosHalf));

        // Yaw 180 faces -Z (North)
        assertTrue(StealthMath.isWithinFieldOfVision(180.0F, 0.0F, 0.0D, 0.0D, -5.0D, cosHalf));
        assertFalse(StealthMath.isWithinFieldOfVision(180.0F, 0.0F, 0.0D, 0.0D, 5.0D, cosHalf));

        // Yaw -90 faces +X (East)
        assertTrue(StealthMath.isWithinFieldOfVision(-90.0F, 0.0F, 5.0D, 0.0D, 0.0D, cosHalf));
        assertFalse(StealthMath.isWithinFieldOfVision(-90.0F, 0.0F, -5.0D, 0.0D, 0.0D, cosHalf));
    }

    @Test
    void horizontalBoundaryAnglesRespectFovCone() {
        double cosHalf = StealthMath.cosHalfFov(120.0D); // +/-60 degrees around +Z

        // 59 degrees off forward -> visible
        double insideRad = Math.toRadians(59.0D);
        assertTrue(StealthMath.isWithinFieldOfVision(0.0F, 0.0F, Math.sin(insideRad) * 10.0D, 0.0D, Math.cos(insideRad) * 10.0D, cosHalf));
        assertTrue(StealthMath.isWithinFieldOfVision(0.0F, 0.0F, -Math.sin(insideRad) * 10.0D, 0.0D, Math.cos(insideRad) * 10.0D, cosHalf));

        // 61 degrees off forward -> hidden
        double outsideRad = Math.toRadians(61.0D);
        assertFalse(StealthMath.isWithinFieldOfVision(0.0F, 0.0F, Math.sin(outsideRad) * 10.0D, 0.0D, Math.cos(outsideRad) * 10.0D, cosHalf));
        assertFalse(StealthMath.isWithinFieldOfVision(0.0F, 0.0F, -Math.sin(outsideRad) * 10.0D, 0.0D, Math.cos(outsideRad) * 10.0D, cosHalf));

        // Perpendicular flank (90 degrees) -> hidden
        assertFalse(StealthMath.isWithinFieldOfVision(0.0F, 0.0F, 5.0D, 0.0D, 0.0D, cosHalf));
    }

    @Test
    void verticalPitchAndCoincidentPositionsWorkIn3D() {
        double cosHalf = StealthMath.cosHalfFov(120.0D);

        // Looking straight ahead (pitch 0): player directly overhead is outside +/-60° cone
        assertFalse(StealthMath.isWithinFieldOfVision(0.0F, 0.0F, 0.0D, 6.0D, 0.0D, cosHalf));

        // Looking up (pitch -60): player overhead is inside cone, player directly below is hidden
        assertTrue(StealthMath.isWithinFieldOfVision(0.0F, -60.0F, 0.0D, 6.0D, 0.0D, cosHalf));
        assertFalse(StealthMath.isWithinFieldOfVision(0.0F, -60.0F, 0.0D, -6.0D, 0.0D, cosHalf));

        // Looking down (pitch +60): player below is inside cone, player overhead is hidden
        assertTrue(StealthMath.isWithinFieldOfVision(0.0F, 60.0F, 0.0D, -6.0D, 0.0D, cosHalf));
        assertFalse(StealthMath.isWithinFieldOfVision(0.0F, 60.0F, 0.0D, 6.0D, 0.0D, cosHalf));

        // Coincident position is always considered visible
        assertTrue(StealthMath.isWithinFieldOfVision(180.0F, 0.0F, 0.0D, 0.0D, 0.0D, cosHalf));

        // Non-finite inputs fail open (visible) instead of falsely hiding
        assertTrue(StealthMath.isWithinFieldOfVision(Float.NaN, 0.0F, 0.0D, 0.0D, -5.0D, cosHalf));
        assertTrue(StealthMath.isWithinFieldOfVision(0.0F, Float.POSITIVE_INFINITY, 0.0D, 0.0D, -5.0D, cosHalf));
        assertTrue(StealthMath.isWithinFieldOfVision(0.0F, 0.0F, Double.NaN, 0.0D, -5.0D, cosHalf));
        assertTrue(StealthMath.isWithinFieldOfVision(0.0F, 0.0F, 0.0D, 0.0D, -5.0D, Double.NaN));
    }

    @Test
    void clampTargetYPreventsTallAndShortMobCloseRangeBlindZones() {
        double cosHalf = StealthMath.cosHalfFov(120.0D);
        double playerMinY = 64.0D;
        double playerMaxY = playerMinY + 1.5D; // crouching player bounding height

        // Short mob (Silverfish eyeY = +0.13) directly in front sees player's feet with dy = 0
        double silverfishEyeY = playerMinY + 0.13D;
        double silverfishTargetY = StealthMath.clampTargetY(silverfishEyeY, playerMinY, playerMaxY);
        assertEquals(silverfishEyeY, silverfishTargetY, EPS);
        assertTrue(StealthMath.isWithinFieldOfVision(0.0F, 0.0F, 0.0D, silverfishTargetY - silverfishEyeY, 0.5D, cosHalf));

        // Tall mob (Enderman eyeY = +2.55) directly in front clamps to player's top (1.5) instead of eyeY (1.27)
        double endermanEyeY = playerMinY + 2.55D;
        double endermanTargetY = StealthMath.clampTargetY(endermanEyeY, playerMinY, playerMaxY);
        assertEquals(playerMaxY, endermanTargetY, EPS);
        assertTrue(StealthMath.isWithinFieldOfVision(0.0F, 0.0F, 0.0D, endermanTargetY - endermanEyeY, 0.7D, cosHalf));

        // Mob below player clamps to player's feet
        assertEquals(playerMinY, StealthMath.clampTargetY(playerMinY - 3.0D, playerMinY, playerMaxY), EPS);
        // Inverted bounds still clamp cleanly
        assertEquals(playerMaxY, StealthMath.clampTargetY(playerMinY + 5.0D, playerMaxY, playerMinY), EPS);
    }

    @Test
    void noticeSoundPitchIsHighVariedAndClamped() {
        // Adult mob base voice pitch (~0.8 to 1.2) spreads smoothly without clamping at MIN
        float lowAdult = StealthMath.computeNoticeSoundPitch(0.8F, 0.0F);
        float midAdult = StealthMath.computeNoticeSoundPitch(1.0F, 0.5F);
        float highAdult = StealthMath.computeNoticeSoundPitch(1.2F, 1.0F);
        assertEquals(StealthMath.MIN_NOTICE_PITCH, lowAdult, 1.0E-5F);
        assertTrue(midAdult > lowAdult && midAdult < highAdult);
        assertTrue(highAdult < StealthMath.MAX_NOTICE_PITCH);

        // Baby mob base voice pitch (~1.5) stays higher than adult while retaining variation below MAX
        float babyLow = StealthMath.computeNoticeSoundPitch(1.5F, 0.0F);
        float babyMid = StealthMath.computeNoticeSoundPitch(1.5F, 0.5F);
        assertTrue(babyLow > midAdult && babyMid > babyLow && babyMid < StealthMath.MAX_NOTICE_PITCH);
        // Extreme pitch clamps cleanly at OpenAL 2.0F ceiling
        assertEquals(StealthMath.MAX_NOTICE_PITCH, StealthMath.computeNoticeSoundPitch(2.0F, 1.0F), 1.0E-5F);

        // Invalid inputs fall back safely within bounds
        assertEquals(StealthMath.MIN_NOTICE_PITCH, StealthMath.computeNoticeSoundPitch(Float.NaN, Float.NaN), 1.0E-5F);
        assertEquals(StealthMath.MIN_NOTICE_PITCH, StealthMath.computeNoticeSoundPitch(-1.0F, -0.5F), 1.0E-5F);
    }

    @Test
    void noticeSoundVolumeClampsQuietAndLoudMobs() {
        assertEquals(StealthMath.MIN_NOTICE_VOLUME, StealthMath.computeNoticeSoundVolume(0.4F), 1.0E-5F);
        assertEquals(1.0F, StealthMath.computeNoticeSoundVolume(1.0F), 1.0E-5F);
        assertEquals(StealthMath.MAX_NOTICE_VOLUME, StealthMath.computeNoticeSoundVolume(5.0F), 1.0E-5F);
        assertEquals(StealthMath.MIN_NOTICE_VOLUME, StealthMath.computeNoticeSoundVolume(Float.NaN), 1.0E-5F);
        assertEquals(StealthMath.MIN_NOTICE_VOLUME, StealthMath.computeNoticeSoundVolume(-2.0F), 1.0E-5F);
    }

    @Test
    void noticeCooldownAndAvoidChaseResetTrackElapsedTicksSafely() {
        assertTrue(StealthMath.isNoticeCooldownElapsed(Long.MIN_VALUE, 0L));
        assertFalse(StealthMath.isNoticeCooldownElapsed(500L, 500L));
        assertFalse(StealthMath.isNoticeCooldownElapsed(500L, 599L));
        assertTrue(StealthMath.isNoticeCooldownElapsed(500L, 600L));
        assertTrue(StealthMath.isNoticeCooldownElapsed(500L, 1200L));
        // Negative delta (e.g. time set backward) allows recovery instead of locking out forever
        assertTrue(StealthMath.isNoticeCooldownElapsed(500L, 100L));

        assertTrue(StealthMath.isAvoidChaseReset(Long.MIN_VALUE, 0L));
        assertFalse(StealthMath.isAvoidChaseReset(500L, 500L));
        assertFalse(StealthMath.isAvoidChaseReset(500L, 539L));
        assertTrue(StealthMath.isAvoidChaseReset(500L, 540L));
        assertTrue(StealthMath.isAvoidChaseReset(500L, 100L));
    }

    @Test
    void configDefaultsMatchStealthMath() {
        assertTrue(EncantationConfig.ENABLE_CROUCH_STEALTH.getDefault());
        assertEquals(StealthMath.DEFAULT_FOV_DEGREES, EncantationConfig.STEALTH_MOB_FOV_DEGREES.getDefault(), EPS);
        assertTrue(EncantationConfig.ENABLE_STEALTH_NOTICE_SOUND.getDefault());
        assertTrue(EncantationConfig.getLocalCrouchStealthEnabled());
        assertEquals(0.5D, EncantationConfig.getLocalStealthCosHalfFov(), EPS);
        assertTrue(EncantationConfig.getLocalStealthNoticeSoundEnabled());
    }
}
