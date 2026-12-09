package com.encantation.spawning;

import com.encantation.config.EncantationConfig;
import com.encantation.network.EncantationNetwork;
import com.encantation.network.SyncSpawnAnimationPayload;
import com.encantation.registry.ModAttachments;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * Server-side lifecycle controller for data-driven ground-emerging natural mob spawn animations.
 */
public final class SpawnAnimationEvents {
    private SpawnAnimationEvents() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, SpawnAnimationEvents::onFinalizeSpawn);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, SpawnAnimationEvents::onEntityJoinLevel);
        NeoForge.EVENT_BUS.addListener(SpawnAnimationEvents::onStartTracking);
        NeoForge.EVENT_BUS.addListener(SpawnAnimationEvents::onEntityTickPre);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, SpawnAnimationEvents::onLivingIncomingDamage);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, SpawnAnimationEvents::onLivingChangeTarget);
    }

    /**
     * Marks strictly fresh {@link MobSpawnType#NATURAL} spawns so activation can occur right after
     * {@code Mob#finalizeSpawn} completes (when Slime size, baby state, and jockey passengers are finalized)
     * without ever firing on chunk reloads or other spawn types.
     */
    private static void onFinalizeSpawn(FinalizeSpawnEvent event) {
        if (event.isSpawnCancelled()
                || event.getSpawnType() != MobSpawnType.NATURAL
                || !EncantationConfig.getLocalSpawnAnimationsEnabled()) {
            return;
        }
        if (!(event.getLevel() instanceof ServerLevel)) {
            return;
        }
        event.getEntity().getData(ModAttachments.SPAWN_ANIMATION).markPendingNaturalSpawn();
    }

    private static void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (event.loadedFromDisk()
                || !(event.getLevel() instanceof ServerLevel serverLevel)
                || !(event.getEntity() instanceof Mob mob)
                || !mob.hasData(ModAttachments.SPAWN_ANIMATION)) {
            return;
        }

        SpawnAnimationState state = mob.getData(ModAttachments.SPAWN_ANIMATION);
        if (!state.consumePendingNaturalSpawn()) {
            return;
        }

        if (!canStartEmergence(serverLevel, mob)) {
            mob.removeData(ModAttachments.SPAWN_ANIMATION);
            return;
        }

        BlockPos groundPos = mob.blockPosition().below();
        int totalTicks = SpawnAnimationHelper.computeDurationTicks(mob, serverLevel.random);
        state.start(totalTicks, groundPos);

        lockMobPhysicsAndAi(mob);
        playDigSound(serverLevel, mob, groundPos, true, 0.42F);
        EncantationNetwork.sendToTrackingEntity(mob, SyncSpawnAnimationPayload.active(mob, state));
    }

    private static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer
                && event.getTarget() instanceof Mob mob
                && mob.hasData(ModAttachments.SPAWN_ANIMATION)) {
            SpawnAnimationState state = mob.getData(ModAttachments.SPAWN_ANIMATION);
            if (state.isActive()) {
                EncantationNetwork.sendToPlayer(serverPlayer, SyncSpawnAnimationPayload.active(mob, state));
            }
        }
    }

    private static void onEntityTickPre(EntityTickEvent.Pre event) {
        if (!(event.getEntity() instanceof Mob mob)
                || mob.level().isClientSide()
                || !mob.hasData(ModAttachments.SPAWN_ANIMATION)) {
            return;
        }

        SpawnAnimationState state = mob.getData(ModAttachments.SPAWN_ANIMATION);
        if (!state.isActive()) {
            if (!state.hasPendingNaturalSpawn()) {
                mob.removeData(ModAttachments.SPAWN_ANIMATION);
            }
            return;
        }

        ServerLevel serverLevel = (ServerLevel) mob.level();
        BlockPos groundPos = state.groundPos();

        // Abort immediately if the mob died, mounted something, entered fluid (water-flushing farms),
        // or the supporting solid block was broken beneath it.
        if (!mob.isAlive()
                || mob.isRemoved()
                || mob.isPassenger()
                || mob.isInWater()
                || mob.isInLava()
                || !SpawnAnimationHelper.isValidGround(serverLevel, groundPos, mob)) {
            finishOrAbort(serverLevel, mob, groundPos, false);
            return;
        }

        lockMobPhysicsAndAi(mob);

        int elapsed = state.incrementElapsed();
        int total = state.totalTicks();

        if (elapsed >= total) {
            finishOrAbort(serverLevel, mob, groundPos, true);
            return;
        }

        if (SpawnAnimationMath.shouldPlayMidSound(elapsed, total)) {
            playDigSound(serverLevel, mob, groundPos, false, 0.32F);
        }
    }

    private static void onLivingIncomingDamage(LivingIncomingDamageEvent event) {
        if (!EncantationConfig.getLocalSpawnAnimationInvulnerable()) {
            return;
        }
        if (event.getEntity() instanceof Mob mob
                && !mob.level().isClientSide()
                && !event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                && SpawnAnimationHelper.isEmergingOrRidingEmerging(mob)) {
            event.setCanceled(true);
        }
    }

    private static void onLivingChangeTarget(LivingChangeTargetEvent event) {
        if (event.getEntity() instanceof Mob mob
                && !mob.level().isClientSide()
                && event.getNewAboutToBeSetTarget() != null
                && SpawnAnimationHelper.isEmergingOrRidingEmerging(mob)) {
            event.setNewAboutToBeSetTarget(null);
        }
    }

    private static boolean canStartEmergence(ServerLevel level, Mob mob) {
        if (!EncantationConfig.getLocalSpawnAnimationsEnabled()) {
            return false;
        }
        if (!mob.isAlive() || mob.isPassenger() || mob.isNoAi()) {
            return false;
        }
        if (mob.isInWater() || mob.isInLava()) {
            return false;
        }
        if (!SpawnAnimationHelper.isEligibleEntity(mob)) {
            return false;
        }
        BlockPos groundPos = mob.blockPosition().below();
        if (!SpawnAnimationHelper.isValidGround(level, groundPos, mob)) {
            return false;
        }
        return hasNearbyNonSpectatorPlayer(level, mob.getX(), mob.getY(), mob.getZ());
    }

    private static boolean hasNearbyNonSpectatorPlayer(ServerLevel level, double x, double y, double z) {
        double maxRange = EncantationConfig.getLocalSpawnAnimationPlayerRange();
        double maxDistSqr = maxRange * maxRange;
        for (ServerPlayer player : level.players()) {
            if (!player.isSpectator() && player.distanceToSqr(x, y, z) <= maxDistSqr) {
                return true;
            }
        }
        return false;
    }

    private static void lockMobPhysicsAndAi(Mob mob) {
        mob.setDeltaMovement(Vec3.ZERO);
        mob.hasImpulse = false;
        mob.fallDistance = 0.0F;
        if (mob.getTarget() != null) {
            mob.setTarget(null);
        }
        mob.getNavigation().stop();
    }

    private static void finishOrAbort(ServerLevel level, Mob mob, BlockPos groundPos, boolean completed) {
        mob.removeData(ModAttachments.SPAWN_ANIMATION);
        if (completed) {
            playDigSound(level, mob, groundPos, true, 0.50F);
        }
        EncantationNetwork.sendToTrackingEntity(mob, SyncSpawnAnimationPayload.clear(mob, groundPos, completed));
    }

    private static void playDigSound(ServerLevel level, Mob mob, BlockPos groundPos, boolean breakSound, float baseVolume) {
        if (!level.isLoaded(groundPos)) {
            return;
        }
        BlockState groundState = level.getBlockState(groundPos);
        if (groundState.isAir()) {
            return;
        }
        SoundType soundType = groundState.getSoundType(level, groundPos, mob);
        SoundEvent sound = breakSound ? soundType.getBreakSound() : soundType.getStepSound();
        float pitch = 0.55F + level.random.nextFloat() * 0.22F;
        float volume = Math.min(0.65F, baseVolume * soundType.getVolume());
        level.playSound(
                null,
                mob.getX(),
                groundPos.getY() + 1.0D,
                mob.getZ(),
                sound,
                SoundSource.NEUTRAL,
                volume,
                pitch
        );
    }
}
