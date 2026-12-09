package com.encantation.client.render;

import com.encantation.network.SyncSpawnAnimationPayload;
import com.encantation.registry.ModAttachments;
import com.encantation.spawning.SpawnAnimationHelper;
import com.encantation.spawning.SpawnAnimationMath;
import com.encantation.spawning.SpawnAnimationState;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Client-side visual emergence controller: applies balanced {@link PoseStack} depth-masked vertical
 * emergence + clawing shudder in {@link RenderLivingEvent.Pre} / {@link RenderLivingEvent.Post},
 * emits footprint-matched {@link ParticleTypes#BLOCK} rings/bursts, and fades ground shadow opacity.
 */
public final class SpawnAnimationClientHandler {
    private static final Deque<LivingEntity> PUSHED_ENTITIES = new ArrayDeque<>();

    private SpawnAnimationClientHandler() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(SpawnAnimationClientHandler::onEntityTickPost);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, SpawnAnimationClientHandler::onRenderLivingPre);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, SpawnAnimationClientHandler::onRenderLivingPost);
    }

    public static void clearTransientState() {
        PUSHED_ENTITIES.clear();
    }

    public static void onSyncPayload(SyncSpawnAnimationPayload payload) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null) {
            return;
        }
        Entity entity = level.getEntity(payload.entityId());
        if (!(entity instanceof Mob mob)) {
            return;
        }

        if (payload.active()) {
            SpawnAnimationState state = mob.getData(ModAttachments.SPAWN_ANIMATION);
            boolean freshStart = !state.isActive() && payload.elapsedTicks() == 0;
            state.applyClientSync(payload.elapsedTicks(), payload.totalTicks(), payload.groundPos());
            if (freshStart) {
                spawnFootprintParticles(level, mob, payload.groundPos(), false);
            }
        } else {
            mob.removeData(ModAttachments.SPAWN_ANIMATION);
            if (payload.completedBurst()) {
                spawnFootprintParticles(level, mob, payload.groundPos(), true);
            }
        }
    }

    private static void onEntityTickPost(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof Mob mob)
                || !mob.level().isClientSide()
                || !mob.hasData(ModAttachments.SPAWN_ANIMATION)) {
            return;
        }

        SpawnAnimationState state = mob.getData(ModAttachments.SPAWN_ANIMATION);
        if (!state.isActive()) {
            mob.removeData(ModAttachments.SPAWN_ANIMATION);
            return;
        }

        int elapsed = state.incrementElapsed();
        int total = state.totalTicks();

        if (mob.level() instanceof ClientLevel clientLevel
                && SpawnAnimationMath.shouldSpawnTickParticles(elapsed, total)) {
            spawnFootprintParticles(clientLevel, mob, state.groundPos(), false);
        }

        // Safety fallback in case a server clear packet was ever missed.
        if (elapsed > total + SpawnAnimationMath.CLIENT_STALE_GRACE_TICKS) {
            mob.removeData(ModAttachments.SPAWN_ANIMATION);
        }
    }

    private static void onRenderLivingPre(RenderLivingEvent.Pre<?, ?> event) {
        LivingEntity entity = event.getEntity();
        Mob root = SpawnAnimationHelper.findEmergingRoot(entity);
        if (root == null) {
            return;
        }

        SpawnAnimationState state = root.getData(ModAttachments.SPAWN_ANIMATION);
        float partialTick = event.getPartialTick();
        float progress = SpawnAnimationMath.computeProgress(state.elapsedTicks(), state.totalTicks(), partialTick);
        if (progress >= 1.0F) {
            return;
        }

        float eased = SpawnAnimationMath.easeOutCubic(progress);
        float stackHeight = SpawnAnimationHelper.computeStackHeight(root);
        float verticalOffset = SpawnAnimationMath.computeVerticalOffset(stackHeight, eased);
        int rootId = root.getId();
        float shudderX = SpawnAnimationMath.computeShudderX(state.elapsedTicks(), partialTick, progress, rootId);
        float shudderZ = SpawnAnimationMath.computeShudderZ(state.elapsedTicks(), partialTick, progress, rootId);
        float rollDeg = SpawnAnimationMath.computeRollDegrees(state.elapsedTicks(), partialTick, progress, rootId);
        float pitchDeg = SpawnAnimationMath.computePitchDegrees(state.elapsedTicks(), partialTick, progress, rootId);

        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        poseStack.translate(shudderX, verticalOffset, shudderZ);
        if (rollDeg != 0.0F || pitchDeg != 0.0F) {
            double pivotOffsetY = entity != root ? entity.getY() - root.getY() : 0.0D;
            if (pivotOffsetY != 0.0D) {
                poseStack.translate(0.0D, -pivotOffsetY, 0.0D);
            }
            if (rollDeg != 0.0F) {
                poseStack.mulPose(Axis.ZP.rotationDegrees(rollDeg));
            }
            if (pitchDeg != 0.0F) {
                poseStack.mulPose(Axis.XP.rotationDegrees(pitchDeg));
            }
            if (pivotOffsetY != 0.0D) {
                poseStack.translate(0.0D, pivotOffsetY, 0.0D);
            }
        }
        PUSHED_ENTITIES.push(entity);
    }

    private static void onRenderLivingPost(RenderLivingEvent.Post<?, ?> event) {
        if (!PUSHED_ENTITIES.isEmpty() && PUSHED_ENTITIES.peek() == event.getEntity()) {
            PUSHED_ENTITIES.pop();
            event.getPoseStack().popPose();
        }
    }

    /**
     * Scales entity ground shadow opacity smoothly from {@code 0} to {@code 1} as the mob surfaces.
     */
    public static float computeShadowOpacityScale(Entity entity, float partialTick) {
        Mob root = SpawnAnimationHelper.findEmergingRoot(entity);
        if (root == null) {
            return 1.0F;
        }
        SpawnAnimationState state = root.getData(ModAttachments.SPAWN_ANIMATION);
        float progress = SpawnAnimationMath.computeProgress(state.elapsedTicks(), state.totalTicks(), partialTick);
        return SpawnAnimationMath.easeOutCubic(progress);
    }

    private static void spawnFootprintParticles(
            ClientLevel level,
            Mob mob,
            BlockPos groundPos,
            boolean completionBurst
    ) {
        BlockPos effectivePos = groundPos;
        BlockState groundState = level.isLoaded(effectivePos) ? level.getBlockState(effectivePos) : null;
        if (groundState == null || groundState.isAir()) {
            effectivePos = mob.blockPosition().below();
            if (!level.isLoaded(effectivePos)) {
                return;
            }
            groundState = level.getBlockState(effectivePos);
            if (groundState.isAir()) {
                return;
            }
        }

        BlockParticleOption option = new BlockParticleOption(ParticleTypes.BLOCK, groundState);
        RandomSource random = level.random;
        float bbWidth = mob.getBbWidth();
        int count = completionBurst
                ? SpawnAnimationMath.computeCompletionParticleCount(bbWidth)
                : SpawnAnimationMath.computePeriodicParticleCount(bbWidth);

        double centerX = mob.getX();
        double surfaceY = effectivePos.getY() + 1.02D;
        double centerZ = mob.getZ();
        double angleStep = (Math.PI * 2.0D) / (double) count;
        double baseAngleOffset = random.nextDouble() * Math.PI * 2.0D;

        for (int i = 0; i < count; i++) {
            double angle = baseAngleOffset + i * angleStep + (random.nextDouble() - 0.5D) * angleStep * 0.65D;
            float radius = completionBurst
                    ? SpawnAnimationMath.sampleCompletionBurstRadius(bbWidth, random.nextFloat())
                    : SpawnAnimationMath.samplePeriodicRingRadius(bbWidth, random.nextFloat());
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);

            double px = centerX + cos * radius;
            double py = surfaceY + random.nextDouble() * 0.06D;
            double pz = centerZ + sin * radius;

            double outwardSpeed = completionBurst
                    ? 0.06D + random.nextDouble() * 0.07D
                    : 0.035D + random.nextDouble() * 0.04D;
            double vy = completionBurst
                    ? 0.12D + random.nextDouble() * 0.12D
                    : 0.08D + random.nextDouble() * 0.09D;

            level.addParticle(option, px, py, pz, cos * outwardSpeed, vy, sin * outwardSpeed);
        }
    }
}
