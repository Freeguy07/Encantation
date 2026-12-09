package com.encantation.wetness;

import com.encantation.registry.ModAttachments;
import com.encantation.registry.ModParticles;
import com.encantation.tag.ModTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.Tags;
import org.jetbrains.annotations.Nullable;

public final class WetnessHelper {
    public static final int WET_DURATION_TICKS = 280;
    public static final int WET_CHECK_INTERVAL_TICKS = 10;
    public static final float WET_CHANCE = 0.9F;
    public static final double DRYING_RADIUS = 3.0D;
    public static final double DRYING_RADIUS_SQR = DRYING_RADIUS * DRYING_RADIUS;
    public static final int DRYING_SPEED_MULTIPLIER = 14;
    public static final int HOT_BIOME_DRYING_SPEED_MULTIPLIER = 2;
    private static final int DRYING_CACHE_INTERVAL_TICKS = 4;
    public static final float WET_MODEL_SHADE = 0.72F;
    public static final int WET_MODEL_TINT = FastColor.ARGB32.colorFromFloat(
            1.0F,
            WET_MODEL_SHADE,
            WET_MODEL_SHADE,
            WET_MODEL_SHADE
    );

    private WetnessHelper() {
    }

    public static boolean isWetable(LivingEntity entity) {
        if (entity instanceof Player player && player.isSpectator()) {
            return false;
        }
        return entity.getType().is(ModTags.EntityTypes.WETABLE);
    }

    public static boolean isWaterproof(LivingEntity entity) {
        return entity.getItemBySlot(EquipmentSlot.HEAD).is(ModTags.Items.WATERPROOF)
                || entity.getItemBySlot(EquipmentSlot.CHEST).is(ModTags.Items.WATERPROOF)
                || entity.getItemBySlot(EquipmentSlot.LEGS).is(ModTags.Items.WATERPROOF)
                || entity.getItemBySlot(EquipmentSlot.FEET).is(ModTags.Items.WATERPROOF)
                || entity.getItemBySlot(EquipmentSlot.BODY).is(ModTags.Items.WATERPROOF);
    }

    public static boolean isWet(LivingEntity entity) {
        if (entity.level().isClientSide()) {
            return entity.getData(ModAttachments.IS_WET);
        }
        return entity.getData(ModAttachments.WET_TICKS) > 0;
    }

    public static boolean shouldDarkenModel(LivingEntity entity) {
        if (!isWet(entity)) {
            return false;
        }
        // Avoid double-darkening vanilla wet wolves which apply their own wet shade.
        return !(entity instanceof Wolf wolf && wolf.isWet());
    }

    public static int getWetTicks(LivingEntity entity) {
        return entity.getData(ModAttachments.WET_TICKS);
    }

    public static void setWetTicks(LivingEntity entity, int ticks) {
        int clamped = Math.max(0, ticks);
        int previous = entity.getData(ModAttachments.WET_TICKS);
        if (previous != clamped) {
            entity.setData(ModAttachments.WET_TICKS, clamped);
        }
        boolean wet = clamped > 0;
        if (entity.getData(ModAttachments.IS_WET) != wet) {
            entity.setData(ModAttachments.IS_WET, wet);
        }
    }

    public static boolean canBeWetted(LivingEntity entity) {
        return entity.isAlive() && isWetable(entity) && !isWaterproof(entity);
    }

    public static boolean applyWetness(LivingEntity entity) {
        if (entity.level().isClientSide() || !canBeWetted(entity)) {
            return false;
        }
        setWetTicks(entity, Math.max(getWetTicks(entity), WET_DURATION_TICKS));
        if (entity.isOnFire()) {
            extinguishFromWetness(entity);
        }
        return true;
    }

    public static void syncWetStateFromSavedTicks(LivingEntity entity) {
        if (!entity.level().isClientSide()) {
            boolean wet = entity.getData(ModAttachments.WET_TICKS) > 0;
            if (entity.getData(ModAttachments.IS_WET) != wet) {
                entity.setData(ModAttachments.IS_WET, wet);
            }
        }
    }

    public static boolean isProtectedFromLiquidByVehicle(@Nullable Entity vehicle) {
        return vehicle instanceof Boat boat && !boat.isUnderWater();
    }

    public static boolean isInWetLiquid(LivingEntity entity) {
        if (isProtectedFromLiquidByVehicle(entity.getVehicle())) {
            return false;
        }
        Level level = entity.level();
        AABB box = entity.getBoundingBox().deflate(0.001D);
        int minX = Mth.floor(box.minX);
        int maxX = Mth.floor(box.maxX);
        int minY = Mth.floor(box.minY);
        int maxY = Mth.floor(box.maxY);
        int minZ = Mth.floor(box.minZ);
        int maxZ = Mth.floor(box.maxZ);

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    pos.set(x, y, z);
                    if (!level.isLoaded(pos)) {
                        continue;
                    }
                    FluidState fluidState = level.getFluidState(pos);
                    if (!fluidState.isEmpty() && fluidState.is(ModTags.Fluids.WET_LIQUID)) {
                        double fluidTopY = y + fluidState.getHeight(level, pos);
                        if (fluidTopY > box.minY) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    public static boolean isInRain(LivingEntity entity) {
        Level level = entity.level();
        BlockPos feetPos = entity.blockPosition();
        if (level.isRainingAt(feetPos)) {
            return true;
        }
        BlockPos headPos = BlockPos.containing(feetPos.getX(), entity.getBoundingBox().maxY, feetPos.getZ());
        return level.isRainingAt(headPos);
    }

    public static boolean isNearActiveDryingBlock(LivingEntity entity) {
        ModAttachments.DryingCache cache = entity.getData(ModAttachments.DRYING_CACHE);
        var dimension = entity.level().dimension();
        long posLong = entity.blockPosition().asLong();
        int tick = entity.tickCount;
        if (cache.lastDimension == dimension
                && cache.lastBlockPos == posLong
                && tick >= cache.lastCheckTick
                && (tick - cache.lastCheckTick) < DRYING_CACHE_INTERVAL_TICKS) {
            return cache.nearDrying;
        }

        boolean near = scanNearActiveDryingBlock(entity);
        cache.lastDimension = dimension;
        cache.lastBlockPos = posLong;
        cache.lastCheckTick = tick;
        cache.nearDrying = near;
        return near;
    }

    private static boolean scanNearActiveDryingBlock(LivingEntity entity) {
        Level level = entity.level();
        double centerX = entity.getX();
        double centerY = entity.getY() + entity.getBbHeight() * 0.5D;
        double centerZ = entity.getZ();

        int minX = Mth.floor(centerX - DRYING_RADIUS);
        int maxX = Mth.floor(centerX + DRYING_RADIUS);
        int minY = Mth.floor(centerY - DRYING_RADIUS);
        int maxY = Mth.floor(centerY + DRYING_RADIUS);
        int minZ = Mth.floor(centerZ - DRYING_RADIUS);
        int maxZ = Mth.floor(centerZ + DRYING_RADIUS);

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = minX; x <= maxX; x++) {
            double dx = (x + 0.5D) - centerX;
            double dxSqr = dx * dx;
            if (dxSqr > DRYING_RADIUS_SQR) {
                continue;
            }
            for (int y = minY; y <= maxY; y++) {
                double dy = (y + 0.5D) - centerY;
                double dxySqr = dxSqr + dy * dy;
                if (dxySqr > DRYING_RADIUS_SQR) {
                    continue;
                }
                for (int z = minZ; z <= maxZ; z++) {
                    double dz = (z + 0.5D) - centerZ;
                    if (dxySqr + dz * dz > DRYING_RADIUS_SQR) {
                        continue;
                    }
                    pos.set(x, y, z);
                    if (!level.isLoaded(pos)) {
                        continue;
                    }
                    BlockState state = level.getBlockState(pos);
                    if (isActiveDryingBlock(state)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    public static boolean isActiveDryingBlock(BlockState state) {
        if (!state.is(ModTags.Blocks.DRYING)) {
            return false;
        }
        return !state.hasProperty(BlockStateProperties.LIT) || state.getValue(BlockStateProperties.LIT);
    }

    public static void tickServerWetness(LivingEntity entity) {
        if (!entity.isAlive() || !isWetable(entity)) {
            if (getWetTicks(entity) > 0) {
                setWetTicks(entity, 0);
            }
            return;
        }

        int wetTicks = getWetTicks(entity);
        boolean checkTick = entity.tickCount % WET_CHECK_INTERVAL_TICKS == 0;
        boolean waterproof = (wetTicks > 0 || checkTick) && isWaterproof(entity);
        boolean inWetLiquid = !waterproof && (wetTicks > 0 || checkTick) && isInWetLiquid(entity);

        if (checkTick
                && !waterproof
                && (inWetLiquid || isInRain(entity))
                && entity.getRandom().nextFloat() < WET_CHANCE) {
            setWetTicks(entity, WET_DURATION_TICKS);
            if (entity.isOnFire()) {
                extinguishFromWetness(entity);
            }
            return;
        }

        if (wetTicks <= 0) {
            return;
        }

        if (entity.isOnFire()) {
            extinguishFromWetness(entity);
            return;
        }

        if (inWetLiquid) {
            return;
        }

        int decay;
        if (entity.level().dimensionType().ultraWarm() || isNearActiveDryingBlock(entity)) {
            decay = DRYING_SPEED_MULTIPLIER;
        } else if (isInHotBiome(entity)) {
            decay = HOT_BIOME_DRYING_SPEED_MULTIPLIER;
        } else {
            decay = 1;
        }
        setWetTicks(entity, wetTicks - decay);
    }

    public static boolean isInHotBiome(LivingEntity entity) {
        return entity.level().getBiome(entity.blockPosition()).is(Tags.Biomes.IS_HOT);
    }

    public static void extinguishFromWetness(LivingEntity entity) {
        if (entity.level().isClientSide() || !isWet(entity)) {
            return;
        }

        setWetTicks(entity, 0);
        entity.setData(ModAttachments.EXTINGUISH_GRACE_TICK, entity.tickCount);
        entity.clearFire();

        if (entity.level() instanceof ServerLevel serverLevel) {
            RandomSource random = entity.getRandom();
            double halfWidth = Math.max(0.25D, entity.getBbWidth() * 0.45D);
            double height = Math.max(0.5D, entity.getBbHeight());

            int smokeCount = 4 + random.nextInt(3);
            for (int i = 0; i < smokeCount; i++) {
                double sx = entity.getX() + (random.nextDouble() * 2.0D - 1.0D) * halfWidth;
                double sy = entity.getY() + height * (0.25D + random.nextDouble() * 0.65D);
                double sz = entity.getZ() + (random.nextDouble() * 2.0D - 1.0D) * halfWidth;
                double vy = 0.05D + random.nextDouble() * 0.03D;
                serverLevel.sendParticles(
                        ParticleTypes.CAMPFIRE_COSY_SMOKE,
                        sx,
                        sy,
                        sz,
                        0,
                        0.0D,
                        1.0D,
                        0.0D,
                        vy
                );
            }

            serverLevel.playSound(
                    null,
                    entity.getX(),
                    entity.getY(),
                    entity.getZ(),
                    SoundEvents.GENERIC_EXTINGUISH_FIRE,
                    entity.getSoundSource(),
                    0.7F,
                    1.6F + (random.nextFloat() - random.nextFloat()) * 0.4F
            );
        }
    }

    public static boolean hasExtinguishGraceThisTick(LivingEntity entity) {
        return entity.getData(ModAttachments.EXTINGUISH_GRACE_TICK) == entity.tickCount;
    }

    public static boolean isInSnowyBiome(LivingEntity entity) {
        BlockPos pos = entity.blockPosition();
        var biome = entity.level().getBiome(pos);
        return biome.value().getPrecipitationAt(pos) == Biome.Precipitation.SNOW;
    }

    public static boolean isFreezingFromWetness(LivingEntity entity) {
        if (!isWet(entity) || !entity.canFreeze()) {
            return false;
        }
        if (!isInSnowyBiome(entity)) {
            return false;
        }
        return !isNearActiveDryingBlock(entity);
    }

    public static void tickClientDroplets(LivingEntity entity) {
        if (!entity.isAlive() || entity.isInvisible() || !isWet(entity)) {
            return;
        }
        RandomSource random = entity.getRandom();
        if (random.nextFloat() >= 0.4F) {
            return;
        }

        double width = entity.getBbWidth();
        double height = entity.getBbHeight();
        double px = entity.getX() + (random.nextDouble() - 0.5D) * width * 0.9D;
        double py = entity.getY() + height * (0.2D + random.nextDouble() * 0.65D);
        double pz = entity.getZ() + (random.nextDouble() - 0.5D) * width * 0.9D;

        Level level = entity.level();
        BlockPos spawnPos = BlockPos.containing(px, py, pz);
        FluidState fluidState = level.getFluidState(spawnPos);
        if (!fluidState.isEmpty() && fluidState.is(ModTags.Fluids.WET_LIQUID)) {
            return;
        }

        level.addParticle(ModParticles.WET_DROPLET_FALL.get(), px, py, pz, 0.0D, 0.0D, 0.0D);
    }
}
