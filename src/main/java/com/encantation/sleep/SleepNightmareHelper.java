package com.encantation.sleep;

public final class SleepNightmareHelper {
    public static final int LIGHT_SCAN_RADIUS = 1;
    public static final int NIGHTMARE_LIGHT_THRESHOLD = 13;
    public static final int BASE_NIGHTMARE_CHANCE_PERCENT = 15;
    public static final int CHANCE_PER_MISSING_LIGHT_PERCENT = 3;
    public static final double BASE_NIGHTMARE_CHANCE = BASE_NIGHTMARE_CHANCE_PERCENT / 100.0D;
    public static final double CHANCE_PER_MISSING_LIGHT = CHANCE_PER_MISSING_LIGHT_PERCENT / 100.0D;

    private static final double[] CHANCE_BY_LIGHT = buildChanceTable();
    public static final double MAX_NIGHTMARE_CHANCE = CHANCE_BY_LIGHT[0];

    /**
     * Player sleep tick at which the per-player nightmare check executes.
     * Vanilla skips night once enough players reach {@code sleepCounter >= 100},
     * so checking at 90 ticks (4.5s) guarantees the nightmare runs before night skip
     * while the sleep screen is nearly darkened.
     */
    public static final int NIGHTMARE_CHECK_SLEEP_TICKS = 90;

    private SleepNightmareHelper() {
    }

    private static double[] buildChanceTable() {
        double[] table = new double[16];
        for (int light = 0; light <= NIGHTMARE_LIGHT_THRESHOLD; light++) {
            int missingLight = NIGHTMARE_LIGHT_THRESHOLD - light;
            int percent = Math.min(100, BASE_NIGHTMARE_CHANCE_PERCENT + missingLight * CHANCE_PER_MISSING_LIGHT_PERCENT);
            table[light] = percent / 100.0D;
        }
        return table;
    }

    /**
     * Computes the probability (0.0 to 1.0) of a nightmare given the lowest light level
     * in a 1-block radius around the bed:
     * <ul>
     *     <li>light &gt; 13: 0%</li>
     *     <li>light == 13: 15%</li>
     *     <li>each level below 13: +3% (e.g. light 4 -&gt; 42%, light 0 -&gt; 54%)</li>
     * </ul>
     */
    public static double nightmareChance(int lowestLightLevel) {
        if (lowestLightLevel > NIGHTMARE_LIGHT_THRESHOLD) {
            return 0.0D;
        }
        if (lowestLightLevel <= 0) {
            return CHANCE_BY_LIGHT[0];
        }
        return CHANCE_BY_LIGHT[lowestLightLevel];
    }

    /**
     * Returns the highest light level {@code L} in {@code [0, 13]} such that
     * {@code randomRoll < nightmareChance(L)} is {@code true}, or {@code -1}
     * if no light level can trigger a nightmare for this roll.
     * <p>
     * Because {@link #nightmareChance(int)} is monotonically non-increasing in light level,
     * this allows skipping the light scan entirely when {@code randomRoll >= MAX_NIGHTMARE_CHANCE}
     * and short-circuiting as soon as any scanned block has {@code light <= maxLightLevelForRoll(roll)}.
     */
    public static int maxLightLevelForRoll(double randomRoll) {
        if (!(randomRoll < MAX_NIGHTMARE_CHANCE)) {
            return -1;
        }
        if (randomRoll < CHANCE_BY_LIGHT[NIGHTMARE_LIGHT_THRESHOLD]) {
            return NIGHTMARE_LIGHT_THRESHOLD;
        }
        int est = NIGHTMARE_LIGHT_THRESHOLD - (int) ((randomRoll - BASE_NIGHTMARE_CHANCE) / CHANCE_PER_MISSING_LIGHT) - 1;
        if (est < 0) {
            est = 0;
        }
        while (est < NIGHTMARE_LIGHT_THRESHOLD && randomRoll < CHANCE_BY_LIGHT[est + 1]) {
            est++;
        }
        while (est >= 0 && !(randomRoll < CHANCE_BY_LIGHT[est])) {
            est--;
        }
        return est;
    }
}
