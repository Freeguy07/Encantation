package com.encantation.soil;

import com.encantation.config.EncantationConfig;
import com.encantation.registry.ModAttachments;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.neoforged.neoforge.common.FarmlandWaterManager;

import javax.annotation.Nullable;

/**
 * Pure hydration state machine and chunk-attachment helpers for Persistent Soil.
 */
public final class PersistentSoilHelper {
    public static final boolean DEFAULT_ENABLED = true;
    public static final boolean DEFAULT_ADJACENT_WATER_HYDRATION_ONLY = true;

    /**
     * Duration that hydrated farmland remains at maximum moisture without nearby water or rain:
     * 1/8th of a standard 24,000-tick Minecraft day (2.5 real-world minutes).
     */
    public static final long HYDRATION_DURATION_TICKS = 3000L;

    /**
     * Reduced horizontal water-hydration radius (1 block -> 3x2x3 scan vs vanilla's 4 blocks / 9x2x9).
     */
    public static final int WATER_HYDRATION_HORIZONTAL_RADIUS = 1;
    public static final int WATER_HYDRATION_VERTICAL_UP = 1;

    private PersistentSoilHelper() {
    }

    /**
     * Returns {@code true} if an offset from a farmland block falls within the nerfed adjacent
     * water-hydration bounds ({@code 3x2x3}: 1-block horizontal radius, same Y and 1 block above).
     */
    public static boolean isWithinAdjacentWaterRange(int dx, int dy, int dz) {
        return Math.abs(dx) <= WATER_HYDRATION_HORIZONTAL_RADIUS
                && Math.abs(dz) <= WATER_HYDRATION_HORIZONTAL_RADIUS
                && dy >= 0
                && dy <= WATER_HYDRATION_VERTICAL_UP;
    }

    public static boolean isWithinAdjacentWaterRange(BlockPos farmlandPos, BlockPos waterPos) {
        return isWithinAdjacentWaterRange(
                waterPos.getX() - farmlandPos.getX(),
                waterPos.getY() - farmlandPos.getY(),
                waterPos.getZ() - farmlandPos.getZ()
        );
    }

    /**
     * Checks whether any immediately adjacent block ({@code pos.offset(-1, 0, -1)} to
     * {@code pos.offset(1, 1, 1)}) hydrates {@code pos} via NeoForge's {@code canBeHydrated} hook
     * (supporting water sources, flowing water, waterlogged blocks, and modded fluids), preserving
     * the {@link FarmlandWaterManager#hasBlockWaterTicket} fallback.
     */
    public static boolean isNearAdjacentWater(LevelReader level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        for (BlockPos checkPos : BlockPos.betweenClosed(
                pos.offset(-WATER_HYDRATION_HORIZONTAL_RADIUS, 0, -WATER_HYDRATION_HORIZONTAL_RADIUS),
                pos.offset(WATER_HYDRATION_HORIZONTAL_RADIUS, WATER_HYDRATION_VERTICAL_UP, WATER_HYDRATION_HORIZONTAL_RADIUS)
        )) {
            if (state.canBeHydrated(level, pos, level.getFluidState(checkPos), checkPos)) {
                return true;
            }
        }
        return FarmlandWaterManager.hasBlockWaterTicket(level, pos);
    }

    public enum MapAction {
        NONE,
        SET_EXPIRY,
        REMOVE_EXPIRY
    }

    public record HydrationTickResult(
            MapAction mapAction,
            long newExpiry,
            boolean setMoistureToMax,
            boolean cancelVanilla
    ) {
    }

    /**
     * Evaluates a {@link FarmBlock} random tick for persistent hydration.
     *
     * @param moisture        current {@link FarmBlock#MOISTURE} value ({@code 0..7})
     * @param nearWaterOrRain {@code true} if the block is near water or being rained on
     * @param trackedExpiry   stored expiration {@code gameTime}, or {@code null} if untracked
     * @param gameTime        current {@link Level#getGameTime()}
     * @param durationTicks   persistent hydration duration in ticks
     */
    public static HydrationTickResult evaluateRandomTick(
            int moisture,
            boolean nearWaterOrRain,
            @Nullable Long trackedExpiry,
            long gameTime,
            long durationTicks
    ) {
        if (durationTicks <= 0L) {
            return new HydrationTickResult(
                    trackedExpiry != null ? MapAction.REMOVE_EXPIRY : MapAction.NONE,
                    0L,
                    false,
                    false
            );
        }

        if (nearWaterOrRain) {
            return new HydrationTickResult(
                    MapAction.SET_EXPIRY,
                    gameTime + durationTicks,
                    moisture < FarmBlock.MAX_MOISTURE,
                    true
            );
        }

        if (trackedExpiry != null) {
            if (gameTime < trackedExpiry) {
                return new HydrationTickResult(
                        MapAction.NONE,
                        trackedExpiry,
                        moisture < FarmBlock.MAX_MOISTURE,
                        true
                );
            }
            return new HydrationTickResult(
                    MapAction.REMOVE_EXPIRY,
                    0L,
                    false,
                    false
            );
        }

        if (moisture >= FarmBlock.MAX_MOISTURE) {
            return new HydrationTickResult(
                    MapAction.SET_EXPIRY,
                    gameTime + durationTicks,
                    false,
                    true
            );
        }

        return new HydrationTickResult(MapAction.NONE, 0L, false, false);
    }

    /**
     * Handles {@link FarmBlock#randomTick} when Persistent Soil is enabled.
     *
     * @return {@code true} if vanilla drying/hydration logic should be canceled
     */
    public static boolean handleRandomTick(
            BlockState state,
            ServerLevel level,
            BlockPos pos,
            boolean nearWaterOrRain
    ) {
        if (!EncantationConfig.getLocalPersistentSoilEnabled() || !state.is(Blocks.FARMLAND)) {
            return false;
        }

        LevelChunk chunk = getLoadedChunk(level, pos);
        if (chunk == null) {
            return false;
        }

        FarmlandHydrationData existing = chunk.getExistingDataOrNull(ModAttachments.FARMLAND_HYDRATION);
        Long trackedExpiry = existing != null ? existing.getExpiry(pos) : null;

        int moisture = state.getValue(FarmBlock.MOISTURE);
        HydrationTickResult result = evaluateRandomTick(
                moisture,
                nearWaterOrRain,
                trackedExpiry,
                level.getGameTime(),
                HYDRATION_DURATION_TICKS
        );

        switch (result.mapAction()) {
            case SET_EXPIRY -> {
                FarmlandHydrationData data = existing != null
                        ? existing
                        : chunk.getData(ModAttachments.FARMLAND_HYDRATION);
                if (data.setExpiry(pos, result.newExpiry())) {
                    chunk.setUnsaved(true);
                }
            }
            case REMOVE_EXPIRY -> removeEntry(chunk, existing, pos);
            case NONE -> {
            }
        }

        if (result.setMoistureToMax()) {
            level.setBlock(pos, state.setValue(FarmBlock.MOISTURE, FarmBlock.MAX_MOISTURE), 2);
        }

        return result.cancelVanilla();
    }

    public static long computeHydrationExpiry(long gameTime, long durationTicks) {
        return gameTime + durationTicks;
    }

    /**
     * Hydrates a {@link Blocks#FARMLAND} block to {@link FarmBlock#MAX_MOISTURE} and, when
     * Persistent Soil is enabled, refreshes its chunk-level expiration timestamp so it stays
     * hydrated for the full {@link #HYDRATION_DURATION_TICKS} duration.
     *
     * @return {@code true} if {@code pos} was a loaded farmland block and was hydrated/refreshed
     */
    public static boolean hydrateFarmland(ServerLevel level, BlockPos pos) {
        LevelChunk chunk = getLoadedChunk(level, pos);
        if (chunk == null) {
            return false;
        }
        BlockState state = chunk.getBlockState(pos);
        if (!state.is(Blocks.FARMLAND)) {
            return false;
        }
        if (state.getValue(FarmBlock.MOISTURE) < FarmBlock.MAX_MOISTURE) {
            level.setBlock(pos, state.setValue(FarmBlock.MOISTURE, FarmBlock.MAX_MOISTURE), 2);
        }
        if (EncantationConfig.getLocalPersistentSoilEnabled() && HYDRATION_DURATION_TICKS > 0L) {
            FarmlandHydrationData data = chunk.getData(ModAttachments.FARMLAND_HYDRATION);
            if (data.setExpiry(pos, computeHydrationExpiry(level.getGameTime(), HYDRATION_DURATION_TICKS))) {
                chunk.setUnsaved(true);
            }
        }
        return true;
    }

    /**
     * Removes any tracked hydration entry for {@code pos} from its loaded chunk without triggering
     * chunk loads or allocating an attachment on empty chunks.
     */
    public static void clearHydration(Level level, BlockPos pos) {
        if (level.isClientSide()) {
            return;
        }
        LevelChunk chunk = getLoadedChunk(level, pos);
        if (chunk == null) {
            return;
        }
        FarmlandHydrationData existing = chunk.getExistingDataOrNull(ModAttachments.FARMLAND_HYDRATION);
        if (existing != null) {
            removeEntry(chunk, existing, pos);
        }
    }

    private static void removeEntry(LevelChunk chunk, @Nullable FarmlandHydrationData data, BlockPos pos) {
        if (data == null || !data.remove(pos)) {
            return;
        }
        if (data.isEmpty()) {
            chunk.removeData(ModAttachments.FARMLAND_HYDRATION);
        } else {
            chunk.setUnsaved(true);
        }
    }

    @Nullable
    private static LevelChunk getLoadedChunk(Level level, BlockPos pos) {
        if (level.getChunk(
                SectionPos.blockToSectionCoord(pos.getX()),
                SectionPos.blockToSectionCoord(pos.getZ()),
                ChunkStatus.FULL,
                false
        ) instanceof LevelChunk levelChunk) {
            return levelChunk;
        }
        return null;
    }
}
