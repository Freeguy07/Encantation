package com.encantation.sleep;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

public final class SleepNightmareManager {
    private static final int MAX_SPAWN_SEARCH_RADIUS = 3;
    private static final double MIN_PREFERRED_PLAYER_DISTANCE_SQR = 1.2D * 1.2D;
    private static final int[] SPAWN_Y_OFFSETS = {0, 1, -1};

    // Max perimeter cells at radius 3 around a 2-block bed: 2 * ((2*3 + 1) + (2*3 + 2)) - 4 = 26.
    private static final int MAX_RING_CANDIDATES = 32;

    private SleepNightmareManager() {
    }

    /**
     * Evaluates a single sleeping player for a nightmare before night skip occurs.
     * If triggered, wakes only this player (naturally preventing night skip if required
     * by playersSleepingPercentage), spawns a bowless melee skeleton nearby, and plays
     * a random cave sound.
     */
    public static boolean tryTriggerNightmare(ServerLevel level, ServerPlayer player) {
        if (level.getDifficulty() == Difficulty.PEACEFUL || !player.isSleeping() || player.isSpectator()) {
            return false;
        }

        // Roll first: ~46% of rolls (>= 0.54) can never trigger at any light level, skipping all block/light queries.
        // For rolls < 0.54, compute the exact light threshold so the scan can short-circuit on the first dark block.
        int triggerLightThreshold = SleepNightmareHelper.maxLightLevelForRoll(level.random.nextDouble());
        if (triggerLightThreshold < 0) {
            return false;
        }

        BlockPos headPos = player.getSleepingPos().orElse(player.blockPosition());
        BlockState headState = level.getBlockState(headPos);
        BlockPos footPos = resolveConnectedBedPos(headPos, headState);

        if (!hasSurroundingLightAtOrBelow(level, headPos, footPos, triggerLightThreshold)) {
            return false;
        }

        // Wake only this player and immediately update ServerLevel's sleep status so night does not skip
        // if this player's wake-up drops active sleepers below playersSleepingPercentage.
        player.stopSleepInBed(true, true);

        spawnNightmareSkeleton(level, player, headPos, footPos, headState);
        playNightmareCaveSound(level, player);
        return true;
    }

    public static int findLowestSurroundingLight(ServerLevel level, BlockPos headPos, @Nullable BlockPos footPos) {
        return scanLowestSurroundingLight(level, headPos, footPos, 0);
    }

    private static boolean hasSurroundingLightAtOrBelow(
            ServerLevel level,
            BlockPos headPos,
            @Nullable BlockPos footPos,
            int triggerLightThreshold
    ) {
        return scanLowestSurroundingLight(level, headPos, footPos, triggerLightThreshold) <= triggerLightThreshold;
    }

    /**
     * Zero-allocation 1-block radius light scan around the bed with chunk lookup caching
     * and early termination once light reaches {@code stopAtOrBelowLight}.
     */
    private static int scanLowestSurroundingLight(
            ServerLevel level,
            BlockPos headPos,
            @Nullable BlockPos footPos,
            int stopAtOrBelowLight
    ) {
        int maxLight = level.getMaxLightLevel();
        int skyDarken = level.isThundering() ? 10 : level.getSkyDarken();
        ServerChunkCache chunkSource = level.getChunkSource();

        int minX;
        int maxX;
        int minZ;
        int maxZ;
        int baseY = headPos.getY();
        if (footPos == null || footPos.equals(headPos)) {
            minX = headPos.getX() - SleepNightmareHelper.LIGHT_SCAN_RADIUS;
            maxX = headPos.getX() + SleepNightmareHelper.LIGHT_SCAN_RADIUS;
            minZ = headPos.getZ() - SleepNightmareHelper.LIGHT_SCAN_RADIUS;
            maxZ = headPos.getZ() + SleepNightmareHelper.LIGHT_SCAN_RADIUS;
        } else {
            minX = Math.min(headPos.getX(), footPos.getX()) - SleepNightmareHelper.LIGHT_SCAN_RADIUS;
            maxX = Math.max(headPos.getX(), footPos.getX()) + SleepNightmareHelper.LIGHT_SCAN_RADIUS;
            minZ = Math.min(headPos.getZ(), footPos.getZ()) - SleepNightmareHelper.LIGHT_SCAN_RADIUS;
            maxZ = Math.max(headPos.getZ(), footPos.getZ()) + SleepNightmareHelper.LIGHT_SCAN_RADIUS;
        }
        int maxY = baseY + SleepNightmareHelper.LIGHT_SCAN_RADIUS;

        int lowest = maxLight;
        boolean foundSample = false;

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int cachedChunkX = Integer.MIN_VALUE;
        int cachedChunkZ = Integer.MIN_VALUE;
        LevelChunk cachedChunk = null;

        for (int x = minX; x <= maxX; x++) {
            int chunkX = SectionPos.blockToSectionCoord(x);
            for (int z = minZ; z <= maxZ; z++) {
                int chunkZ = SectionPos.blockToSectionCoord(z);
                if (chunkX != cachedChunkX || chunkZ != cachedChunkZ) {
                    cachedChunk = chunkSource.getChunkNow(chunkX, chunkZ);
                    cachedChunkX = chunkX;
                    cachedChunkZ = chunkZ;
                }
                if (cachedChunk == null) {
                    continue;
                }

                for (int y = baseY; y <= maxY; y++) {
                    cursor.set(x, y, z);
                    BlockState state = cachedChunk.getBlockState(cursor);
                    if (isOpaqueForLightScan(level, cursor, state, maxLight)) {
                        continue;
                    }
                    int light = level.getMaxLocalRawBrightness(cursor, skyDarken);
                    foundSample = true;
                    if (light < lowest) {
                        lowest = light;
                        if (lowest <= stopAtOrBelowLight) {
                            return lowest;
                        }
                    }
                }
            }
        }

        if (!foundSample) {
            lowest = level.getMaxLocalRawBrightness(headPos, skyDarken);
            if (footPos != null && !footPos.equals(headPos)
                    && chunkSource.getChunkNow(SectionPos.blockToSectionCoord(footPos.getX()), SectionPos.blockToSectionCoord(footPos.getZ())) != null) {
                lowest = Math.min(lowest, level.getMaxLocalRawBrightness(footPos, skyDarken));
            }
        }

        return lowest;
    }

    private static boolean isOpaqueForLightScan(ServerLevel level, BlockPos pos, BlockState state, int maxLight) {
        return state.isSolidRender(level, pos)
                || state.useShapeForLightOcclusion()
                || state.getLightBlock(level, pos) >= maxLight;
    }

    @Nullable
    private static BlockPos resolveConnectedBedPos(BlockPos headPos, BlockState headState) {
        if (headState.getBlock() instanceof BedBlock
                && headState.hasProperty(BedBlock.FACING)
                && headState.hasProperty(BedBlock.PART)) {
            return headPos.relative(BedBlock.getConnectedDirection(headState));
        }
        return null;
    }

    private static void spawnNightmareSkeleton(
            ServerLevel level,
            ServerPlayer player,
            BlockPos headPos,
            @Nullable BlockPos footPos,
            BlockState headState
    ) {
        Vec3 spawnPos = findSkeletonSpawnPosition(level, player, headPos, footPos, headState);

        Skeleton skeleton = EntityType.SKELETON.create(level);
        if (skeleton == null) {
            return;
        }

        double dx = player.getX() - spawnPos.x;
        double dz = player.getZ() - spawnPos.z;
        float yaw = (dx * dx + dz * dz) > 1.0E-4D
                ? (float) (Mth.atan2(dz, dx) * (180.0D / Math.PI)) - 90.0F
                : level.random.nextFloat() * 360.0F;

        skeleton.moveTo(spawnPos.x, spawnPos.y, spawnPos.z, yaw, 0.0F);
        skeleton.setYHeadRot(yaw);
        skeleton.setYBodyRot(yaw);

        skeleton.finalizeSpawn(
                level,
                level.getCurrentDifficultyAt(BlockPos.containing(spawnPos)),
                MobSpawnType.EVENT,
                null
        );

        // Remove any bow so AbstractSkeleton.reassessWeaponGoal() switches to melee AI.
        skeleton.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        if (skeleton.getOffhandItem().getItem() instanceof BowItem) {
            skeleton.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        }

        if (!player.isCreative() && !player.isSpectator()) {
            skeleton.setTarget(player);
        }

        level.addFreshEntity(skeleton);
    }

    private static Vec3 findSkeletonSpawnPosition(
            ServerLevel level,
            ServerPlayer player,
            BlockPos headPos,
            @Nullable BlockPos footPos,
            BlockState headState
    ) {
        int bedMinX = footPos != null ? Math.min(headPos.getX(), footPos.getX()) : headPos.getX();
        int bedMaxX = footPos != null ? Math.max(headPos.getX(), footPos.getX()) : headPos.getX();
        int bedMinZ = footPos != null ? Math.min(headPos.getZ(), footPos.getZ()) : headPos.getZ();
        int bedMaxZ = footPos != null ? Math.max(headPos.getZ(), footPos.getZ()) : headPos.getZ();
        int baseY = headPos.getY();

        double playerX = player.getX();
        double playerZ = player.getZ();
        ServerChunkCache chunkSource = level.getChunkSource();

        // Reusable primitive coordinate buffers and mutable BlockPos avoid HashSet/List/BlockPos allocations.
        int[] xs = new int[MAX_RING_CANDIDATES];
        int[] zs = new int[MAX_RING_CANDIDATES];
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos below = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos above = new BlockPos.MutableBlockPos();

        boolean hasFallback = false;
        int fallbackX = 0;
        int fallbackY = 0;
        int fallbackZ = 0;

        for (int radius = 1; radius <= MAX_SPAWN_SEARCH_RADIUS; radius++) {
            int count = fillPerimeterRing(bedMinX, bedMaxX, bedMinZ, bedMaxZ, radius, xs, zs);
            for (int dy : SPAWN_Y_OFFSETS) {
                int y = baseY + dy;
                shufflePairs(xs, zs, count, level.random);

                for (int i = 0; i < count; i++) {
                    int x = xs[i];
                    int z = zs[i];
                    if (!isValidSkeletonSpawn(level, chunkSource, pos, below, above, x, y, z)) {
                        continue;
                    }
                    double cx = x + 0.5D;
                    double cz = z + 0.5D;
                    double dpx = cx - playerX;
                    double dpz = cz - playerZ;
                    if (dpx * dpx + dpz * dpz >= MIN_PREFERRED_PLAYER_DISTANCE_SQR) {
                        return new Vec3(cx, y, cz);
                    }
                    if (!hasFallback) {
                        hasFallback = true;
                        fallbackX = x;
                        fallbackY = y;
                        fallbackZ = z;
                    }
                }
            }
        }

        if (hasFallback) {
            return new Vec3(fallbackX + 0.5D, fallbackY, fallbackZ + 0.5D);
        }

        if (headState.hasProperty(BedBlock.FACING)) {
            Direction facing = headState.getValue(BedBlock.FACING);
            Optional<Vec3> standUp = BedBlock.findStandUpPosition(
                    EntityType.SKELETON,
                    level,
                    headPos,
                    facing,
                    player.getYRot()
            );
            if (standUp.isPresent()) {
                return standUp.get();
            }
        }

        return new Vec3(headPos.getX() + 0.5D, headPos.getY() + 0.6D, headPos.getZ() + 0.5D);
    }

    /**
     * Fills the exact Chebyshev-distance-{@code radius} perimeter around the bed rectangle
     * {@code [bedMinX..bedMaxX] x [bedMinZ..bedMaxZ]} with zero duplicates and zero heap allocations.
     */
    static int fillPerimeterRing(int bedMinX, int bedMaxX, int bedMinZ, int bedMaxZ, int radius, int[] outX, int[] outZ) {
        int minX = bedMinX - radius;
        int maxX = bedMaxX + radius;
        int minZ = bedMinZ - radius;
        int maxZ = bedMaxZ + radius;
        int count = 0;

        for (int x = minX; x <= maxX; x++) {
            outX[count] = x;
            outZ[count] = minZ;
            count++;
            outX[count] = x;
            outZ[count] = maxZ;
            count++;
        }
        for (int z = minZ + 1; z < maxZ; z++) {
            outX[count] = minX;
            outZ[count] = z;
            count++;
            outX[count] = maxX;
            outZ[count] = z;
            count++;
        }
        return count;
    }

    private static boolean isValidSkeletonSpawn(
            ServerLevel level,
            ServerChunkCache chunkSource,
            BlockPos.MutableBlockPos pos,
            BlockPos.MutableBlockPos below,
            BlockPos.MutableBlockPos above,
            int x,
            int y,
            int z
    ) {
        LevelChunk chunk = chunkSource.getChunkNow(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z));
        if (chunk == null) {
            return false;
        }

        pos.set(x, y, z);
        BlockState feetState = chunk.getBlockState(pos);
        if (!feetState.getFluidState().isEmpty()
                || feetState.isCollisionShapeFullBlock(level, pos)
                || EntityType.SKELETON.isBlockDangerous(feetState)) {
            return false;
        }

        above.set(x, y + 1, z);
        BlockState headSpaceState = chunk.getBlockState(above);
        if (!headSpaceState.getFluidState().isEmpty()
                || headSpaceState.isCollisionShapeFullBlock(level, above)) {
            return false;
        }

        below.set(x, y - 1, z);
        BlockState belowState = chunk.getBlockState(below);
        if (belowState.getCollisionShape(level, below).isEmpty()
                || EntityType.SKELETON.isBlockDangerous(belowState)) {
            return false;
        }

        AABB box = EntityType.SKELETON.getSpawnAABB(x + 0.5D, y, z + 0.5D);
        return level.noCollision(box) && !level.containsAnyLiquid(box);
    }

    private static void shufflePairs(int[] xs, int[] zs, int count, RandomSource random) {
        for (int i = count - 1; i > 0; i--) {
            int j = random.nextInt(i + 1);
            int tmpX = xs[i];
            xs[i] = xs[j];
            xs[j] = tmpX;
            int tmpZ = zs[i];
            zs[i] = zs[j];
            zs[j] = tmpZ;
        }
    }

    private static void playNightmareCaveSound(ServerLevel level, ServerPlayer player) {
        level.playSound(
                null,
                player.getX(),
                player.getY(),
                player.getZ(),
                SoundEvents.AMBIENT_CAVE.value(),
                SoundSource.AMBIENT,
                1.0F,
                0.8F + level.random.nextFloat() * 0.2F
        );
    }
}
