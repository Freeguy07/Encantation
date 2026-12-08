package com.encantation.beacon;

/**
 * Pure, stateless exponential range calculation for Beacon pyramids.
 *
 * <p>Replaces vanilla's linear formula ({@code levels * 10 + 10}) with geometric doubling from a
 * 64-block Tier 1 baseline ({@code 64 * 2^(levels - 1)}):
 * <ul>
 *     <li>Tier 1: 64 blocks</li>
 *     <li>Tier 2: 128 blocks</li>
 *     <li>Tier 3: 256 blocks</li>
 *     <li>Tier 4: 512 blocks</li>
 *     <li>Modded Tier 5: 1024 blocks</li>
 *     <li>Modded Tier 6+: 2048 blocks (capped)</li>
 * </ul>
 */
public final class BeaconRangeMath {
    public static final boolean DEFAULT_ENABLED = true;
    public static final double BASE_RANGE_BLOCKS = 64.0D;
    public static final double MAX_RANGE_BLOCKS = 2048.0D;

    /**
     * Upper exponent bound ({@code 64 * 2^5 = 2048}) so extreme modded pyramid heights cannot
     * overflow {@link Math#pow(double, double)} into {@link Double#POSITIVE_INFINITY}.
     */
    private static final int MAX_EXPONENT = 5;

    private BeaconRangeMath() {
    }

    /**
     * Computes the horizontal beacon effect radius for the given pyramid {@code levels}.
     *
     * <p>Returns {@code originalRange} unchanged when {@code levels <= 0}.
     */
    public static double calculateRange(int levels, double originalRange) {
        if (levels <= 0) {
            return originalRange;
        }
        int exponent = Math.min(levels - 1, MAX_EXPONENT);
        double scaled = BASE_RANGE_BLOCKS * Math.pow(2.0D, exponent);
        return Math.min(scaled, MAX_RANGE_BLOCKS);
    }
}
