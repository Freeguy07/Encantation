package com.encantation.client.render;

import com.encantation.config.EncantationConfig;
import net.minecraft.util.Mth;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SmoothCelestialTimeMathTest {
    private static final float FLOAT_EPS = 1.0E-6F;

    /**
     * Exact reference replica of vanilla {@code DimensionType#timeOfDay(long)}.
     */
    private static float vanillaTimeOfDay(long dayTime) {
        double d0 = Mth.frac((double) dayTime / 24000.0D - 0.25D);
        double d1 = 0.5D - Math.cos(d0 * Math.PI) / 2.0D;
        return (float) (d0 * 2.0D + d1) / 3.0F;
    }

    /**
     * Positive modular angular advance on the circular {@code [0, 1)} time-of-day domain.
     */
    private static double forwardCircularDelta(float prev, float next) {
        double delta = next - prev;
        if (delta < -0.5D) {
            delta += 1.0D;
        } else if (delta > 0.5D) {
            delta -= 1.0D;
        }
        return delta;
    }

    @Test
    void configDefaultsToSmoothCelestialTimeEnabled() {
        assertTrue(EncantationConfig.getLocalSmoothCelestialTimeEnabled());
    }

    @Test
    void matchesVanillaDimensionTypeTimeOfDayAtZeroFraction() {
        long[] samples = {0L, 1L, 1000L, 5999L, 6000L, 6001L, 12000L, 13000L, 18000L, 23000L, 23999L, 24000L, 48000L, 123456L};
        for (long dayTime : samples) {
            float expected = vanillaTimeOfDay(dayTime);
            float actual = SmoothCelestialTimeMath.timeOfDayFromContinuousTicks(dayTime, 0.0D);
            assertEquals(expected, actual, FLOAT_EPS, "Mismatch at dayTime=" + dayTime);
        }
    }

    @Test
    void advancesStrictlyMonotonicallyAcrossSubTickFramesAndTickBoundaries() {
        SmoothCelestialTimeMath.Smoother smoother = new SmoothCelestialTimeMath.Smoother();
        long dayTime = 12000L; // sunset (steepest visually)
        smoother.onExternalSync(dayTime, 0.0F, true, -1.0F);

        float prev = smoother.getTimeOfDay(dayTime, 0.0F, true, -1.0F, 0.0F);
        assertEquals(vanillaTimeOfDay(dayTime), prev, FLOAT_EPS);

        for (int tick = 0; tick < 5; tick++) {
            for (int step = 1; step <= 8; step++) {
                float partial = step / 8.0F;
                float current = smoother.getTimeOfDay(dayTime, 0.0F, true, -1.0F, partial);
                double delta = forwardCircularDelta(prev, current);
                assertTrue(delta > 0.0D,
                        "Expected strict monotonic advance at tick=" + tick + " partial=" + partial + " delta=" + delta);
                prev = current;
            }

            // Next client tick commits the previous tick seamlessly with zero discontinuity
            dayTime += 1L;
            smoother.onClientTick(dayTime, 0.0F, true, -1.0F);
            float tickStart = smoother.getTimeOfDay(dayTime, 0.0F, true, -1.0F, 0.0F);
            assertEquals(prev, tickStart, FLOAT_EPS,
                    "Tick boundary must be continuous between partialTick=1.0 and next tick partialTick=0.0");
            assertEquals(vanillaTimeOfDay(dayTime), tickStart, FLOAT_EPS);
        }
    }

    @Test
    void freezesCompletelyWithoutDriftOrSnapBackWhenDoDaylightCycleIsFalse() {
        SmoothCelestialTimeMath.Smoother smoother = new SmoothCelestialTimeMath.Smoother();
        long frozenTime = 6000L;
        smoother.onExternalSync(frozenTime, 0.0F, false, -1.0F);

        float expected = vanillaTimeOfDay(frozenTime);
        for (int tick = 0; tick < 10; tick++) {
            for (float partial : new float[]{0.0F, 0.25F, 0.5F, 0.75F, 0.99F, 1.0F}) {
                float tod = smoother.getTimeOfDay(frozenTime, 0.0F, false, -1.0F, partial);
                assertEquals(expected, tod, 0.0F, "Frozen sky must not drift or jitter across partialTick");
                assertEquals(frozenTime, smoother.getVisualWholeTicks(frozenTime, 0.0F, false, -1.0F, partial));
                assertEquals(0.0D, smoother.getVisualFracTicks(frozenTime, 0.0F, false, -1.0F, partial), 0.0D);
            }
            smoother.onClientTick(frozenTime, 0.0F, false, -1.0F);
            if (tick % 3 == 0) {
                // Repeated periodic server time packets while frozen must keep zero movement
                smoother.onExternalSync(frozenTime, 0.0F, false, -1.0F);
            }
        }

        // Manual /time add 1 while frozen should update immediately without drifting further
        smoother.onExternalSync(frozenTime + 1L, 0.0F, false, -1.0F);
        assertEquals(vanillaTimeOfDay(frozenTime + 1L),
                smoother.getTimeOfDay(frozenTime + 1L, 0.0F, false, -1.0F, 0.75F),
                FLOAT_EPS);
    }

    @Test
    void dampsSmallBackwardServerSyncDriftSmoothlyWithoutReversingDirection() {
        SmoothCelestialTimeMath.Smoother smoother = new SmoothCelestialTimeMath.Smoother();
        long dayTime = 1000L;
        smoother.onExternalSync(dayTime, 0.0F, true, -1.0F);

        // Advance one normal tick
        dayTime += 1L;
        smoother.onClientTick(dayTime, 0.0F, true, -1.0F);
        float beforePacket = smoother.getTimeOfDay(dayTime, 0.0F, true, -1.0F, 0.5F);

        // Server lags by 2 ticks and sends ClientboundSetTimePacket(dayTime - 2)
        long laggedDayTime = dayTime - 2L;
        smoother.onExternalSync(laggedDayTime, 0.0F, true, -1.0F);
        float afterPacketMidTick = smoother.getTimeOfDay(laggedDayTime, 0.0F, true, -1.0F, 0.5F);
        assertEquals(beforePacket, afterPacketMidTick, FLOAT_EPS,
                "Small server sync packet must not pop mid-tick");

        // Advance 25 ticks; verify strictly forward motion every tick and convergence to server time
        float prev = smoother.getTimeOfDay(laggedDayTime, 0.0F, true, -1.0F, 1.0F);
        for (int i = 0; i < 25; i++) {
            laggedDayTime += 1L;
            smoother.onClientTick(laggedDayTime, 0.0F, true, -1.0F);
            assertTrue(smoother.getActiveStepRate() >= SmoothCelestialTimeMath.MIN_RATE_MULTIPLIER - 1.0E-9D,
                    "Damped step rate must remain strictly positive");
            float endOfTick = smoother.getTimeOfDay(laggedDayTime, 0.0F, true, -1.0F, 1.0F);
            assertTrue(forwardCircularDelta(prev, endOfTick) > 0.0D,
                    "Celestial bodies must never reverse direction while damping backward sync drift");
            prev = endOfTick;
        }

        double visualTicks = smoother.getWrappedTimeOfDayTicks(laggedDayTime, 0.0F, true, -1.0F, 0.0F);
        assertEquals((double) (laggedDayTime % 24000L), visualTicks, 0.05D,
                "Visual time should converge cleanly onto authoritative server time");
    }

    @Test
    void dampsSmallForwardServerSyncDriftSmoothlyWithoutJumping() {
        SmoothCelestialTimeMath.Smoother smoother = new SmoothCelestialTimeMath.Smoother();
        long dayTime = 14000L;
        smoother.onExternalSync(dayTime, 0.0F, true, -1.0F);

        // Server is 2 ticks ahead of client
        long aheadDayTime = dayTime + 2L;
        smoother.onExternalSync(aheadDayTime, 0.0F, true, -1.0F);

        float prev = smoother.getTimeOfDay(aheadDayTime, 0.0F, true, -1.0F, 0.0F);
        for (int i = 0; i < 25; i++) {
            aheadDayTime += 1L;
            smoother.onClientTick(aheadDayTime, 0.0F, true, -1.0F);
            assertTrue(smoother.getActiveStepRate() <= SmoothCelestialTimeMath.MAX_RATE_MULTIPLIER + 1.0E-9D,
                    "Damped catch-up rate must stay capped");
            float current = smoother.getTimeOfDay(aheadDayTime, 0.0F, true, -1.0F, 0.0F);
            assertTrue(forwardCircularDelta(prev, current) > 0.0D);
            prev = current;
        }

        double visualTicks = smoother.getWrappedTimeOfDayTicks(aheadDayTime, 0.0F, true, -1.0F, 0.0F);
        assertEquals((double) (aheadDayTime % 24000L), visualTicks, 0.05D);
    }

    @Test
    void snapsImmediatelyOnLargeTimeJumpsSuchAsTimeSetAndSleeping() {
        SmoothCelestialTimeMath.Smoother smoother = new SmoothCelestialTimeMath.Smoother();
        smoother.onExternalSync(18000L, 0.0F, true, -1.0F);

        // Sleep jump to morning (24000L, delta = +6000 > 4)
        smoother.onExternalSync(24000L, 0.0F, true, -1.0F);
        assertEquals(vanillaTimeOfDay(24000L),
                smoother.getTimeOfDay(24000L, 0.0F, true, -1.0F, 0.0F),
                FLOAT_EPS);

        // /time set 6000 (delta = -18000, |delta| > 4)
        smoother.onExternalSync(6000L, 0.0F, true, -1.0F);
        assertEquals(vanillaTimeOfDay(6000L),
                smoother.getTimeOfDay(6000L, 0.0F, true, -1.0F, 0.0F),
                FLOAT_EPS);
    }

    @Test
    void supportsCustomNeoForgeDayTimePerTickSpeedsSmoothly() {
        // Test 0.5x speed (half-speed days with fractional accumulator)
        SmoothCelestialTimeMath.Smoother slow = new SmoothCelestialTimeMath.Smoother();
        long slowDayTime = 3000L;
        float slowFrac = 0.0F;
        float slowRate = 0.5F;
        slow.onExternalSync(slowDayTime, slowFrac, true, slowRate);

        double prevTicks = slow.getWrappedTimeOfDayTicks(slowDayTime, slowFrac, true, slowRate, 0.0F);
        for (int tick = 0; tick < 6; tick++) {
            double mid = slow.getWrappedTimeOfDayTicks(slowDayTime, slowFrac, true, slowRate, 0.5F);
            double end = slow.getWrappedTimeOfDayTicks(slowDayTime, slowFrac, true, slowRate, 1.0F);
            assertEquals(prevTicks + 0.25D, mid, 1.0E-6D);
            assertEquals(prevTicks + 0.50D, end, 1.0E-6D);

            // Simulate NeoForge Level#advanceDaytime()
            float step = slowFrac + slowRate;
            long inc = (long) step;
            slowFrac = step - inc;
            slowDayTime += inc;
            slow.onClientTick(slowDayTime, slowFrac, true, slowRate);

            double nextStart = slow.getWrappedTimeOfDayTicks(slowDayTime, slowFrac, true, slowRate, 0.0F);
            assertEquals(end, nextStart, 1.0E-6D, "Half-speed day cycle must stay continuous across ticks");
            prevTicks = nextStart;
        }

        // Test 2.0x speed (double-speed days)
        SmoothCelestialTimeMath.Smoother fast = new SmoothCelestialTimeMath.Smoother();
        long fastDayTime = 5000L;
        float fastRate = 2.0F;
        fast.onExternalSync(fastDayTime, 0.0F, true, fastRate);
        assertEquals(5001.0D, fast.getWrappedTimeOfDayTicks(fastDayTime, 0.0F, true, fastRate, 0.5F), 1.0E-6D);
        fastDayTime += 2L;
        fast.onClientTick(fastDayTime, 0.0F, true, fastRate);
        assertEquals(5002.0D, fast.getWrappedTimeOfDayTicks(fastDayTime, 0.0F, true, fastRate, 0.0F), 1.0E-6D);
    }

    @Test
    void preservesFullSubTickPrecisionInMultiMillionTickWorlds() {
        long hugeDayTime = 100_000_000L;
        SmoothCelestialTimeMath.Smoother smoother = new SmoothCelestialTimeMath.Smoother();
        smoother.onExternalSync(hugeDayTime, 0.0F, true, -1.0F);

        float t0 = smoother.getTimeOfDay(hugeDayTime, 0.0F, true, -1.0F, 0.0F);
        float tHalf = smoother.getTimeOfDay(hugeDayTime, 0.0F, true, -1.0F, 0.5F);
        float t1 = smoother.getTimeOfDay(hugeDayTime, 0.0F, true, -1.0F, 1.0F);

        assertEquals(SmoothCelestialTimeMath.timeOfDayFromContinuousTicks(hugeDayTime % 24000L, 0.0D), t0, FLOAT_EPS);
        assertTrue(forwardCircularDelta(t0, tHalf) > 0.0D, "Sub-tick advance must stay strictly positive at 100M ticks");
        assertTrue(forwardCircularDelta(tHalf, t1) > 0.0D, "Sub-tick advance must stay strictly positive at 100M ticks");
        assertEquals(hugeDayTime, smoother.getVisualWholeTicks(hugeDayTime, 0.0F, true, -1.0F, 0.5F));
        assertEquals(0.5D, smoother.getVisualFracTicks(hugeDayTime, 0.0F, true, -1.0F, 0.5F), 1.0E-12D);
    }
}
