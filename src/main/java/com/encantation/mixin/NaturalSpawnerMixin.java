package com.encantation.mixin;

import com.encantation.config.EncantationConfig;
import com.encantation.spawning.SpawnExclusionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(NaturalSpawner.class)
public abstract class NaturalSpawnerMixin {
    @Inject(method = "isRightDistanceToPlayerAndSpawnPoint", at = @At("HEAD"), cancellable = true)
    private static void encantation$useCompactPlayerExclusionBox(
            ServerLevel level,
            ChunkAccess chunk,
            BlockPos.MutableBlockPos pos,
            double distance,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (!EncantationConfig.getLocalCompactPlayerSpawnExclusionEnabled()) {
            return;
        }

        int spawnX = pos.getX();
        int spawnY = pos.getY();
        int spawnZ = pos.getZ();

        if (distance <= SpawnExclusionHelper.PLAYER_BOX_FAST_SKIP_DISTANCE_SQR) {
            for (ServerPlayer player : level.players()) {
                if (player.isSpectator()) {
                    continue;
                }
                BlockPos playerPos = player.blockPosition();
                if (SpawnExclusionHelper.isInsidePlayerExclusionBox(
                        spawnX, spawnY, spawnZ,
                        playerPos.getX(), playerPos.getY(), playerPos.getZ()
                )) {
                    cir.setReturnValue(false);
                    return;
                }
            }
        }

        ChunkPos chunkPos = chunk.getPos();
        boolean sameChunk = (spawnX >> 4) == chunkPos.x && (spawnZ >> 4) == chunkPos.z;
        cir.setReturnValue(sameChunk || level.isNaturalSpawningAllowed(pos));
    }
}
