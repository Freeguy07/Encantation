package com.encantation.wetness;

import com.encantation.registry.ModAttachments;
import com.encantation.soil.PersistentSoilHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Wetness and farmland hydration behavior for effectless splash and lingering potions
 * (Water, Awkward, Mundane, Thick, or empty {@link PotionContents}).
 */
public final class EffectlessPotionHelper {
    public static final double SPLASH_ENTITY_RANGE_SQ = ThrownPotion.SPLASH_RANGE * ThrownPotion.SPLASH_RANGE;
    public static final int SPLASH_FARMLAND_HALF_EXTENT = 2; // 5x5 horizontal footprint (-2..+2)
    public static final float CLOUD_INITIAL_RADIUS = 3.0F;
    public static final float CLOUD_RADIUS_ON_USE = -0.5F;
    public static final int CLOUD_WAIT_TIME = 10;
    public static final float CLOUD_MIN_RADIUS = 0.5F;

    private EffectlessPotionHelper() {
    }

    public static boolean isEffectless(PotionContents potionContents) {
        return !potionContents.hasEffects();
    }

    public static boolean isWithinSplashEntityRange(double distanceSqr) {
        return distanceSqr < SPLASH_ENTITY_RANGE_SQ;
    }

    public static boolean isWithinCloudHorizontalRange(double dx, double dz, float radius) {
        if (!Float.isFinite(radius) || radius <= 0.0F) {
            return false;
        }
        return dx * dx + dz * dz <= (double) (radius * radius);
    }

    /**
     * Visits every candidate farmland position in the 5x5 horizontal footprint centered on
     * {@code (hitX, hitZ)}, checking both {@code floor(hitY)} and {@code floor(hitY) - 1}.
     * Passes a shared {@link BlockPos.MutableBlockPos}; callers storing positions must copy them.
     */
    public static void forEachSplashFarmlandCandidate(
            double hitX,
            double hitY,
            double hitZ,
            Consumer<BlockPos> action
    ) {
        int centerX = Mth.floor(hitX);
        int baseY = Mth.floor(hitY);
        int centerZ = Mth.floor(hitZ);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dx = -SPLASH_FARMLAND_HALF_EXTENT; dx <= SPLASH_FARMLAND_HALF_EXTENT; dx++) {
            for (int dz = -SPLASH_FARMLAND_HALF_EXTENT; dz <= SPLASH_FARMLAND_HALF_EXTENT; dz++) {
                pos.set(centerX + dx, baseY, centerZ + dz);
                action.accept(pos);
                pos.set(centerX + dx, baseY - 1, centerZ + dz);
                action.accept(pos);
            }
        }
    }

    /**
     * Visits every candidate farmland position within the circular horizontal {@code radius}
     * around {@code (centerX, centerZ)}, checking both {@code floor(centerY)} and
     * {@code floor(centerY) - 1}. Passes a shared {@link BlockPos.MutableBlockPos}.
     */
    public static void forEachCloudFarmlandCandidate(
            double centerX,
            double centerY,
            double centerZ,
            double radius,
            Consumer<BlockPos> action
    ) {
        if (!Double.isFinite(radius) || radius <= 0.0D) {
            return;
        }
        int minX = Mth.floor(centerX - radius);
        int maxX = Mth.floor(centerX + radius);
        int minZ = Mth.floor(centerZ - radius);
        int maxZ = Mth.floor(centerZ + radius);
        int baseY = Mth.floor(centerY);
        double radiusSq = radius * radius;

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = minX; x <= maxX; x++) {
            double dx = (x + 0.5D) - centerX;
            double dxSq = dx * dx;
            if (dxSq > radiusSq) {
                continue;
            }
            for (int z = minZ; z <= maxZ; z++) {
                double dz = (z + 0.5D) - centerZ;
                if (dxSq + dz * dz > radiusSq) {
                    continue;
                }
                pos.set(x, baseY, z);
                action.accept(pos);
                pos.set(x, baseY - 1, z);
                action.accept(pos);
            }
        }
    }

    public static void applySplashEffect(ServerLevel level, ThrownPotion potion, HitResult hitResult) {
        AABB splashBox = potion.getBoundingBox().inflate(4.0D, 2.0D, 4.0D);
        for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class, splashBox)) {
            if (isWithinSplashEntityRange(potion.distanceToSqr(living))) {
                WetnessHelper.applyWetness(living);
            }
        }

        Vec3 hitLocation = hitResult.getLocation();
        forEachSplashFarmlandCandidate(
                hitLocation.x,
                hitLocation.y,
                hitLocation.z,
                pos -> PersistentSoilHelper.hydrateFarmland(level, pos)
        );
    }

    public static void spawnWaterCloud(ServerLevel level, ThrownPotion potion, PotionContents potionContents) {
        AreaEffectCloud cloud = new AreaEffectCloud(level, potion.getX(), potion.getY(), potion.getZ());
        if (potion.getOwner() instanceof LivingEntity owner) {
            cloud.setOwner(owner);
        }
        cloud.setRadius(CLOUD_INITIAL_RADIUS);
        cloud.setRadiusOnUse(CLOUD_RADIUS_ON_USE);
        cloud.setWaitTime(CLOUD_WAIT_TIME);
        cloud.setRadiusPerTick(-cloud.getRadius() / (float) cloud.getDuration());
        cloud.setPotionContents(potionContents);
        if (potionContents.equals(PotionContents.EMPTY)) {
            cloud.setParticle(ColorParticleOption.create(
                    ParticleTypes.ENTITY_EFFECT,
                    FastColor.ARGB32.opaque(PotionContents.getColor(List.of()))
            ));
        }
        cloud.setData(ModAttachments.WATER_CLOUD, true);
        level.addFreshEntity(cloud);
    }

    public static boolean isEffectlessWaterCloud(
            boolean hasEffects,
            boolean hasWaterCloudFlag,
            boolean hasPotionHolder
    ) {
        if (hasEffects) {
            return false;
        }
        return hasWaterCloudFlag || hasPotionHolder;
    }

    public static boolean isEffectlessWaterCloud(AreaEffectCloud cloud, PotionContents potionContents) {
        boolean hasFlag = cloud.hasData(ModAttachments.WATER_CLOUD) && cloud.getData(ModAttachments.WATER_CLOUD);
        return isEffectlessWaterCloud(potionContents.hasEffects(), hasFlag, potionContents.potion().isPresent());
    }

    /**
     * Ticks an active effectless water {@link AreaEffectCloud} on the standard 5-tick cloud
     * cadence, mirroring vanilla {@link AreaEffectCloud#tick()} victim cooldown, {@code radiusOnUse},
     * and {@code durationOnUse} behavior while hydrating farmland within its current radius.
     */
    public static void tickWaterCloud(
            ServerLevel level,
            AreaEffectCloud cloud,
            Map<Entity, Integer> victims,
            int reapplicationDelay
    ) {
        float radius = cloud.getRadius();
        forEachCloudFarmlandCandidate(
                cloud.getX(),
                cloud.getY(),
                cloud.getZ(),
                radius,
                pos -> PersistentSoilHelper.hydrateFarmland(level, pos)
        );

        List<LivingEntity> entities = level.getEntitiesOfClass(LivingEntity.class, cloud.getBoundingBox());
        if (entities.isEmpty()) {
            return;
        }

        for (LivingEntity living : entities) {
            if (victims.containsKey(living)
                    || !living.isAffectedByPotions()
                    || !WetnessHelper.canBeWetted(living)) {
                continue;
            }
            double dx = living.getX() - cloud.getX();
            double dz = living.getZ() - cloud.getZ();
            if (!isWithinCloudHorizontalRange(dx, dz, radius)) {
                continue;
            }

            victims.put(living, cloud.tickCount + reapplicationDelay);
            WetnessHelper.applyWetness(living);

            float radiusOnUse = cloud.getRadiusOnUse();
            if (radiusOnUse != 0.0F) {
                radius += radiusOnUse;
                if (radius < CLOUD_MIN_RADIUS) {
                    cloud.discard();
                    return;
                }
                cloud.setRadius(radius);
            }

            int durationOnUse = cloud.getDurationOnUse();
            if (durationOnUse != 0) {
                int newDuration = cloud.getDuration() + durationOnUse;
                cloud.setDuration(newDuration);
                if (newDuration <= 0) {
                    cloud.discard();
                    return;
                }
            }
        }
    }
}
