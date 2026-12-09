package com.encantation.spawning;

import com.encantation.registry.ModAttachments;
import com.encantation.registry.ModDataMaps;
import com.encantation.tag.ModTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.Optional;

/**
 * Runtime query and validation helpers for ground-emerging mob spawn animations.
 */
public final class SpawnAnimationHelper {
    private SpawnAnimationHelper() {
    }

    /**
     * Fast-path check for whether {@code mob} currently has an active emergence animation.
     */
    public static boolean isEmerging(@Nullable Mob mob) {
        if (mob == null || !mob.hasData(ModAttachments.SPAWN_ANIMATION)) {
            return false;
        }
        return mob.getData(ModAttachments.SPAWN_ANIMATION).isActive();
    }

    /**
     * Resolves {@code entity} itself or an ancestor vehicle {@link Mob} that is actively emerging.
     * Ensures mounted passengers (such as spider jockey skeletons) inherit their vehicle's emergence
     * lock and visual offset in lockstep.
     */
    @Nullable
    public static Mob findEmergingRoot(@Nullable Entity entity) {
        Entity cursor = entity;
        while (cursor != null) {
            if (cursor instanceof Mob mob && isEmerging(mob)) {
                return mob;
            }
            cursor = cursor.getVehicle();
        }
        return null;
    }

    /**
     * Returns {@code true} if {@code mob} is actively emerging or riding a mob that is emerging.
     */
    public static boolean isEmergingOrRidingEmerging(@Nullable Mob mob) {
        return findEmergingRoot(mob) != null;
    }

    /**
     * Computes the total height to submerge for {@code root}, including any mounted passengers so
     * multi-entity spawns (e.g. spider jockeys) start completely hidden and rise together in seat lockstep.
     */
    public static float computeStackHeight(Mob root) {
        float height = root.getBbHeight();
        if (root.isVehicle()) {
            double rootY = root.getY();
            for (Entity passenger : root.getIndirectPassengers()) {
                float passengerTop = (float) (passenger.getBoundingBox().maxY - rootY);
                if (Float.isFinite(passengerTop) && passengerTop > height) {
                    height = passengerTop;
                }
            }
        }
        return Math.max(0.1F, height);
    }

    /**
     * Looks up the datapack {@code encantation:spawn_animation} DataMap override for {@code entityType}.
     */
    @Nullable
    public static SpawnAnimationConfig getDataMapConfig(EntityType<?> entityType) {
        return entityType.builtInRegistryHolder().getData(ModDataMaps.SPAWN_ANIMATION);
    }

    /**
     * Evaluates full eligibility using DataMap override, entity type tags, and mob class checks.
     */
    public static boolean isEligibleEntity(Mob mob) {
        EntityType<?> type = mob.getType();
        SpawnAnimationConfig dataMapConfig = getDataMapConfig(type);
        boolean whitelisted = type.is(ModTags.EntityTypes.SPAWN_ANIMATION_WHITELIST);
        boolean blacklisted = type.is(ModTags.EntityTypes.SPAWN_ANIMATION_BLACKLIST);
        boolean isFlyingOrWater = mob instanceof FlyingMob || mob instanceof WaterAnimal;
        return SpawnAnimationEligibility.isEligible(dataMapConfig, whitelisted, blacklisted, isFlyingOrWater);
    }

    /**
     * Computes emergence duration in ticks for {@code mob}, using any exact DataMap override or
     * randomizing between {@code 1.0x} and {@code 2.0x} of the height-scaled base duration.
     */
    public static int computeDurationTicks(Mob mob, RandomSource random) {
        SpawnAnimationConfig config = getDataMapConfig(mob.getType());
        Optional<Integer> override = config != null ? config.durationTicks() : Optional.empty();
        return SpawnAnimationMath.computeRandomizedDurationTicks(
                computeStackHeight(mob),
                override,
                random.nextFloat()
        );
    }

    /**
     * Verifies that {@code groundPos} is loaded, opaque/solid-rendering, sturdy on its top face,
     * and directly supporting {@code mob}'s feet (preventing mid-air or transparent-floor emergence).
     */
    public static boolean isValidGround(Level level, @Nullable BlockPos groundPos, Mob mob) {
        if (groundPos == null || !level.isLoaded(groundPos)) {
            return false;
        }
        BlockState groundState = level.getBlockState(groundPos);
        if (!groundState.isSolidRender(level, groundPos)) {
            return false;
        }
        if (!groundState.isFaceSturdy(level, groundPos, Direction.UP)) {
            return false;
        }
        double verticalGap = mob.getY() - (groundPos.getY() + 1.0D);
        return verticalGap >= -0.25D && verticalGap <= SpawnAnimationMath.MAX_GROUND_GAP;
    }
}
