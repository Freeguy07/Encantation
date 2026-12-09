package com.encantation.spawning;

/**
 * Pure geometry helpers for replacing vanilla Minecraft's 24-block spherical player
 * natural-spawning exclusion radius with a compact 3x3x3 block box centered on each player.
 */
public final class SpawnExclusionHelper {
    /**
     * Half-extent of the 3x3x3 block box centered on a player's block position
     * ({@code [p - 1, p + 1]} on X, Y, and Z = 27 blocks).
     */
    public static final int PLAYER_EXCLUSION_HALF_EXTENT = 1;

    /**
     * Conservative squared Euclidean distance threshold beyond which no non-spectator player
     * can possibly contain the candidate spawn position in their 3x3x3 block box.
     *
     * <p>For any player at {@code (px + fx, py + fy, pz + fz)} with {@code fx, fy, fz in [0, 1)}
     * and candidate {@code (x + 0.5, y, z + 0.5)} with {@code |x - px| <= 1, |y - py| <= 1, |z - pz| <= 1},
     * maximum squared distance is {@code 1.5^2 + 2.0^2 + 1.5^2 = 8.5 < 16.0}.
     */
    public static final double PLAYER_BOX_FAST_SKIP_DISTANCE_SQR = 16.0D;

    private SpawnExclusionHelper() {
    }

    /**
     * Returns {@code true} if {@code squaredDistance} is small enough that a non-spectator player's
     * 3x3x3 block exclusion box could contain the candidate spawn position.
     */
    public static boolean shouldCheckPlayerExclusionBox(double squaredDistance) {
        return squaredDistance <= PLAYER_BOX_FAST_SKIP_DISTANCE_SQR;
    }

    /**
     * Maps the 3x3x3 player exclusion decision onto the threshold compared in
     * {@code NaturalSpawner#isRightDistanceToPlayerAndSpawnPoint} ({@code squaredDistance <= threshold}).
     *
     * <p>Returning {@link Double#POSITIVE_INFINITY} forces {@code squaredDistance <= threshold} to evaluate
     * to {@code true} (blocking the spawn), while returning {@link Double#NEGATIVE_INFINITY} forces it to
     * evaluate to {@code false} for all finite distances so vanilla's world-spawn and chunk checks run next.
     */
    public static double resolveExclusionThresholdSqr(boolean blocked) {
        return blocked ? Double.POSITIVE_INFINITY : Double.NEGATIVE_INFINITY;
    }

    /**
     * Returns {@code true} if the candidate spawn block {@code (spawnX, spawnY, spawnZ)} lies inside
     * the 3x3x3 block box centered on {@code (playerBlockX, playerBlockY, playerBlockZ)}.
     */
    public static boolean isInsidePlayerExclusionBox(
            int spawnX,
            int spawnY,
            int spawnZ,
            int playerBlockX,
            int playerBlockY,
            int playerBlockZ
    ) {
        return Math.abs(spawnX - playerBlockX) <= PLAYER_EXCLUSION_HALF_EXTENT
                && Math.abs(spawnY - playerBlockY) <= PLAYER_EXCLUSION_HALF_EXTENT
                && Math.abs(spawnZ - playerBlockZ) <= PLAYER_EXCLUSION_HALF_EXTENT;
    }
}
