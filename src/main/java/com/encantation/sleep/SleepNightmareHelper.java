package com.encantation.sleep;

import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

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

    public static boolean shouldTriggerNightmare(int lowestLightLevel, double randomRoll) {
        double chance = nightmareChance(lowestLightLevel);
        return chance > 0.0D && randomRoll < chance;
    }

    /**
     * Returns the highest light level {@code L} in {@code [0, 13]} such that
     * {@code shouldTriggerNightmare(L, randomRoll)} is {@code true}, or {@code -1}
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
        } else if (est > NIGHTMARE_LIGHT_THRESHOLD) {
            est = NIGHTMARE_LIGHT_THRESHOLD;
        }
        while (est < NIGHTMARE_LIGHT_THRESHOLD && randomRoll < CHANCE_BY_LIGHT[est + 1]) {
            est++;
        }
        while (est >= 0 && !(randomRoll < CHANCE_BY_LIGHT[est])) {
            est--;
        }
        return est;
    }

    /**
     * Collects all unique block positions in a 1-block radius (horizontal dx/dz in [-1, 1],
     * vertical dy in [0, 1]) around the bed's head block and optional connected foot block.
     */
    public static List<BlockPos> collectLightScanPositions(BlockPos headPos, @Nullable BlockPos footPos) {
        if (footPos == null || footPos.equals(headPos)) {
            List<BlockPos> positions = new ArrayList<>(18);
            for (int dy = 0; dy <= LIGHT_SCAN_RADIUS; dy++) {
                for (int dx = -LIGHT_SCAN_RADIUS; dx <= LIGHT_SCAN_RADIUS; dx++) {
                    for (int dz = -LIGHT_SCAN_RADIUS; dz <= LIGHT_SCAN_RADIUS; dz++) {
                        positions.add(headPos.offset(dx, dy, dz));
                    }
                }
            }
            return positions;
        }

        if (isAdjacentHorizontalBed(headPos, footPos)) {
            int minX = Math.min(headPos.getX(), footPos.getX()) - LIGHT_SCAN_RADIUS;
            int maxX = Math.max(headPos.getX(), footPos.getX()) + LIGHT_SCAN_RADIUS;
            int minZ = Math.min(headPos.getZ(), footPos.getZ()) - LIGHT_SCAN_RADIUS;
            int maxZ = Math.max(headPos.getZ(), footPos.getZ()) + LIGHT_SCAN_RADIUS;
            int baseY = headPos.getY();
            List<BlockPos> positions = new ArrayList<>(24);
            for (int y = baseY; y <= baseY + LIGHT_SCAN_RADIUS; y++) {
                for (int x = minX; x <= maxX; x++) {
                    for (int z = minZ; z <= maxZ; z++) {
                        positions.add(new BlockPos(x, y, z));
                    }
                }
            }
            return positions;
        }

        Set<BlockPos> positions = new LinkedHashSet<>();
        addRadiusAround(positions, headPos);
        addRadiusAround(positions, footPos);
        return new ArrayList<>(positions);
    }

    static boolean isAdjacentHorizontalBed(BlockPos headPos, @Nullable BlockPos footPos) {
        if (footPos == null || headPos.getY() != footPos.getY()) {
            return false;
        }
        int dx = Math.abs(headPos.getX() - footPos.getX());
        int dz = Math.abs(headPos.getZ() - footPos.getZ());
        return dx + dz == 1;
    }

    private static void addRadiusAround(Set<BlockPos> out, BlockPos origin) {
        for (int dy = 0; dy <= LIGHT_SCAN_RADIUS; dy++) {
            for (int dx = -LIGHT_SCAN_RADIUS; dx <= LIGHT_SCAN_RADIUS; dx++) {
                for (int dz = -LIGHT_SCAN_RADIUS; dz <= LIGHT_SCAN_RADIUS; dz++) {
                    out.add(origin.offset(dx, dy, dz));
                }
            }
        }
    }
}
