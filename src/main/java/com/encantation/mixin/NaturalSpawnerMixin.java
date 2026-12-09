package com.encantation.mixin;

import com.encantation.config.EncantationConfig;
import com.encantation.spawning.SpawnExclusionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(NaturalSpawner.class)
public abstract class NaturalSpawnerMixin {
    @ModifyConstant(
            method = "isRightDistanceToPlayerAndSpawnPoint",
            constant = @Constant(doubleValue = 576.0D)
    )
    private static double encantation$useCompactPlayerExclusionBox(
            double originalThresholdSqr,
            ServerLevel level,
            ChunkAccess chunk,
            BlockPos.MutableBlockPos pos,
            double squaredDistance
    ) {
        if (!EncantationConfig.getLocalCompactPlayerSpawnExclusionEnabled()) {
            return originalThresholdSqr;
        }

        if (SpawnExclusionHelper.shouldCheckPlayerExclusionBox(squaredDistance)) {
            int spawnX = pos.getX();
            int spawnY = pos.getY();
            int spawnZ = pos.getZ();

            for (ServerPlayer player : level.players()) {
                if (player.isSpectator()) {
                    continue;
                }
                if (SpawnExclusionHelper.isInsidePlayerExclusionBox(
                        spawnX, spawnY, spawnZ,
                        player.getBlockX(), player.getBlockY(), player.getBlockZ()
                )) {
                    return SpawnExclusionHelper.resolveExclusionThresholdSqr(true);
                }
            }
        }

        return SpawnExclusionHelper.resolveExclusionThresholdSqr(false);
    }
}
