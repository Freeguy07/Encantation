package com.encantation.compat;

import com.encantation.config.EncantationConfig;
import com.encantation.rail.CavernsAndChasmsCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.ShearsItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.Tags;

import javax.annotation.Nullable;

/**
 * Emits Caverns &amp; Chasms {@code tin_spark} particles when a player strikes an unbreakable block
 * or a block their currently held tool/weapon cannot harvest (wrong tool type or insufficient tier).
 */
public final class MiningSparksHelper {
    public static final boolean DEFAULT_ENABLED = true;

    private static final int MIN_SPARK_COUNT = 5;
    private static final int MAX_SPARK_COUNT = 8;
    private static final double FACE_NORMAL_NUDGE = 0.03D;
    private static final double FACE_TANGENT_JITTER = 0.04D;
    private static final double MIN_OUTWARD_SPEED = 0.05D;
    private static final double MULTIPLAYER_BROADCAST_RADIUS_SQR = 32.0D * 32.0D;

    private MiningSparksHelper() {
    }

    /**
     * Returns whether {@code stack} represents a mining tool or melee weapon capable of producing
     * impact sparks (excluding bare hands, blocks, consumables, ranged bows, shields, brushes, etc.).
     */
    public static boolean isSparkingTool(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        if (stack.has(DataComponents.TOOL)) {
            return true;
        }
        Item item = stack.getItem();
        if (item instanceof TieredItem
                || item instanceof DiggerItem
                || item instanceof SwordItem
                || item instanceof ShearsItem
                || item instanceof TridentItem
                || item instanceof MaceItem) {
            return true;
        }
        if (stack.is(ItemTags.PICKAXES)
                || stack.is(ItemTags.SHOVELS)
                || stack.is(ItemTags.AXES)
                || stack.is(ItemTags.HOES)
                || stack.is(ItemTags.SWORDS)
                || stack.is(Tags.Items.MINING_TOOL_TOOLS)
                || stack.is(Tags.Items.MELEE_WEAPON_TOOLS)
                || stack.is(Tags.Items.TOOLS_SHEAR)
                || stack.is(Tags.Items.TOOLS_MACE)
                || stack.is(Tags.Items.TOOLS_SPEAR)) {
            return true;
        }
        return stack.canPerformAction(ItemAbilities.PICKAXE_DIG)
                || stack.canPerformAction(ItemAbilities.SHOVEL_DIG)
                || stack.canPerformAction(ItemAbilities.AXE_DIG)
                || stack.canPerformAction(ItemAbilities.HOE_DIG)
                || stack.canPerformAction(ItemAbilities.SWORD_DIG);
    }

    /**
     * Pure predicate determining whether mining sparks should be emitted for a strike.
     */
    public static boolean shouldEmitMiningSparks(
            boolean enabled,
            boolean cavernsAndChasmsLoaded,
            boolean creativeOrSpectator,
            boolean blockIsAir,
            boolean holdingSparkingTool,
            float destroySpeed,
            boolean hasCorrectToolForDrops
    ) {
        if (!enabled || !cavernsAndChasmsLoaded || creativeOrSpectator || blockIsAir || !holdingSparkingTool) {
            return false;
        }
        return destroySpeed < 0.0F || !hasCorrectToolForDrops;
    }

    /**
     * Live world check for whether striking {@code state} at {@code pos} with {@code player}'s main-hand
     * item should emit mining sparks.
     */
    public static boolean shouldEmitMiningSparks(
            @Nullable Level level,
            @Nullable BlockPos pos,
            @Nullable BlockState state,
            @Nullable Player player
    ) {
        if (level == null || pos == null || state == null || player == null) {
            return false;
        }
        if (!EncantationConfig.getLocalCavernsAndChasmsMiningSparksEnabled()
                || !CavernsAndChasmsCompat.isLoaded()
                || player.isCreative()
                || player.isSpectator()
                || state.isAir()
                || !isSparkingTool(player.getMainHandItem())) {
            return false;
        }
        float destroySpeed = state.getDestroySpeed(level, pos);
        if (destroySpeed < 0.0F) {
            return true;
        }
        return !player.hasCorrectToolForDrops(state, level, pos);
    }

    /**
     * Computes the world-space impact origin slightly outside the struck block face.
     * Uses {@code exactHitLocation} when available, otherwise falls back to the center of {@code face}.
     */
    public static Vec3 computeFaceImpactOrigin(BlockPos pos, Direction face, @Nullable Vec3 exactHitLocation) {
        Vec3 normal = faceNormal(face);
        Vec3 base = exactHitLocation != null
                ? exactHitLocation
                : new Vec3(
                        pos.getX() + 0.5D + normal.x * 0.5D,
                        pos.getY() + 0.5D + normal.y * 0.5D,
                        pos.getZ() + 0.5D + normal.z * 0.5D
                );
        return base.add(normal.scale(FACE_NORMAL_NUDGE));
    }

    /**
     * Computes an outward-bouncing velocity vector for a single {@code tin_spark} particle leaving
     * the struck block face. Guaranteed to have a strictly positive outward normal component.
     */
    public static Vec3 computeSparkVelocity(Direction face, RandomSource random) {
        Vec3 normal = faceNormal(face);
        Vec3 tangentU = faceTangentU(face);
        Vec3 tangentV = faceTangentV(face);

        double angle = random.nextDouble() * Mth.TWO_PI;
        double normalSpeed = 0.09D + random.nextDouble() * 0.13D;
        double tangentSpeed = 0.06D + random.nextDouble() * 0.12D;
        double upLoft = switch (face) {
            case DOWN -> 0.0D;
            case UP -> 0.03D + random.nextDouble() * 0.05D;
            default -> 0.04D + random.nextDouble() * 0.06D;
        };

        double jitterU = (random.nextDouble() - 0.5D) * 0.03D;
        double jitterV = (random.nextDouble() - 0.5D) * 0.03D;

        Vec3 velocity = normal.scale(normalSpeed)
                .add(tangentU.scale(Math.cos(angle) * tangentSpeed + jitterU))
                .add(tangentV.scale(Math.sin(angle) * tangentSpeed + jitterV))
                .add(0.0D, upLoft, 0.0D);

        double outward = velocity.dot(normal);
        if (outward < MIN_OUTWARD_SPEED) {
            velocity = velocity.add(normal.scale(MIN_OUTWARD_SPEED - outward));
        }
        return velocity;
    }

    /**
     * Emits local client-side {@code tin_spark} particles if the strike qualifies.
     */
    public static void tryEmitClientMiningSparks(
            @Nullable Level level,
            @Nullable BlockPos pos,
            @Nullable Direction face,
            @Nullable Player player,
            @Nullable Vec3 exactHitLocation
    ) {
        if (level == null || !level.isClientSide || pos == null || face == null || player == null) {
            return;
        }
        BlockState state = level.getBlockState(pos);
        if (!shouldEmitMiningSparks(level, pos, state, player)) {
            return;
        }
        ParticleOptions spark = CavernsAndChasmsCompat.getTinSparkParticle();
        if (spark == null) {
            return;
        }

        RandomSource random = level.random;
        Vec3 origin = computeFaceImpactOrigin(pos, face, exactHitLocation);
        Vec3 tangentU = faceTangentU(face);
        Vec3 tangentV = faceTangentV(face);
        int count = random.nextIntBetweenInclusive(MIN_SPARK_COUNT, MAX_SPARK_COUNT);

        for (int i = 0; i < count; i++) {
            Vec3 spawnPos = jitterOnFace(origin, tangentU, tangentV, random);
            Vec3 vel = computeSparkVelocity(face, random);
            level.addParticle(spark, spawnPos.x, spawnPos.y, spawnPos.z, vel.x, vel.y, vel.z);
        }
    }

    /**
     * Broadcasts {@code tin_spark} particles to other nearby multiplayer onlookers (excluding the
     * mining player, who already spawned local zero-latency sparks at their crosshair hit point).
     */
    public static void broadcastServerMiningSparks(
            ServerLevel level,
            ServerPlayer miner,
            BlockPos pos,
            Direction face
    ) {
        ParticleOptions spark = CavernsAndChasmsCompat.getTinSparkParticle();
        if (spark == null) {
            return;
        }

        Vec3 origin = computeFaceImpactOrigin(pos, face, null);
        boolean hasNearbyOtherPlayer = false;
        for (ServerPlayer other : level.players()) {
            if (!other.equals(miner) && other.distanceToSqr(origin) <= MULTIPLAYER_BROADCAST_RADIUS_SQR) {
                hasNearbyOtherPlayer = true;
                break;
            }
        }
        if (!hasNearbyOtherPlayer) {
            return;
        }

        RandomSource random = level.random;
        Vec3 tangentU = faceTangentU(face);
        Vec3 tangentV = faceTangentV(face);
        int count = random.nextIntBetweenInclusive(MIN_SPARK_COUNT, MAX_SPARK_COUNT);

        for (int i = 0; i < count; i++) {
            Vec3 spawnPos = jitterOnFace(origin, tangentU, tangentV, random);
            Vec3 vel = computeSparkVelocity(face, random);
            for (ServerPlayer other : level.players()) {
                if (!other.equals(miner) && other.distanceToSqr(origin) <= MULTIPLAYER_BROADCAST_RADIUS_SQR) {
                    level.sendParticles(other, spark, false, spawnPos.x, spawnPos.y, spawnPos.z, 0, vel.x, vel.y, vel.z, 1.0D);
                }
            }
        }
    }

    private static Vec3 jitterOnFace(Vec3 origin, Vec3 tangentU, Vec3 tangentV, RandomSource random) {
        double du = (random.nextDouble() - 0.5D) * 2.0D * FACE_TANGENT_JITTER;
        double dv = (random.nextDouble() - 0.5D) * 2.0D * FACE_TANGENT_JITTER;
        return origin.add(tangentU.scale(du)).add(tangentV.scale(dv));
    }

    private static Vec3 faceNormal(Direction face) {
        return new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
    }

    private static Vec3 faceTangentU(Direction face) {
        return switch (face.getAxis()) {
            case X -> new Vec3(0.0D, 0.0D, 1.0D);
            case Y, Z -> new Vec3(1.0D, 0.0D, 0.0D);
        };
    }

    private static Vec3 faceTangentV(Direction face) {
        return switch (face.getAxis()) {
            case Y -> new Vec3(0.0D, 0.0D, 1.0D);
            case X, Z -> new Vec3(0.0D, 1.0D, 0.0D);
        };
    }
}
