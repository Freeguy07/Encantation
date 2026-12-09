package com.encantation.client.render;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TwilightHorizonMathTest {
    private static final float EPS = 1.0E-4F;

    @Test
    void sunDirectionMatchesMinecraftSkyCycle() {
        assertEquals(0.0F, TwilightHorizonMath.sunDirX(0.0F), EPS);
        assertEquals(1.0F, TwilightHorizonMath.sunDirY(0.0F), EPS);

        assertEquals(-1.0F, TwilightHorizonMath.sunDirX(0.25F), EPS);
        assertEquals(0.0F, TwilightHorizonMath.sunDirY(0.25F), EPS);

        assertEquals(0.0F, TwilightHorizonMath.sunDirX(0.50F), EPS);
        assertEquals(-1.0F, TwilightHorizonMath.sunDirY(0.50F), EPS);

        assertEquals(1.0F, TwilightHorizonMath.sunDirX(0.75F), EPS);
        assertEquals(0.0F, TwilightHorizonMath.sunDirY(0.75F), EPS);
    }

    @Test
    void phaseCurvesHaveSmoothGoldenHourCrossingAndNauticalAfterglow() {
        // Noon and midnight are completely inactive
        assertEquals(0.0F, TwilightHorizonMath.twilightEnvelope(1.0F), EPS);
        assertEquals(0.0F, TwilightHorizonMath.twilightEnvelope(0.50F), EPS);
        assertEquals(0.0F, TwilightHorizonMath.twilightEnvelope(-0.35F), EPS);
        assertEquals(0.0F, TwilightHorizonMath.twilightEnvelope(-1.0F), EPS);

        // Golden hour peaks slightly above the horizon (~+8 deg -> sin ≈ 0.14)
        float goldenPeak = TwilightHorizonMath.goldenHourWeight(0.14F);
        float goldenHorizon = TwilightHorizonMath.goldenHourWeight(0.0F);
        float goldenNoon = TwilightHorizonMath.goldenHourWeight(0.50F);
        assertTrue(goldenPeak > 0.85F, "Expected strong golden hour at +8 deg, got " + goldenPeak);
        assertTrue(goldenPeak > goldenHorizon);
        assertEquals(0.0F, goldenNoon, EPS);

        // Horizon crossing peaks at sunDirY == 0
        float crossingPeak = TwilightHorizonMath.horizonCrossingWeight(0.0F);
        assertTrue(crossingPeak > 0.95F, "Expected crossing peak near 1.0, got " + crossingPeak);
        assertTrue(crossingPeak > TwilightHorizonMath.horizonCrossingWeight(0.12F));
        assertTrue(crossingPeak > TwilightHorizonMath.horizonCrossingWeight(-0.08F));

        // Afterglow lingers visibly at -15 deg (sin(-15 deg) ≈ -0.2588) and vanishes by -18.5 deg (-0.317)
        float sinMinus15 = (float) Math.sin(Math.toRadians(-15.0D));
        float afterglowAtMinus15 = TwilightHorizonMath.afterglowWeight(sinMinus15);
        float afterglowPeak = TwilightHorizonMath.afterglowWeight(-0.075F);
        assertTrue(afterglowPeak > 0.85F, "Expected strong civil/nautical afterglow peak, got " + afterglowPeak);
        assertTrue(afterglowAtMinus15 > 0.08F, "Expected afterglow still visible at -15 deg, got " + afterglowAtMinus15);
        assertTrue(TwilightHorizonMath.twilightEnvelope(sinMinus15) > 0.05F);
        assertEquals(0.0F, TwilightHorizonMath.afterglowWeight(-0.32F), EPS);

        // Anti-solar Belt of Venus peaks near horizon crossing / civil twilight and fades before astronomical night
        assertTrue(TwilightHorizonMath.antiSolarWeight(0.0F) > 0.85F);
        assertEquals(0.0F, TwilightHorizonMath.antiSolarWeight(0.30F), EPS);
        assertEquals(0.0F, TwilightHorizonMath.antiSolarWeight(-0.20F), EPS);
    }

    @Test
    void dawnAndDuskPalettesAreDistinctInWarmthAndZenithDepth() {
        TwilightHorizonMath.MutableTwilightState dawn = new TwilightHorizonMath.MutableTwilightState();
        TwilightHorizonMath.MutableTwilightState dusk = new TwilightHorizonMath.MutableTwilightState();

        TwilightHorizonMath.computeInto(0.75F, 0.0F, 0.0F, 0.25D, 0.0F, 1.0D, true, dawn);
        TwilightHorizonMath.computeInto(0.25F, 0.0F, 0.0F, 0.25D, 0.0F, 1.0D, true, dusk);

        assertEquals(0.0F, dawn.duskWeight, EPS);
        assertEquals(1.0F, dusk.duskWeight, EPS);
        assertTrue(dawn.isActive() && dusk.isActive());

        // Dawn horizon is crisper rose-peach/gold (higher G & B); dusk horizon is deeper burnt-amber/copper (much higher R-to-B ratio)
        assertTrue(dawn.horizonG > dusk.horizonG, "Dawn horizon should be lighter peach/gold than dusk");
        assertTrue(dawn.horizonB > dusk.horizonB, "Dawn horizon should carry more rose/peach blue than burnt-amber dusk");
        assertTrue((dusk.horizonR - dusk.horizonB) > (dawn.horizonR - dawn.horizonB),
                "Dusk horizon should lean deeper burnt-amber/crimson than dawn");

        // Dawn zenith is softer lavender (brighter overall); dusk zenith is deeper indigo-violet
        assertTrue(dawn.zenithB > dusk.zenithB && dawn.zenithR > dusk.zenithR,
                "Dawn zenith should be lighter lavender while dusk zenith is deeper indigo-violet");
        assertTrue(dusk.zenithB > dusk.zenithR && dusk.zenithB > dusk.zenithG,
                "Dusk zenith should remain indigo-violet (B dominant)");
    }

    @Test
    void overcastRainAndThunderDesaturateAndDiffuseTwilightGracefully() {
        TwilightHorizonMath.MutableTwilightState clear = new TwilightHorizonMath.MutableTwilightState();
        TwilightHorizonMath.MutableTwilightState stormy = new TwilightHorizonMath.MutableTwilightState();

        TwilightHorizonMath.computeInto(0.25F, 0.0F, 0.0F, 0.15D, 0.0F, 1.0D, true, clear);
        TwilightHorizonMath.computeInto(0.25F, 1.0F, 1.0F, 1.0D, 0.0F, 1.0D, true, stormy);

        assertEquals(0.0F, clear.overcastDamping, EPS);
        assertTrue(stormy.overcastDamping > 0.90F);

        // Stormy sunset has lower chroma, dimmer glow, much weaker anti-solar arch, and wider diffused Mie halo
        float clearChroma = channelSpread(clear.horizonR, clear.horizonG, clear.horizonB);
        float stormyChroma = channelSpread(stormy.horizonR, stormy.horizonG, stormy.horizonB);
        assertTrue(stormyChroma < clearChroma * 0.45F, "Overcast storm should strongly desaturate horizon");
        assertTrue(stormy.mieStrength < clear.mieStrength * 0.45F);
        assertTrue(stormy.mieTightness < clear.mieTightness, "Overcast haze should broaden Mie scattering");
        assertTrue(stormy.antiSolarStrength < clear.antiSolarStrength * 0.25F);
    }

    @Test
    void bloodMoonBiasesTwilightTowardDeepCrimsonRust() {
        TwilightHorizonMath.MutableTwilightState normal = new TwilightHorizonMath.MutableTwilightState();
        TwilightHorizonMath.MutableTwilightState blood = new TwilightHorizonMath.MutableTwilightState();

        TwilightHorizonMath.computeInto(0.25F, 0.0F, 0.0F, 0.25D, 0.0F, 1.0D, true, normal);
        TwilightHorizonMath.computeInto(0.25F, 0.0F, 0.0F, 0.25D, 1.0F, 1.0D, true, blood);

        assertTrue(blood.horizonR > blood.horizonG * 3.0F && blood.horizonR > blood.horizonB * 3.0F,
                "Blood Moon horizon should be deep crimson-rust");
        assertTrue(blood.horizonG < normal.horizonG * 0.50F);
        assertTrue(blood.zenithR > blood.zenithG && blood.zenithR > blood.zenithB,
                "Blood Moon zenith should shift crimson-dark instead of indigo");
    }

    @Test
    void directionalSkyEvaluationShowsWarmSolarGlowCoolAntiSolarAndBeltOfVenus() {
        TwilightHorizonMath.MutableTwilightState dusk = new TwilightHorizonMath.MutableTwilightState();
        TwilightHorizonMath.computeInto(0.25F, 0.0F, 0.0F, 0.20D, 0.0F, 1.0D, true, dusk);

        float[] solarHorizon = new float[3];
        float[] lateralHorizon = new float[3];
        float[] antiShadow = new float[3];
        float[] antiBelt = new float[3];
        float[] zenith = new float[3];

        // At dusk (0.25), sun is at West (-1, 0, 0), anti-solar is East (+1, 0, 0)
        TwilightHorizonMath.evaluateSkyDirectionRgb(dusk, 0.2F, 0.25F, 0.45F, -1.0F, 0.02F, 0.0F, solarHorizon);
        TwilightHorizonMath.evaluateSkyDirectionRgb(dusk, 0.2F, 0.25F, 0.45F, 0.0F, 0.02F, 1.0F, lateralHorizon);
        TwilightHorizonMath.evaluateSkyDirectionRgb(dusk, 0.2F, 0.25F, 0.45F, 1.0F, 0.02F, 0.0F, antiShadow);
        TwilightHorizonMath.evaluateSkyDirectionRgb(dusk, 0.2F, 0.25F, 0.45F, 1.0F, 0.12F, 0.0F, antiBelt);
        TwilightHorizonMath.evaluateSkyDirectionRgb(dusk, 0.2F, 0.25F, 0.45F, 0.0F, 1.0F, 0.0F, zenith);

        // Looking toward the setting sun is markedly warmer and brighter than looking away
        assertTrue(solarHorizon[0] > antiShadow[0] + 0.30F, "Sunward horizon should glow warm amber/crimson");
        assertTrue(solarHorizon[0] > lateralHorizon[0], "Sunward horizon should exceed lateral horizon warmth");

        // Earth's shadow band at low anti-solar elevation is dark steel-blue (B > R)
        assertTrue(antiShadow[2] > antiShadow[0], "Earth's shadow band should be cool steel-blue");

        // Belt of Venus arch sits above Earth's shadow with a rose-violet lift (higher red than shadow)
        assertTrue(antiBelt[0] > antiShadow[0] + 0.05F, "Belt of Venus arch above Earth's shadow should warm with rose-violet");

        // Disabling anti-solar removes Earth's shadow wedge
        TwilightHorizonMath.MutableTwilightState noAnti = new TwilightHorizonMath.MutableTwilightState();
        TwilightHorizonMath.computeInto(0.25F, 0.0F, 0.0F, 0.20D, 0.0F, 1.0D, false, noAnti);
        assertEquals(0.0F, noAnti.antiSolarStrength, EPS);

        // Zenith remains darker deep indigo-violet
        assertTrue(zenith[2] > zenith[0] && zenith[2] > zenith[1]);
        assertTrue(zenith[0] < solarHorizon[0] * 0.40F);
    }

    @Test
    void directionalHorizonHelperMatchesLookAzimuthAndHandlesDegenerateVectors() {
        TwilightHorizonMath.MutableTwilightState dusk = new TwilightHorizonMath.MutableTwilightState();
        TwilightHorizonMath.computeInto(0.25F, 0.0F, 0.0F, 0.20D, 0.0F, 1.0D, true, dusk);

        float[] towardSun = new float[3];
        float[] awayFromSun = new float[3];
        float[] lookingStraightUp = new float[3];

        TwilightHorizonMath.computeDirectionalHorizonRgb(dusk, 0.2F, 0.25F, 0.45F, -1.0F, 0.0F, towardSun);
        TwilightHorizonMath.computeDirectionalHorizonRgb(dusk, 0.2F, 0.25F, 0.45F, 1.0F, 0.0F, awayFromSun);
        TwilightHorizonMath.computeDirectionalHorizonRgb(dusk, 0.2F, 0.25F, 0.45F, 0.0F, 0.0F, lookingStraightUp);

        assertTrue(towardSun[0] > awayFromSun[0] + 0.30F);
        assertTrue(awayFromSun[2] > awayFromSun[0]);
        for (float c : lookingStraightUp) {
            assertTrue(Float.isFinite(c) && c >= 0.0F && c <= 1.0F);
        }
    }

    @Test
    void sunSpriteTintStarSuppressionAndGoldenHourLightStrengthBehaveCleanly() {
        TwilightHorizonMath.MutableTwilightState noon = new TwilightHorizonMath.MutableTwilightState();
        TwilightHorizonMath.MutableTwilightState goldenDusk = new TwilightHorizonMath.MutableTwilightState();
        TwilightHorizonMath.MutableTwilightState bloodDusk = new TwilightHorizonMath.MutableTwilightState();
        TwilightHorizonMath.MutableTwilightState midnight = new TwilightHorizonMath.MutableTwilightState();

        TwilightHorizonMath.computeInto(0.0F, 0.0F, 0.0F, 0.25D, 0.0F, 1.0D, true, noon);
        TwilightHorizonMath.computeInto(0.23F, 0.0F, 0.0F, 0.25D, 0.0F, 1.0D, true, goldenDusk);
        TwilightHorizonMath.computeInto(0.23F, 0.0F, 0.0F, 0.25D, 1.0F, 1.0D, true, bloodDusk);
        TwilightHorizonMath.computeInto(0.50F, 0.0F, 0.0F, 0.25D, 0.0F, 1.0D, true, midnight);

        float[] noonTint = new float[3];
        float[] duskTint = new float[3];
        TwilightHorizonMath.computeSunSpriteTintRgb(noon, noonTint);
        TwilightHorizonMath.computeSunSpriteTintRgb(goldenDusk, duskTint);
        assertEquals(1.0F, noonTint[0], EPS);
        assertEquals(1.0F, noonTint[1], EPS);
        assertEquals(1.0F, noonTint[2], EPS);
        assertTrue(duskTint[0] >= duskTint[1] && duskTint[1] > duskTint[2], "Low sun sprite should warm gently");

        assertEquals(0.0F, TwilightHorizonMath.computeStarTwilightSuppression(noon), EPS);
        assertEquals(0.0F, TwilightHorizonMath.computeStarTwilightSuppression(midnight), EPS);
        assertTrue(TwilightHorizonMath.computeStarTwilightSuppression(goldenDusk) > 0.50F);

        assertEquals(0.0F, TwilightHorizonMath.computeGoldenHourLightStrength(noon), EPS);
        assertEquals(0.0F, TwilightHorizonMath.computeGoldenHourLightStrength(midnight), EPS);
        float normalGolden = TwilightHorizonMath.computeGoldenHourLightStrength(goldenDusk);
        float bloodGolden = TwilightHorizonMath.computeGoldenHourLightStrength(bloodDusk);
        assertTrue(normalGolden > 0.55F, "Expected active golden-hour light strength near dusk, got " + normalGolden);
        assertTrue(bloodGolden < normalGolden * 0.25F, "Blood Moon should suppress golden-hour amber tint");
    }

    @Test
    void intensityZeroAndNonFiniteInputsAreHandledSafely() {
        TwilightHorizonMath.MutableTwilightState off = new TwilightHorizonMath.MutableTwilightState();
        TwilightHorizonMath.computeInto(0.25F, 0.0F, 0.0F, 0.25D, 0.0F, 0.0D, true, off);
        assertFalse(off.isActive());
        assertEquals(0.0F, off.envelope, EPS);

        TwilightHorizonMath.MutableTwilightState nanState = new TwilightHorizonMath.MutableTwilightState();
        TwilightHorizonMath.computeInto(Float.NaN, Float.NaN, Float.POSITIVE_INFINITY, Double.NaN, Float.NaN, Double.NaN, true, nanState);
        assertTrue(Float.isFinite(nanState.envelope));
        assertTrue(Float.isFinite(nanState.horizonR));
        assertTrue(Float.isFinite(nanState.mieTightness));
    }

    @Test
    void belowHorizonHoldsExactHorizonColorWithoutDropOff() {
        TwilightHorizonMath.MutableTwilightState dusk = new TwilightHorizonMath.MutableTwilightState();
        TwilightHorizonMath.computeInto(0.25F, 0.0F, 0.0F, 0.20D, 0.0F, 1.0D, true, dusk);

        float baseR = 0.22F, baseG = 0.28F, baseB = 0.44F;
        float[] atHorizon = new float[3];
        float[] below = new float[3];

        for (float[] az : new float[][]{{-1.0F, 0.0F}, {0.0F, 1.0F}, {1.0F, 0.0F}}) {
            TwilightHorizonMath.evaluateSkyDirectionRgb(dusk, baseR, baseG, baseB, az[0], 0.0F, az[1], atHorizon);
            for (float negY : new float[]{-0.02F, -0.08F, -0.25F, -0.60F}) {
                TwilightHorizonMath.evaluateSkyDirectionRgb(dusk, baseR, baseG, baseB, az[0], negY, az[1], below);
                assertEquals(atHorizon[0], below[0], EPS, "Below-horizon R drifted at y=" + negY);
                assertEquals(atHorizon[1], below[1], EPS, "Below-horizon G drifted at y=" + negY);
                assertEquals(atHorizon[2], below[2], EPS, "Below-horizon B drifted at y=" + negY);
            }
        }

        // Exact nadir is finite and azimuth-neutral
        float[] nadir = new float[3];
        TwilightHorizonMath.evaluateSkyDirectionRgb(dusk, baseR, baseG, baseB, 0.0F, -1.0F, 0.0F, nadir);
        for (float c : nadir) {
            assertTrue(Float.isFinite(c) && c >= 0.0F && c <= 1.0F);
        }
    }

    @Test
    void cloudAmbientAndBounceColorsAreChromaticDuringTwilight() {
        TwilightHorizonMath.MutableTwilightState dawn = new TwilightHorizonMath.MutableTwilightState();
        TwilightHorizonMath.MutableTwilightState dusk = new TwilightHorizonMath.MutableTwilightState();
        TwilightHorizonMath.MutableTwilightState bloodDusk = new TwilightHorizonMath.MutableTwilightState();
        TwilightHorizonMath.MutableTwilightState overcastDusk = new TwilightHorizonMath.MutableTwilightState();

        TwilightHorizonMath.computeInto(0.75F, 0.0F, 0.0F, 0.20D, 0.0F, 1.0D, true, dawn);
        TwilightHorizonMath.computeInto(0.25F, 0.0F, 0.0F, 0.20D, 0.0F, 1.0D, true, dusk);
        TwilightHorizonMath.computeInto(0.25F, 0.0F, 0.0F, 0.20D, 1.0F, 1.0D, true, bloodDusk);
        TwilightHorizonMath.computeInto(0.25F, 1.0F, 0.5F, 1.0D, 0.0F, 1.0D, true, overcastDusk);

        // Both dawn and dusk cloudAmbient/cloudBounce carry clear chromatic twilight hue (not flat neutral grey)
        assertTrue(channelSpread(dawn.cloudAmbientR, dawn.cloudAmbientG, dawn.cloudAmbientB) > 0.10F);
        assertTrue(channelSpread(dusk.cloudAmbientR, dusk.cloudAmbientG, dusk.cloudAmbientB) > 0.14F);
        assertTrue(channelSpread(dusk.cloudBounceR, dusk.cloudBounceG, dusk.cloudBounceB) > 0.35F);

        // Blood Moon pushes cloud ambient crimson; overcast keeps ambient active yet softer/more muted
        assertTrue(bloodDusk.cloudAmbientR > bloodDusk.cloudAmbientG * 2.5F);
        assertTrue(overcastDusk.cloudTwilightStrength > 0.40F);
        assertTrue(channelSpread(overcastDusk.cloudAmbientR, overcastDusk.cloudAmbientG, overcastDusk.cloudAmbientB)
                < channelSpread(dusk.cloudAmbientR, dusk.cloudAmbientG, dusk.cloudAmbientB));
    }

    @Test
    void sunDiskSampleDirectionsAreUnitLengthAndWellBehavedAcrossElevations() {
        float halfAngle = TwilightHorizonMath.SUN_DISK_HALF_ANGLE_RAD;
        float expectedCos = (float) Math.cos(halfAngle);
        float[] dirs = new float[TwilightHorizonMath.SUN_DISK_SAMPLE_COUNT * 3];

        float[][] testSunDirs = new float[][]{
                {1.0F, 0.0F, 0.0F},       // sunrise on horizon
                {-1.0F, 0.05F, 0.0F},     // low sunset
                {0.6F, 0.8F, 0.0F},       // mid elevation
                {0.0F, 1.0F, 0.0F},       // exact noon zenith (tests basis switch)
                {0.0F, -1.0F, 0.0F},      // exact midnight nadir
                {0.0F, 0.0F, 0.0F}        // degenerate zero input -> safe fallback
        };

        for (float[] s : testSunDirs) {
            TwilightHorizonMath.computeSunDiskSampleDirections(s[0], s[1], s[2], halfAngle, dirs);
            float cx = dirs[0], cy = dirs[1], cz = dirs[2];

            // All 5 directions must be finite and unit-length
            for (int i = 0; i < TwilightHorizonMath.SUN_DISK_SAMPLE_COUNT; i++) {
                float x = dirs[i * 3];
                float y = dirs[i * 3 + 1];
                float z = dirs[i * 3 + 2];
                assertTrue(Float.isFinite(x) && Float.isFinite(y) && Float.isFinite(z));
                float len = (float) Math.sqrt((double) x * x + (double) y * y + (double) z * z);
                assertEquals(1.0F, len, EPS, "Sample " + i + " should be unit-length");

                if (i > 0) {
                    float dotCenter = x * cx + y * cy + z * cz;
                    assertEquals(expectedCos, dotCenter, 1.0E-3F, "Edge ray should tilt by halfAngleRad");
                }
            }

            // Opposite edge pairs (+u/-u and +v/-v) should average back to the center sun direction
            for (int pair = 0; pair < 2; pair++) {
                int a = (1 + pair * 2) * 3;
                int b = (2 + pair * 2) * 3;
                float avgX = (dirs[a] + dirs[b]) * 0.5F;
                float avgY = (dirs[a + 1] + dirs[b + 1]) * 0.5F;
                float avgZ = (dirs[a + 2] + dirs[b + 2]) * 0.5F;
                assertEquals(cx * expectedCos, avgX, 1.0E-3F);
                assertEquals(cy * expectedCos, avgY, 1.0E-3F);
                assertEquals(cz * expectedCos, avgZ, 1.0E-3F);
            }
        }
    }

    @Test
    void smoothSunVisibilityConvergesSmoothlyAndStaysClamped() {
        float tau = TwilightHorizonMath.SUN_VISIBILITY_TIME_CONSTANT_SECONDS;

        // Frame-rate independence: two half-steps equal one full step
        float oneStep = TwilightHorizonMath.smoothSunVisibility(0.0F, 1.0F, 0.14F, tau);
        float half1 = TwilightHorizonMath.smoothSunVisibility(0.0F, 1.0F, 0.07F, tau);
        float half2 = TwilightHorizonMath.smoothSunVisibility(half1, 1.0F, 0.07F, tau);
        assertEquals(oneStep, half2, 1.0E-3F);
        assertEquals(1.0F - (float) Math.exp(-1.0D), oneStep, 1.0E-3F);

        // Converges monotonically toward target without overshoot
        float v = 1.0F;
        for (int i = 0; i < 30; i++) {
            float next = TwilightHorizonMath.smoothSunVisibility(v, 0.0F, 0.05F, tau);
            assertTrue(next >= 0.0F && next <= v);
            v = next;
        }
        assertTrue(v < 0.01F);

        // Clamps out-of-range inputs and handles zero/non-finite delta or time constant safely
        assertEquals(0.4F, TwilightHorizonMath.smoothSunVisibility(0.4F, 1.0F, 0.0F, tau), EPS);
        assertEquals(0.4F, TwilightHorizonMath.smoothSunVisibility(0.4F, 1.0F, Float.NaN, tau), EPS);
        assertEquals(1.0F, TwilightHorizonMath.smoothSunVisibility(-0.5F, 2.0F, 0.1F, 0.0F), EPS);
        assertEquals(0.0F, TwilightHorizonMath.smoothSunVisibility(2.0F, -0.5F, 0.1F, 0.0F), EPS);

        // Glare multiplier maps [0, 1] -> [0.15, 1.0]
        assertEquals(TwilightHorizonMath.SUN_GLARE_INDIRECT_FLOOR, TwilightHorizonMath.sunGlareMultiplier(0.0F), EPS);
        assertEquals(1.0F, TwilightHorizonMath.sunGlareMultiplier(1.0F), EPS);
        assertEquals(0.575F, TwilightHorizonMath.sunGlareMultiplier(0.5F), EPS);
    }

    @Test
    void sunVisibilityDampsTightGlareWhilePreservingBroadTwilightSky() {
        TwilightHorizonMath.MutableTwilightState visible = new TwilightHorizonMath.MutableTwilightState();
        TwilightHorizonMath.MutableTwilightState occluded = new TwilightHorizonMath.MutableTwilightState();
        TwilightHorizonMath.computeInto(0.25F, 0.0F, 0.0F, 0.20D, 0.0F, 1.0D, true, visible);
        TwilightHorizonMath.computeInto(0.25F, 0.0F, 0.0F, 0.20D, 0.0F, 1.0D, true, occluded);
        visible.sunVisibility = 1.0F;
        occluded.sunVisibility = 0.0F;

        float baseR = 0.20F, baseG = 0.25F, baseB = 0.42F;
        float[] visSun = new float[3];
        float[] occSun = new float[3];
        float[] visLateral = new float[3];
        float[] occLateral = new float[3];
        float[] visAnti = new float[3];
        float[] occAnti = new float[3];

        // Directly toward setting sun (-1, 0, 0): occluded drops tight pale-yellow glare clearly while staying warm
        TwilightHorizonMath.evaluateSkyDirectionRgb(visible, baseR, baseG, baseB, -1.0F, 0.02F, 0.0F, visSun);
        TwilightHorizonMath.evaluateSkyDirectionRgb(occluded, baseR, baseG, baseB, -1.0F, 0.02F, 0.0F, occSun);
        assertTrue(visSun[1] > occSun[1] + 0.15F, "Obstructed sun should damp intense tight Mie glare");
        assertTrue(occSun[0] > occSun[2] + 0.35F, "Broad warm sunset glow should remain strong when sun disk is occluded");

        // Lateral and anti-solar sky remain unaffected by sun-disk occlusion
        TwilightHorizonMath.evaluateSkyDirectionRgb(visible, baseR, baseG, baseB, 0.0F, 0.04F, 1.0F, visLateral);
        TwilightHorizonMath.evaluateSkyDirectionRgb(occluded, baseR, baseG, baseB, 0.0F, 0.04F, 1.0F, occLateral);
        TwilightHorizonMath.evaluateSkyDirectionRgb(visible, baseR, baseG, baseB, 1.0F, 0.04F, 0.0F, visAnti);
        TwilightHorizonMath.evaluateSkyDirectionRgb(occluded, baseR, baseG, baseB, 1.0F, 0.04F, 0.0F, occAnti);

        assertEquals(visLateral[0], occLateral[0], EPS);
        assertEquals(visLateral[1], occLateral[1], EPS);
        assertEquals(visLateral[2], occLateral[2], EPS);
        assertEquals(visAnti[0], occAnti[0], EPS);
        assertEquals(visAnti[1], occAnti[1], EPS);
        assertEquals(visAnti[2], occAnti[2], EPS);
    }

    @Test
    void linearSpaceColorInterpolationIsNanFreeBoundedAndAvoidsMuddyMidDip() {
        // Exact 0.0 and 1.0 preservation plus NaN / out-of-range safety
        assertEquals(0.0F, TwilightHorizonMath.srgbToLinear(0.0F), EPS);
        assertEquals(0.0F, TwilightHorizonMath.srgbToLinear(-0.5F), EPS);
        assertEquals(0.0F, TwilightHorizonMath.srgbToLinear(Float.NaN), EPS);
        assertEquals(1.0F, TwilightHorizonMath.srgbToLinear(1.0F), EPS);
        assertEquals(1.0F, TwilightHorizonMath.srgbToLinear(2.0F), EPS);

        assertEquals(0.0F, TwilightHorizonMath.linearToSrgb(0.0F), EPS);
        assertEquals(0.0F, TwilightHorizonMath.linearToSrgb(-0.2F), EPS);
        assertEquals(0.0F, TwilightHorizonMath.linearToSrgb(Float.NaN), EPS);
        assertEquals(1.0F, TwilightHorizonMath.linearToSrgb(1.0F), EPS);

        assertEquals(0.0F, TwilightHorizonMath.mixLinearSrgb(0.0F, 0.0F, 0.5F), EPS);
        assertEquals(0.0F, TwilightHorizonMath.mixLinearSrgb(Float.NaN, Float.NEGATIVE_INFINITY, Float.NaN), EPS);
        assertEquals(0.25F, TwilightHorizonMath.mixLinearSrgb(0.25F, 0.85F, 0.0F), EPS);
        assertEquals(0.85F, TwilightHorizonMath.mixLinearSrgb(0.25F, 0.85F, 1.0F), EPS);

        // Linear-light midpoint between dark night blue (0.04) and brighter horizon blue (0.48) stays
        // perceptually luminous (higher than naive sRGB midpoint 0.26) and strictly inside (0.04, 0.48)
        float linMid = TwilightHorizonMath.mixLinearSrgb(0.04F, 0.48F, 0.5F);
        assertTrue(Float.isFinite(linMid) && linMid > 0.26F && linMid < 0.48F,
                "Expected linear-space midpoint above naive sRGB average, got " + linMid);
    }

    @Test
    void atmosphereHorizonWeightAndAllDayNightSkyGradientProgressSmoothlyWithoutShelf() {
        // Exact endpoints and strict monotonicity across [0, 1]
        assertEquals(1.0F, TwilightHorizonMath.atmosphereHorizonWeight(0.0F, 0.0F), EPS);
        assertEquals(0.0F, TwilightHorizonMath.atmosphereHorizonWeight(1.0F, 0.0F), EPS);
        assertEquals(1.0F, TwilightHorizonMath.atmosphereHorizonWeight(0.0F, 1.0F), EPS);
        assertEquals(0.0F, TwilightHorizonMath.atmosphereHorizonWeight(1.0F, 1.0F), EPS);

        float prevClear = 1.01F;
        float prevMisty = 1.01F;
        for (int i = 0; i <= 20; i++) {
            float elev = i / 20.0F;
            float wClear = TwilightHorizonMath.atmosphereHorizonWeight(elev, 0.0F);
            float wMisty = TwilightHorizonMath.atmosphereHorizonWeight(elev, 1.0F);
            assertTrue(Float.isFinite(wClear) && wClear >= 0.0F && wClear <= 1.0F);
            assertTrue(Float.isFinite(wMisty) && wMisty >= 0.0F && wMisty <= 1.0F);
            assertTrue(wClear < prevClear, "Clear horizon weight must decrease monotonically at elev=" + elev);
            assertTrue(wMisty < prevMisty, "Misty horizon weight must decrease monotonically at elev=" + elev);
            if (i > 0 && i < 20) {
                assertTrue(wMisty > wClear, "Overcast/mist lift should widen the atmospheric skirt at elev=" + elev);
            }
            prevClear = wClear;
            prevMisty = wMisty;
        }

        // Midnight (twilightEnvelope == 0): pale gray-blue horizon smoothly blends to deep midnight zenith
        TwilightHorizonMath.MutableTwilightState midnight = new TwilightHorizonMath.MutableTwilightState();
        TwilightHorizonMath.computeInto(0.50F, 0.0F, 0.0F, 0.20D, 0.0F, 1.0D, true, midnight);
        assertEquals(0.0F, midnight.envelope, EPS);

        float fogR = 0.09F, fogG = 0.12F, fogB = 0.20F;
        float skyR = 0.008F, skyG = 0.015F, skyB = 0.045F;

        float[] below = new float[3];
        float[] horizon = new float[3];
        float[] mid = new float[3];
        float[] high = new float[3];
        float[] zenith = new float[3];

        TwilightHorizonMath.evaluateSkyDirectionRgb(midnight, fogR, fogG, fogB, skyR, skyG, skyB, 0.0F, 1.0F, -0.25F, 0.0F, 1.0F, below);
        TwilightHorizonMath.evaluateSkyDirectionRgb(midnight, fogR, fogG, fogB, skyR, skyG, skyB, 0.0F, 1.0F, 0.0F, 0.0F, 1.0F, horizon);
        TwilightHorizonMath.evaluateSkyDirectionRgb(midnight, fogR, fogG, fogB, skyR, skyG, skyB, 0.0F, 1.0F, 0.22F, 0.0F, 1.0F, mid);
        TwilightHorizonMath.evaluateSkyDirectionRgb(midnight, fogR, fogG, fogB, skyR, skyG, skyB, 0.0F, 1.0F, 0.65F, 0.0F, 1.0F, high);
        TwilightHorizonMath.evaluateSkyDirectionRgb(midnight, fogR, fogG, fogB, skyR, skyG, skyB, 0.0F, 0.0F, 1.0F, 0.0F, 1.0F, zenith);

        // Below-horizon clamps cleanly to exact horizon BaseFogColor
        assertEquals(fogR, horizon[0], EPS);
        assertEquals(fogG, horizon[1], EPS);
        assertEquals(fogB, horizon[2], EPS);
        assertEquals(horizon[0], below[0], EPS);
        assertEquals(horizon[1], below[1], EPS);
        assertEquals(horizon[2], below[2], EPS);

        // Zenith arrives smoothly at live BaseSkyColor with monotonic progression in every channel
        assertEquals(skyR, zenith[0], EPS);
        assertEquals(skyG, zenith[1], EPS);
        assertEquals(skyB, zenith[2], EPS);
        for (int c = 0; c < 3; c++) {
            assertTrue(horizon[c] > mid[c] && mid[c] > high[c] && high[c] > zenith[c],
                    "Expected smooth monotonic midnight gradient on channel " + c);
        }

        // Midday (twilightEnvelope == 0): bright pale horizon smoothly blends into deeper blue zenith
        TwilightHorizonMath.MutableTwilightState noon = new TwilightHorizonMath.MutableTwilightState();
        TwilightHorizonMath.computeInto(0.0F, 0.0F, 0.0F, 0.20D, 0.0F, 1.0D, true, noon);
        assertEquals(0.0F, noon.envelope, EPS);

        float dayFogR = 0.72F, dayFogG = 0.82F, dayFogB = 0.96F;
        float daySkyR = 0.42F, daySkyG = 0.62F, daySkyB = 1.00F;
        TwilightHorizonMath.evaluateSkyDirectionRgb(noon, dayFogR, dayFogG, dayFogB, daySkyR, daySkyG, daySkyB, 0.0F, 1.0F, 0.0F, 0.0F, 1.0F, horizon);
        TwilightHorizonMath.evaluateSkyDirectionRgb(noon, dayFogR, dayFogG, dayFogB, daySkyR, daySkyG, daySkyB, 0.0F, 1.0F, 0.25F, 0.0F, 1.0F, mid);
        TwilightHorizonMath.evaluateSkyDirectionRgb(noon, dayFogR, dayFogG, dayFogB, daySkyR, daySkyG, daySkyB, 0.0F, 0.0F, 1.0F, 0.0F, 1.0F, zenith);

        assertEquals(dayFogR, horizon[0], EPS);
        assertEquals(daySkyR, zenith[0], EPS);
        assertTrue(horizon[0] > mid[0] && mid[0] > zenith[0], "Midday red should transition smoothly from pale horizon to deep blue zenith");
        assertTrue(horizon[2] < mid[2] && mid[2] < zenith[2], "Midday blue should deepen smoothly toward zenith");
    }

    private static float channelSpread(float r, float g, float b) {
        return Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b));
    }
}
