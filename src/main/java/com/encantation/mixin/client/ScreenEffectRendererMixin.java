package com.encantation.mixin.client;

import com.encantation.rail.MinecartEngineState;
import com.encantation.rail.SplineCameraMath;
import com.encantation.rail.SplineCartAccess;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.apache.commons.lang3.tuple.Pair;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ScreenEffectRenderer.class)
public abstract class ScreenEffectRendererMixin {
    @Inject(method = "getOverlayBlock", at = @At("HEAD"), cancellable = true)
    private static void encantation$useRotatedEyeForOverlayBlock(
            Player player,
            CallbackInfoReturnable<Pair<BlockState, BlockPos>> cir
    ) {
        if (!(player.getVehicle() instanceof AbstractMinecart cart)) {
            return;
        }
        MinecartEngineState state = ((SplineCartAccess) cart).encantation$getEngineState();
        Quaternionf tiltRot;
        if (state.shouldTiltCamera()) {
            tiltRot = state.getInterpolatedTilt(1.0F, new Quaternionf());
        } else if (state.isExitTiltBlending()) {
            tiltRot = state.getInterpolatedExitTilt(1.0F, new Quaternionf());
        } else {
            return;
        }
        if (!SplineCameraMath.isFinite(tiltRot)) {
            return;
        }

        Vec3 eyePos = player.getEyePosition();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        Vector3d sampleOffset = new Vector3d();
        double halfWidth = player.getBbWidth() * 0.8F;
        double halfHeight = 0.1F * player.getScale();

        for (int i = 0; i < 8; i++) {
            double ox = ((float) ((i >> 0) % 2) - 0.5F) * halfWidth;
            double oy = ((float) ((i >> 1) % 2) - 0.5F) * halfHeight;
            double oz = ((float) ((i >> 2) % 2) - 0.5F) * halfWidth;
            sampleOffset.set(ox, oy, oz);
            tiltRot.transform(sampleOffset);
            cursor.set(eyePos.x + sampleOffset.x, eyePos.y + sampleOffset.y, eyePos.z + sampleOffset.z);
            BlockState blockState = player.level().getBlockState(cursor);
            if (blockState.getRenderShape() != RenderShape.INVISIBLE
                    && blockState.isViewBlocking(player.level(), cursor)) {
                cir.setReturnValue(Pair.of(blockState, cursor.immutable()));
                return;
            }
        }
        cir.setReturnValue(null);
    }
}
