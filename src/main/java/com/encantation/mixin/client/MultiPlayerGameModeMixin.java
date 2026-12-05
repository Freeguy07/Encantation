package com.encantation.mixin.client;

import com.encantation.compat.MiningSparksHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MultiPlayerGameMode.class)
public abstract class MultiPlayerGameModeMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    @Shadow
    private GameType localPlayerMode;

    @Inject(method = "startDestroyBlock", at = @At("RETURN"))
    private void encantation$emitMiningSparks(
            BlockPos loc,
            Direction face,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (!cir.getReturnValueZ()
                || this.localPlayerMode == GameType.CREATIVE
                || this.localPlayerMode == GameType.SPECTATOR
                || this.minecraft.level == null
                || this.minecraft.player == null) {
            return;
        }
        Vec3 exactHitLocation = null;
        if (this.minecraft.hitResult instanceof BlockHitResult blockHitResult
                && blockHitResult.getBlockPos().equals(loc)) {
            exactHitLocation = blockHitResult.getLocation();
        }
        MiningSparksHelper.tryEmitClientMiningSparks(
                this.minecraft.level,
                loc,
                face,
                this.minecraft.player,
                exactHitLocation
        );
    }
}
