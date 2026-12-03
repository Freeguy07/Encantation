package com.encantation.mixin;

import com.encantation.rail.RailTopology;
import com.encantation.rail.SplineRailAnchorBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RailState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(RailState.class)
public abstract class RailStateMixin {
    @Shadow
    @Final
    private Level level;

    @Shadow
    @Final
    private BlockPos pos;

    /**
     * Allows vanilla floor rails placed next to a floor-mounted {@link SplineRailAnchorBlock}
     * to recognize the anchor as a neighboring rail and orient cleanly along its axis without
     * bending sideways into perpendicular anchors.
     */
    @Inject(method = "hasNeighborRail", at = @At("RETURN"), cancellable = true)
    private void encantation$recognizeFloorSplineAnchors(BlockPos neighborPos, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ()) {
            return;
        }
        Direction step = RailTopology.horizontalStepBetween(this.pos, neighborPos);
        RailTopology.RailGraphView view = RailTopology.ofLevel(this.level);
        if (RailTopology.isFloorAnchorConnectableFrom(view, neighborPos, step)
                || RailTopology.isFloorAnchorConnectableFrom(view, neighborPos.above(), step)
                || RailTopology.isFloorAnchorConnectableFrom(view, neighborPos.below(), step)) {
            cir.setReturnValue(true);
        }
    }
}
