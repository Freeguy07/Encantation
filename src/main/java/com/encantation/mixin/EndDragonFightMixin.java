package com.encantation.mixin;

import com.encantation.config.EncantationConfig;
import com.encantation.lighting.EndDragonFightState;
import com.encantation.network.EncantationNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.dimension.end.EndDragonFight;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import javax.annotation.Nullable;

/**
 * Removes vanilla's forced world fog flag on the Ender Dragon's boss event around the central End
 * island (preserving boss bar &amp; boss music) and broadcasts dragon alive-state transitions so
 * clients can cleanly suppress End flashes while the dragon is alive.
 */
@Mixin(EndDragonFight.class)
public abstract class EndDragonFightMixin implements EndDragonFightState {
    @Shadow
    @Final
    private ServerBossEvent dragonEvent;

    @Shadow
    @Final
    private ServerLevel level;

    @Shadow
    private boolean dragonKilled;

    @Unique
    @Nullable
    private Boolean encantation$lastBroadcastAlive;

    @Inject(
            method = "<init>(Lnet/minecraft/server/level/ServerLevel;JLnet/minecraft/world/level/dimension/end/EndDragonFight$Data;Lnet/minecraft/core/BlockPos;)V",
            at = @At("TAIL")
    )
    private void encantation$disableCentralIslandDragonFogOnInit(
            ServerLevel level,
            long seed,
            EndDragonFight.Data data,
            BlockPos origin,
            CallbackInfo ci
    ) {
        if (EncantationConfig.getLocalFogEndRemoveBossFog()) {
            this.dragonEvent.setCreateWorldFog(false);
        }
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void encantation$syncDragonFogAndAliveState(CallbackInfo ci) {
        boolean shouldCreateFog = !EncantationConfig.getLocalFogEndRemoveBossFog();
        if (this.dragonEvent.shouldCreateWorldFog() != shouldCreateFog) {
            this.dragonEvent.setCreateWorldFog(shouldCreateFog);
        }

        boolean alive = !this.dragonKilled;
        if (this.encantation$lastBroadcastAlive == null || this.encantation$lastBroadcastAlive.booleanValue() != alive) {
            this.encantation$lastBroadcastAlive = alive;
            EncantationNetwork.broadcastEndDragonAlive(this.level.getServer(), alive);
        }
    }

    @Override
    public boolean encantation$isDragonAlive() {
        return !this.dragonKilled;
    }
}
