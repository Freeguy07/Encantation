package com.encantation.mixin;

import com.encantation.stealth.StealthHelper;
import com.encantation.stealth.StealthMath;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import javax.annotation.Nullable;
import java.util.UUID;

@Mixin(AvoidEntityGoal.class)
public abstract class AvoidEntityGoalMixin<T extends LivingEntity> {
    @Shadow
    @Final
    protected PathfinderMob mob;

    @Shadow
    @Nullable
    protected T toAvoid;

    @Unique
    @Nullable
    private UUID encantation$lastAvoidedPlayerUuid;

    @Unique
    private long encantation$lastAvoidedStopTick = Long.MIN_VALUE;

    @Inject(method = "start", at = @At("HEAD"))
    private void encantation$playNoticeSoundOnFleeStart(CallbackInfo ci) {
        if (this.toAvoid instanceof Player player) {
            long gameTime = this.mob.level().getGameTime();
            boolean continuingChase = player.getUUID().equals(this.encantation$lastAvoidedPlayerUuid)
                    && !StealthMath.isAvoidChaseReset(this.encantation$lastAvoidedStopTick, gameTime);
            if (!continuingChase) {
                StealthHelper.tryPlayNoticeSound(this.mob, player);
            }
        }
    }

    @Inject(method = "stop", at = @At("HEAD"))
    private void encantation$recordAvoidStop(CallbackInfo ci) {
        if (this.toAvoid instanceof Player player) {
            this.encantation$lastAvoidedPlayerUuid = player.getUUID();
            this.encantation$lastAvoidedStopTick = this.mob.level().getGameTime();
        }
    }
}
