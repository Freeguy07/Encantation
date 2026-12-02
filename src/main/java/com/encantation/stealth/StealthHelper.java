package com.encantation.stealth;

import com.encantation.config.EncantationConfig;
import com.encantation.mixin.LivingEntitySoundAccessor;
import com.encantation.mixin.MobSoundAccessor;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.UUID;

/**
 * Runtime crouch-stealth perception filter and mob notice alert sound dispatcher.
 */
public final class StealthHelper {
    private static final int RECENT_HURT_SUPPRESSION_TICKS = 20;

    private StealthHelper() {
    }

    /**
     * Returns {@code true} if a discrete (sneaking) {@code player} lies outside {@code mob}'s
     * field of vision and should be hidden before running a line-of-sight raycast.
     */
    public static boolean shouldHideDiscretePlayer(Mob mob, Player player) {
        if (!player.isDiscrete() || mob.level().isClientSide()) {
            return false;
        }
        if (!EncantationConfig.getLocalCrouchStealthEnabled()) {
            return false;
        }
        if (isStealthExemptMob(mob, player) || isMobAlreadyAwareOfPlayer(mob, player)) {
            return false;
        }

        double mobEyeY = mob.getEyeY();
        double playerMinY = player.getY();
        double targetY = StealthMath.clampTargetY(mobEyeY, playerMinY, playerMinY + player.getBbHeight());
        double dx = player.getX() - mob.getX();
        double dy = targetY - mobEyeY;
        double dz = player.getZ() - mob.getZ();
        return !StealthMath.isWithinFieldOfVision(
                mob.getViewYRot(1.0F),
                mob.getViewXRot(1.0F),
                dx,
                dy,
                dz,
                EncantationConfig.getLocalStealthCosHalfFov()
        );
    }

    /**
     * Plays a random high-pitched sound from {@code mob}'s ambient sound pool (falling back to its
     * non-generic hurt/death sounds for ambient-silent mobs like Creepers and Slimes) when an
     * untargeted mob first notices {@code player}.
     */
    public static void tryPlayNoticeSound(Mob mob, Player player) {
        if (mob == null || player == null || mob.getTarget() != null || mob.level().isClientSide()) {
            return;
        }
        if (!EncantationConfig.getLocalStealthNoticeSoundEnabled()) {
            return;
        }
        if (!mob.isAlive() || mob.isSilent()) {
            return;
        }
        if (mob.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET) || isStealthExemptMob(mob, player)) {
            return;
        }
        // Endermen already emit ENDERMAN_STARE when stared at right before acquiring their target.
        if (mob instanceof EnderMan enderman && enderman.hasBeenStaredAt()) {
            return;
        }
        // Avoid layering a notice chirp over the mob's own hurt sound right after being struck.
        if (mob.getLastHurtByMob() == player
                && mob.tickCount - mob.getLastHurtByMobTimestamp() <= RECENT_HURT_SUPPRESSION_TICKS) {
            return;
        }

        if (!(mob instanceof MobNoticeAccess noticeAccess)) {
            return;
        }
        long gameTime = mob.level().getGameTime();
        if (!StealthMath.isNoticeCooldownElapsed(noticeAccess.encantation$getLastNoticeSoundTick(), gameTime)) {
            return;
        }

        SoundEvent chosen = selectNoticeSound(mob);
        if (chosen == null) {
            return;
        }

        noticeAccess.encantation$setLastNoticeSoundTick(gameTime);
        mob.ambientSoundTime = -mob.getAmbientSoundInterval();
        float volume = StealthMath.computeNoticeSoundVolume(((LivingEntitySoundAccessor) mob).encantation$getSoundVolume());
        float pitch = StealthMath.computeNoticeSoundPitch(mob.getVoicePitch(), mob.getRandom().nextFloat());
        mob.playSound(chosen, volume, pitch);
    }

    private static boolean isStealthExemptMob(Mob mob, Player player) {
        if (mob instanceof Warden || mob instanceof EnderDragon || mob instanceof WitherBoss) {
            return true;
        }
        return mob instanceof TamableAnimal tamable && tamable.isOwnedBy(player);
    }

    private static boolean isMobAlreadyAwareOfPlayer(Mob mob, Player player) {
        if (mob.getTarget() == player || mob.getLastHurtByMob() == player) {
            return true;
        }
        UUID playerUuid = player.getUUID();
        if (mob instanceof NeutralMob neutral && playerUuid.equals(neutral.getPersistentAngerTarget())) {
            return true;
        }
        Brain<?> brain = mob.getBrain();
        Optional<LivingEntity> attackTarget = brain.getMemoryInternal(MemoryModuleType.ATTACK_TARGET);
        if (attackTarget != null && attackTarget.orElse(null) == player) {
            return true;
        }
        Optional<UUID> angryAt = brain.getMemoryInternal(MemoryModuleType.ANGRY_AT);
        return angryAt != null && playerUuid.equals(angryAt.orElse(null));
    }

    @Nullable
    private static SoundEvent selectNoticeSound(Mob mob) {
        SoundEvent ambient = ((MobSoundAccessor) mob).encantation$getAmbientSound();
        if (ambient != null) {
            return ambient;
        }

        LivingEntitySoundAccessor livingSounds = (LivingEntitySoundAccessor) mob;
        SoundEvent hurt = livingSounds.encantation$getHurtSound(mob.damageSources().generic());
        if (hurt == SoundEvents.GENERIC_HURT) {
            hurt = null;
        }
        SoundEvent death = livingSounds.encantation$getDeathSound();
        if (death == SoundEvents.GENERIC_DEATH) {
            death = null;
        }

        if (hurt != null && death != null && hurt != death) {
            return mob.getRandom().nextBoolean() ? hurt : death;
        }
        return hurt != null ? hurt : death;
    }
}
