package com.encantation.beacon;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BeaconRangeMathTest {
    @Test
    void vanillaTiersDoubleGeometricallyFrom64BlockBaseline() {
        assertEquals(64.0D, BeaconRangeMath.calculateRange(1, 20.0D), 1.0E-9D);
        assertEquals(128.0D, BeaconRangeMath.calculateRange(2, 30.0D), 1.0E-9D);
        assertEquals(256.0D, BeaconRangeMath.calculateRange(3, 40.0D), 1.0E-9D);
        assertEquals(512.0D, BeaconRangeMath.calculateRange(4, 50.0D), 1.0E-9D);
    }

    @Test
    void nonPositiveLevelsReturnOriginalRangeUnchanged() {
        assertEquals(10.0D, BeaconRangeMath.calculateRange(0, 10.0D), 1.0E-9D);
        assertEquals(0.0D, BeaconRangeMath.calculateRange(-1, 0.0D), 1.0E-9D);
        assertEquals(42.5D, BeaconRangeMath.calculateRange(Integer.MIN_VALUE, 42.5D), 1.0E-9D);
    }

    @Test
    void moddedTallerPyramidsScaleUpToCapWithoutOverflow() {
        assertEquals(1024.0D, BeaconRangeMath.calculateRange(5, 60.0D), 1.0E-9D);
        assertEquals(2048.0D, BeaconRangeMath.calculateRange(6, 70.0D), 1.0E-9D);
        assertEquals(2048.0D, BeaconRangeMath.calculateRange(7, 80.0D), 1.0E-9D);
        assertEquals(2048.0D, BeaconRangeMath.calculateRange(100, 1010.0D), 1.0E-9D);

        double extreme = BeaconRangeMath.calculateRange(Integer.MAX_VALUE, 50.0D);
        assertTrue(Double.isFinite(extreme));
        assertEquals(BeaconRangeMath.MAX_RANGE_BLOCKS, extreme, 1.0E-9D);
    }
}
