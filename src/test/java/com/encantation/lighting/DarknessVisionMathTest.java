package com.encantation.lighting;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DarknessVisionMathTest {
    private static final float EPS = 1.0E-4F;

    @Test
    void evConversionAndRodEngagementCurveMatchSpecBoundaries() {
        assertEquals(0.0F, DarknessVisionMath.luminanceToEv(1.0F), EPS);
        assertEquals(-1.0F, DarknessVisionMath.luminanceToEv(0.5F), EPS);
        assertEquals(DarknessVisionMath.luminanceToEv(DarknessVisionMath.MIN_LUMINANCE),
                DarknessVisionMath.luminanceToEv(0.0F), EPS);
        assertEquals(DarknessVisionMath.luminanceToEv(DarknessVisionMath.MIN_LUMINANCE),
                DarknessVisionMath.luminanceToEv(-5.0F), EPS);

        assertEquals(0.0F, DarknessVisionMath.rodEngagementFromEv(0.0F), EPS);
        assertEquals(0.0F, DarknessVisionMath.rodEngagementFromEv(DarknessVisionMath.DARK_START_EV), EPS);
        assertEquals(1.0F, DarknessVisionMath.rodEngagementFromEv(DarknessVisionMath.DARK_FULL_EV), EPS);
        assertEquals(1.0F, DarknessVisionMath.rodEngagementFromEv(-8.0F), EPS);

        float midEv = (DarknessVisionMath.DARK_START_EV + DarknessVisionMath.DARK_FULL_EV) * 0.5F;
        // Squared rod-cone break curve: midpoint t = 0.5 -> t^2 = 0.25
        assertEquals(0.25F, DarknessVisionMath.rodEngagementFromEv(midEv), EPS);
    }

    @Test
    void eyeAdaptationWaitsOutOnsetDelayThenAdaptsSlowlyInDarknessAndRecoversFastInLight() {
        DarknessVisionMath.AdaptationState state = new DarknessVisionMath.AdaptationState();
        float darkLuma = 0.005F;

        // First 2.9 seconds in darkness: rod-cone onset delay keeps adaptation at photopic 0.0
        for (int i = 0; i < 29; i++) {
            float engagement = DarknessVisionMath.stepAdaptation(state, darkLuma, 0.1F);
            assertEquals(0.0F, engagement, EPS, "Expected onset delay to hold at t=" + ((i + 1) * 0.1F));
        }

        // Continue adapting in darkness past the 3s onset delay: check at +6s (9s total) and +15s (18s total)
        float engagementAfter9s = 0.0F;
        for (int i = 0; i < 61; i++) {
            engagementAfter9s = DarknessVisionMath.stepAdaptation(state, darkLuma, 0.1F);
        }
        float engagementAfter18s = engagementAfter9s;
        for (int i = 0; i < 90; i++) {
            engagementAfter18s = DarknessVisionMath.stepAdaptation(state, darkLuma, 0.1F);
        }

        assertTrue(engagementAfter9s > 0.005F && engagementAfter9s < engagementAfter18s,
                "Expected smooth ramp in darkness: 9s=" + engagementAfter9s + ", 18s=" + engagementAfter18s);
        assertTrue(engagementAfter18s > 0.85F,
                "Expected strong scotopic engagement after 18s in pitch dark, got " + engagementAfter18s);

        // Return to bright torch/daylight: should recover rapidly within ~2 seconds
        float engagementAfterLight = engagementAfter18s;
        for (int i = 0; i < 20; i++) {
            engagementAfterLight = DarknessVisionMath.stepAdaptation(state, 0.8F, 0.1F);
        }
        assertEquals(0.0F, engagementAfterLight, EPS, "Expected rapid light adaptation recovery");
        assertEquals(0.0F, state.getDarkTimerSeconds(), EPS, "Expected dark onset delay timer reset in bright light");
    }

    @Test
    void sceneLuminanceCoversDimensionsFlashesNightVisionAndWardenDarkness() {
        // Overworld sunlit day -> bright, no rod engagement
        float dayLuma = DarknessVisionMath.computeSceneLuminance(
                15.0F, 1.0F, true, 0.0F,
                DimensionLightingMath.CAVE_AMBIENT_FLOOR, 0.0F, 0.0F, 0.0F);
        assertEquals(1.0F, dayLuma, EPS);
        assertEquals(0.0F, DarknessVisionMath.rodEngagementFromEv(DarknessVisionMath.luminanceToEv(dayLuma)), EPS);

        // Overworld unlit cave -> dark, full rod engagement
        float caveLuma = DarknessVisionMath.computeSceneLuminance(
                0.0F, 1.0F, true, 0.0F,
                DimensionLightingMath.CAVE_AMBIENT_FLOOR, 0.0F, 0.0F, 0.0F);
        assertEquals(DimensionLightingMath.CAVE_AMBIENT_FLOOR, caveLuma, EPS);
        assertEquals(1.0F, DarknessVisionMath.rodEngagementFromEv(DarknessVisionMath.luminanceToEv(caveLuma)), EPS);

        // Overworld cave next to a torch (block light 14) -> bright, full color
        float torchCaveLuma = DarknessVisionMath.computeSceneLuminance(
                0.0F, 1.0F, true, 14.0F,
                DimensionLightingMath.CAVE_AMBIENT_FLOOR, 0.0F, 0.0F, 0.0F);
        assertTrue(torchCaveLuma > 0.7F);
        assertEquals(0.0F, DarknessVisionMath.rodEngagementFromEv(DarknessVisionMath.luminanceToEv(torchCaveLuma)), EPS);

        // Night Vision restores photopic luminance in pitch-black caves
        float nvCaveLuma = DarknessVisionMath.computeSceneLuminance(
                0.0F, 1.0F, true, 0.0F,
                DimensionLightingMath.CAVE_AMBIENT_FLOOR, 0.0F, 1.0F, 0.0F);
        assertEquals(DarknessVisionMath.NIGHT_VISION_MIN_LUMA, nvCaveLuma, EPS);
        assertEquals(0.0F, DarknessVisionMath.rodEngagementFromEv(DarknessVisionMath.luminanceToEv(nvCaveLuma)), EPS);

        // Dark maroon Nether unlit vs lava-lit
        float darkNetherAmbient = DarknessVisionMath.resolveDimensionAmbientLuma(
                false, true, false, true, true, true, 0.1F);
        float netherDarkLuma = DarknessVisionMath.computeSceneLuminance(
                0.0F, 0.0F, false, 0.0F, darkNetherAmbient, 0.0F, 0.0F, 0.0F);
        assertEquals(1.0F, DarknessVisionMath.rodEngagementFromEv(DarknessVisionMath.luminanceToEv(netherDarkLuma)), EPS);

        // Dark End unlit vs active End flash
        float darkEndAmbient = DarknessVisionMath.resolveDimensionAmbientLuma(
                false, false, true, true, true, true, 0.0F);
        float endIdleLuma = DarknessVisionMath.computeSceneLuminance(
                0.0F, 0.0F, false, 0.0F, darkEndAmbient, 0.0F, 0.0F, 0.0F);
        float endFlashLuma = DarknessVisionMath.computeSceneLuminance(
                0.0F, 0.0F, false, 0.0F, darkEndAmbient, 1.0F, 0.0F, 0.0F);
        assertEquals(1.0F, DarknessVisionMath.rodEngagementFromEv(DarknessVisionMath.luminanceToEv(endIdleLuma)), EPS);
        assertEquals(0.0F, DarknessVisionMath.rodEngagementFromEv(DarknessVisionMath.luminanceToEv(endFlashLuma)), EPS);

        // Warden Darkness suppresses bright scene luminance downward
        float wardenDarkLuma = DarknessVisionMath.computeSceneLuminance(
                0.0F, 0.0F, false, 12.0F, DimensionLightingMath.CAVE_AMBIENT_FLOOR, 0.0F, 0.0F, 1.0F);
        assertTrue(wardenDarkLuma < 0.10F, "Expected Warden Darkness to lower scene luminance, got " + wardenDarkLuma);
    }

    @Test
    void shaderMathPreservesBrightLightsSuppressesDarkSaturationAndAppliesPurkinjeShift() {
        float[] out = new float[3];

        // Zero suppression is identity
        DarknessVisionMath.applyDarknessVisionCpu(0.12F, 0.04F, 0.02F, 0.0F, out);
        assertEquals(0.12F, out[0], EPS);
        assertEquals(0.04F, out[1], EPS);
        assertEquals(0.02F, out[2], EPS);

        // Pure black stays pure black
        DarknessVisionMath.applyDarknessVisionCpu(0.0F, 0.0F, 0.0F, 1.0F, out);
        assertEquals(0.0F, out[0], EPS);
        assertEquals(0.0F, out[1], EPS);
        assertEquals(0.0F, out[2], EPS);

        // Bright torch / lava pixel stays vivid and untouched
        DarknessVisionMath.applyDarknessVisionCpu(1.0F, 0.72F, 0.25F, 1.0F, out);
        assertEquals(1.0F, out[0], EPS);
        assertEquals(0.72F, out[1], EPS);
        assertEquals(0.25F, out[2], EPS);

        // Neutral dark gray takes on cool Purkinje rod-vision tint (B > G > R)
        float[] darkGrayOut = new float[3];
        DarknessVisionMath.applyDarknessVisionCpu(0.06F, 0.06F, 0.06F, 1.0F, darkGrayOut);
        assertTrue(darkGrayOut[2] > darkGrayOut[1] && darkGrayOut[1] > darkGrayOut[0],
                "Expected cool Purkinje tint (B > G > R) on neutral dark gray");

        // Full combined pipeline (Console default gamma + subtle +0.20 eye-adaptation boost + up to 5% brightness + Purkinje)
        // genuinely brightens faint shadow visibility compared to unadapted darkness while staying cool & dark
        assertEquals(0.0F, DarknessVisionMath.gammaBoostFromSuppression(0.0F), EPS);
        assertEquals(0.10F, DarknessVisionMath.gammaBoostFromSuppression(0.5F), EPS);
        assertEquals(0.20F, DarknessVisionMath.gammaBoostFromSuppression(1.0F), EPS);

        assertEquals(0.0F, DarknessVisionMath.brightnessBoostFromSuppression(0.0F), EPS);
        assertEquals(0.025F, DarknessVisionMath.brightnessBoostFromSuppression(0.5F), EPS);
        assertEquals(0.05F, DarknessVisionMath.brightnessBoostFromSuppression(1.0F), EPS);
        assertEquals(0.05F, DarknessVisionMath.brightnessBoostFromSuppression(2.0F), EPS);

        // Cave shadow headroom: active only in Overworld with Pitch-Black Caves + eye adaptation, scaled out under Night Vision
        assertEquals(1.0F, DarknessVisionMath.computeCaveShadowHeadroom(true, true, true, 0.0F), EPS);
        assertEquals(0.5F, DarknessVisionMath.computeCaveShadowHeadroom(true, true, true, 0.5F), EPS);
        assertEquals(0.0F, DarknessVisionMath.computeCaveShadowHeadroom(true, true, true, 1.0F), EPS);
        assertEquals(0.0F, DarknessVisionMath.computeCaveShadowHeadroom(false, true, true, 0.0F), EPS);
        assertEquals(0.0F, DarknessVisionMath.computeCaveShadowHeadroom(true, false, true, 0.0F), EPS);
        assertEquals(0.0F, DarknessVisionMath.computeCaveShadowHeadroom(true, true, false, 0.0F), EPS);

        // Per-frame 32-bit float vanilla notGamma brightness curve: preserves black/white, identity at 0, monotonic ramp
        assertEquals(0.0F, DarknessVisionMath.applyEyeAdaptedBrightnessChannelCpu(0.0F, 1.0F), EPS);
        assertEquals(1.0F, DarknessVisionMath.applyEyeAdaptedBrightnessChannelCpu(1.0F, 1.0F), EPS);
        assertEquals(0.04F, DarknessVisionMath.applyEyeAdaptedBrightnessChannelCpu(0.04F, 0.0F), EPS);
        float prevLifted = 0.04F;
        for (int step = 1; step <= 10; step++) {
            float lifted = DarknessVisionMath.applyEyeAdaptedBrightnessChannelCpu(0.04F, step / 10.0F);
            assertTrue(lifted > prevLifted, "Expected strictly monotonic brightness lift at step " + step);
            prevLifted = lifted;
        }

        // Cave headroom pipeline: headroom-rendered cave stone (2/255 in 8-bit FB) stays pitch black at s=0
        // and ramps strictly monotonically into faint visible outlines (~7/255) by s=1
        float caveStoneFb = 2.0F / 255.0F;
        float[] headroomOut = new float[3];
        DarknessVisionMath.applyEyeAdaptedBrightnessCpu(caveStoneFb, caveStoneFb, caveStoneFb, 0.0F, 1.0F, headroomOut);
        float unadaptedStoneScreen = (float) Math.pow(headroomOut[0],
                com.encantation.client.render.GammaHelper.computeEffectiveExponent(50, 0.0F)) * 255.0F;
        assertTrue(unadaptedStoneScreen < 1.0F,
                "Expected unadapted cave stone to remain pitch black (<1/255), got " + unadaptedStoneScreen);

        float prevCaveScreen = unadaptedStoneScreen;
        for (int step = 1; step <= 10; step++) {
            float s = step / 10.0F;
            DarknessVisionMath.applyEyeAdaptedBrightnessCpu(caveStoneFb, caveStoneFb, caveStoneFb, s, 1.0F, headroomOut);
            float gammaVal = (float) Math.pow(headroomOut[0],
                    com.encantation.client.render.GammaHelper.computeEffectiveExponent(
                            50, DarknessVisionMath.gammaBoostFromSuppression(s)));
            float[] finalOut = new float[3];
            DarknessVisionMath.applyDarknessVisionCpu(gammaVal, gammaVal, gammaVal, s, finalOut);
            float screenLuma = (0.2126F * finalOut[0] + 0.7152F * finalOut[1] + 0.0722F * finalOut[2]) * 255.0F;
            assertTrue(screenLuma > prevCaveScreen,
                    "Expected strictly monotonic cave brightness ramp at s=" + s + ": " + screenLuma + " <= " + prevCaveScreen);
            prevCaveScreen = screenLuma;
        }
        assertTrue(prevCaveScreen > 2.5F && prevCaveScreen < 12.0F,
                "Expected adapted cave stone to emerge faintly (2.5..12/255), got " + prevCaveScreen);

        // Brighter surfaces (e.g. obsidian near a torch at 9/255) are untouched by cave headroom at s=0
        float torchObsidianFb = 9.0F / 255.0F;
        DarknessVisionMath.applyEyeAdaptedBrightnessCpu(torchObsidianFb, torchObsidianFb, torchObsidianFb, 0.0F, 1.0F, headroomOut);
        assertEquals(torchObsidianFb, headroomOut[0], EPS);

        float rawShadow = 0.04F;
        float unadaptedVal = (float) Math.pow(rawShadow, com.encantation.client.render.GammaHelper.computeEffectiveExponent(50, 0.0F));
        float liftedShadow = DarknessVisionMath.applyEyeAdaptedBrightnessChannelCpu(rawShadow, 1.0F);
        float adaptedGammaVal = (float) Math.pow(liftedShadow, com.encantation.client.render.GammaHelper.computeEffectiveExponent(
                50, DarknessVisionMath.gammaBoostFromSuppression(1.0F)));
        float[] adaptedShadowOut = new float[3];
        DarknessVisionMath.applyDarknessVisionCpu(adaptedGammaVal, adaptedGammaVal, adaptedGammaVal, 1.0F, adaptedShadowOut);
        float adaptedShadowLuma = 0.2126F * adaptedShadowOut[0] + 0.7152F * adaptedShadowOut[1] + 0.0722F * adaptedShadowOut[2];
        assertTrue(adaptedShadowLuma > unadaptedVal,
                "Expected dark-adapted eyes (+5% brightness + +0.20 gamma) to improve faint shadow visibility: adapted="
                        + adaptedShadowLuma + ", unadapted=" + unadaptedVal);

        // Dim saturated red pixel strongly suppresses chroma
        float[] dimRedOut = new float[3];
        DarknessVisionMath.applyDarknessVisionCpu(0.15F, 0.02F, 0.02F, 1.0F, dimRedOut);
        float redSpreadIn = 0.15F - 0.02F;
        float redSpreadOut = Math.max(dimRedOut[0], Math.max(dimRedOut[1], dimRedOut[2]))
                - Math.min(dimRedOut[0], Math.min(dimRedOut[1], dimRedOut[2]));
        assertTrue(redSpreadOut < redSpreadIn * 0.15F,
                "Expected strong chroma suppression on dim red pixel: in=" + redSpreadIn + ", out=" + redSpreadOut);

        // Equal Rec.709 luminance dim blue-green retains higher scotopic brightness than dim red (Purkinje effect)
        // Red (0.20, 0.0, 0.0) has luma = 0.04252; Teal (0.0, 0.042, 0.173) has luma ≈ 0.04253
        float[] pureDimRed = new float[3];
        float[] pureDimTeal = new float[3];
        DarknessVisionMath.applyDarknessVisionCpu(0.20F, 0.0F, 0.0F, 1.0F, pureDimRed);
        DarknessVisionMath.applyDarknessVisionCpu(0.0F, 0.042F, 0.173F, 1.0F, pureDimTeal);
        float redOutLuma = 0.2126F * pureDimRed[0] + 0.7152F * pureDimRed[1] + 0.0722F * pureDimRed[2];
        float tealOutLuma = 0.2126F * pureDimTeal[0] + 0.7152F * pureDimTeal[1] + 0.0722F * pureDimTeal[2];
        assertTrue(tealOutLuma > redOutLuma * 1.3F,
                "Expected Purkinje sensitivity favoring blue-green over red: teal=" + tealOutLuma + ", red=" + redOutLuma);

        assertFalse(DarknessVisionMath.isActive(0.0F));
        assertFalse(DarknessVisionMath.isActive(0.0005F));
        assertTrue(DarknessVisionMath.isActive(0.01F));
    }
}
