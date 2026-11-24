package com.encantation.respawn;

import com.encantation.Encantation;
import com.encantation.config.EncantationConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerSetSpawnEvent;

@EventBusSubscriber(modid = Encantation.MODID)
public final class BedRespawnEvents {
    private BedRespawnEvents() {
    }

    @SubscribeEvent
    public static void onPlayerSetSpawn(PlayerSetSpawnEvent event) {
        if (!EncantationConfig.getLocalPreventBedsFromSettingRespawnPoint()) {
            return;
        }
        if (event.isForced()) {
            return;
        }
        BlockPos spawnPos = event.getNewSpawn();
        if (spawnPos == null) {
            return;
        }

        Player player = event.getEntity();
        Level targetLevel = resolveTargetLevel(player, event);
        if (targetLevel == null || !targetLevel.isLoaded(spawnPos)) {
            return;
        }

        BlockState state = targetLevel.getBlockState(spawnPos);
        if (isBedBlock(state, targetLevel, spawnPos, player)) {
            event.setCanceled(true);
        }
    }

    private static Level resolveTargetLevel(Player player, PlayerSetSpawnEvent event) {
        MinecraftServer server = player.getServer();
        if (server != null) {
            ServerLevel level = server.getLevel(event.getSpawnLevel());
            if (level != null) {
                return level;
            }
        }
        Level currentLevel = player.level();
        return currentLevel.dimension().equals(event.getSpawnLevel()) ? currentLevel : null;
    }

    private static boolean isBedBlock(BlockState state, Level level, BlockPos pos, Player player) {
        return state.isBed(level, pos, player)
                || state.getBlock() instanceof BedBlock
                || state.is(BlockTags.BEDS);
    }
}
