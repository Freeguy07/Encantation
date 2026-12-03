package com.encantation.mixin;

import com.encantation.rail.RailKind;
import com.encantation.rail.RailTopology;
import com.encantation.rail.SplineRailAnchorBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.PoweredRailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PoweredRailBlock.class)
public abstract class PoweredRailBlockMixin {
    @Shadow
    public abstract boolean isActivatorRail();

    /**
     * Allows vanilla powered and activator rails to receive and propagate redstone power through
     * collinear floor-mounted {@link SplineRailAnchorBlock}s of matching rail kind up to vanilla's
     * 8-block propagation limit.
     */
    @Inject(method = "isSameRailWithPower", at = @At("RETURN"), cancellable = true)
    private void encantation$bridgePowerThroughSplineAnchor(
            Level level,
            BlockPos pos,
            boolean searchForward,
            int recursionCount,
            RailShape shape,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (cir.getReturnValueZ()) {
            return;
        }
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof SplineRailAnchorBlock)) {
            return;
        }
        if (state.getValue(SplineRailAnchorBlock.ATTACHED_FACE) != Direction.DOWN) {
            return;
        }
        RailKind expectedKind = this.isActivatorRail() ? RailKind.ACTIVATOR : RailKind.POWERED;
        if (state.getValue(SplineRailAnchorBlock.RAIL_KIND) != expectedKind) {
            return;
        }
        Direction step = switch (shape) {
            case NORTH_SOUTH -> searchForward ? Direction.SOUTH : Direction.NORTH;
            case EAST_WEST -> searchForward ? Direction.WEST : Direction.EAST;
            default -> null;
        };
        if (step == null) {
            return;
        }
        RailTopology.RailGraphView view = RailTopology.ofLevel(level);
        if (!RailTopology.isCollinearFloorAnchor(view, pos, step)) {
            return;
        }
        if (view.hasNeighborSignal(pos)
                || RailTopology.findSignalAlongStrip(view, pos, Direction.DOWN, step, expectedKind, recursionCount + 1)) {
            cir.setReturnValue(true);
        }
    }
}
