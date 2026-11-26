package com.encantation.mixin;

import com.encantation.bloodmoon.BloodMoonHelper;
import com.encantation.bloodmoon.BloodMoonManager;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Arrays;

@Mixin(ServerChunkCache.class)
public abstract class ServerChunkCacheMixin {
    @Shadow
    @Final
    ServerLevel level;

    @Unique
    private static final MobCategory[] ENCANTATION$HOSTILE_CATEGORIES = Arrays.stream(MobCategory.values())
            .filter(category -> category != MobCategory.MISC && !category.isFriendly())
            .toArray(MobCategory[]::new);

    @Unique
    private boolean encantation$bloodMoonActiveThisTick;

    @Unique
    private boolean encantation$hostileCapReachedThisTick;

    @WrapMethod(method = "tickChunks")
    private void encantation$scopeBloodMoonTickChunks(Operation<Void> original) {
        boolean active = BloodMoonManager.isBloodMoonActive(this.level);
        this.encantation$bloodMoonActiveThisTick = active;
        this.encantation$hostileCapReachedThisTick = false;
        if (!active) {
            original.call();
            return;
        }
        boolean previous = BloodMoonManager.enterBloodMoonSpawnScope(true);
        try {
            original.call();
        } finally {
            this.encantation$bloodMoonActiveThisTick = false;
            this.encantation$hostileCapReachedThisTick = false;
            BloodMoonManager.exitBloodMoonSpawnScope(previous);
        }
    }

    @WrapOperation(
            method = "tickChunks",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/NaturalSpawner;spawnForChunk(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/LevelChunk;Lnet/minecraft/world/level/NaturalSpawner$SpawnState;ZZZ)V"
            )
    )
    private void encantation$doubleMonsterSpawnsOnBloodMoon(
            ServerLevel level,
            LevelChunk chunk,
            NaturalSpawner.SpawnState spawnState,
            boolean spawnFriendlies,
            boolean spawnMonsters,
            boolean forcedDespawn,
            Operation<Void> original
    ) {
        original.call(level, chunk, spawnState, spawnFriendlies, spawnMonsters, forcedDespawn);
        if (this.encantation$bloodMoonActiveThisTick
                && spawnMonsters
                && !this.encantation$hostileCapReachedThisTick) {
            if (encantation$hasHostileGlobalCapacity(spawnState)) {
                // Run a second hostile-only pass so spawn rate doubles alongside the 2x hostile mob cap.
                original.call(level, chunk, spawnState, false, true, false);
            } else {
                // Mob counts only increase within tickChunks, so remaining chunks cannot spawn more hostiles.
                this.encantation$hostileCapReachedThisTick = true;
            }
        }
    }

    @Unique
    private static boolean encantation$hasHostileGlobalCapacity(NaturalSpawner.SpawnState spawnState) {
        int spawnableChunks = spawnState.getSpawnableChunkCount();
        Object2IntMap<MobCategory> counts = spawnState.getMobCategoryCounts();
        for (MobCategory category : ENCANTATION$HOSTILE_CATEGORIES) {
            int scaledCap = BloodMoonHelper.scaledHostileGlobalCap(
                    category.getMaxInstancesPerChunk(),
                    spawnableChunks
            );
            if (counts.getInt(category) < scaledCap) {
                return true;
            }
        }
        return false;
    }
}
