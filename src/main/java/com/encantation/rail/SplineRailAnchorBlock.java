package com.encantation.rail;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.List;

/**
 * Surface-mounted rail anchor supporting all 6 faces (floor, 4 walls, ceiling) and all 4 vanilla
 * {@link RailKind}s. Hosts curved normal-rail spline connections on its {@link SplineRailAnchorBlockEntity},
 * and supports straight wall/ceiling powered, detector, and activator rail strips.
 */
public class SplineRailAnchorBlock extends Block implements EntityBlock, SimpleWaterloggedBlock {
    /**
     * Direction pointing FROM this anchor cell INTO its supporting surface
     * ({@link Direction#DOWN} for floor, {@link Direction#UP} for ceiling, N/S/E/W for walls).
     */
    public static final DirectionProperty ATTACHED_FACE = BlockStateProperties.FACING;
    public static final EnumProperty<RailKind> RAIL_KIND = EnumProperty.create("rail_kind", RailKind.class);
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    private static final VoxelShape SHAPE_DOWN = Block.box(0.0, 0.0, 0.0, 16.0, 2.0, 16.0);
    private static final VoxelShape SHAPE_UP = Block.box(0.0, 14.0, 0.0, 16.0, 16.0, 16.0);
    private static final VoxelShape SHAPE_NORTH = Block.box(0.0, 0.0, 0.0, 16.0, 16.0, 2.0);
    private static final VoxelShape SHAPE_SOUTH = Block.box(0.0, 0.0, 14.0, 16.0, 16.0, 16.0);
    private static final VoxelShape SHAPE_WEST = Block.box(0.0, 0.0, 0.0, 2.0, 16.0, 16.0);
    private static final VoxelShape SHAPE_EAST = Block.box(14.0, 0.0, 0.0, 16.0, 16.0, 16.0);

    public SplineRailAnchorBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(
                this.stateDefinition.any()
                        .setValue(ATTACHED_FACE, Direction.DOWN)
                        .setValue(RAIL_KIND, RailKind.NORMAL)
                        .setValue(POWERED, false)
                        .setValue(WATERLOGGED, false)
        );
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(ATTACHED_FACE, RAIL_KIND, POWERED, WATERLOGGED);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        // Rendered cleanly in full 3D by SplineRailAnchorRenderer for arbitrary surface angles and curves.
        return RenderShape.INVISIBLE;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(ATTACHED_FACE)) {
            case DOWN -> SHAPE_DOWN;
            case UP -> SHAPE_UP;
            case NORTH -> SHAPE_NORTH;
            case SOUTH -> SHAPE_SOUTH;
            case WEST -> SHAPE_WEST;
            case EAST -> SHAPE_EAST;
        };
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SplineRailAnchorBlockEntity(pos, state);
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        Direction attachedFace = state.getValue(ATTACHED_FACE);
        BlockPos supportPos = pos.relative(attachedFace);
        return level.getBlockState(supportPos).isFaceSturdy(level, supportPos, attachedFace.getOpposite());
    }

    @Override
    protected BlockState updateShape(
            BlockState state,
            Direction direction,
            BlockState neighborState,
            LevelAccessor level,
            BlockPos pos,
            BlockPos neighborPos
    ) {
        if (direction == state.getValue(ATTACHED_FACE) && !canSurvive(state, level, pos)) {
            return state.getValue(WATERLOGGED) ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState();
        }
        if (state.getValue(WATERLOGGED)) {
            level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        }
        return super.updateShape(state, direction, neighborState, level, pos, neighborPos);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        if (!oldState.is(this) && !level.isClientSide) {
            updateRedstonePower(level, pos, state);
        }
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighborBlock, BlockPos neighborPos, boolean movedByPiston) {
        if (!level.isClientSide) {
            updateRedstonePower(level, pos, state);
        }
    }

    public void updateRedstonePower(Level level, BlockPos pos, BlockState state) {
        RailKind kind = state.getValue(RAIL_KIND);
        if (kind != RailKind.POWERED && kind != RailKind.ACTIVATOR) {
            return;
        }
        Direction attachedFace = state.getValue(ATTACHED_FACE);
        Direction axisStep = null;
        if (level.getBlockEntity(pos) instanceof SplineRailAnchorBlockEntity be) {
            axisStep = attachedFace == Direction.DOWN
                    ? be.horizontalRailAxisDirection(true)
                    : be.cardinalHeadingDirection(true);
        }
        RailTopology.RailGraphView view = RailTopology.ofLevel(level);
        boolean powered = level.hasNeighborSignal(pos)
                || (axisStep != null && (RailTopology.findSignalAlongStrip(view, pos, attachedFace, axisStep, kind, 0)
                        || RailTopology.findSignalAlongStrip(view, pos, attachedFace, axisStep.getOpposite(), kind, 0)));
        if (powered != state.getValue(POWERED)) {
            level.setBlock(pos, state.setValue(POWERED, powered), Block.UPDATE_ALL);
            level.updateNeighborsAt(pos.relative(attachedFace), this);
            if (attachedFace == Direction.DOWN) {
                level.updateNeighborsAt(pos.above(), this);
            }
        }
    }

    public static boolean isCollinearFloorAnchor(Level level, BlockPos pos, Direction horizontalStep) {
        return RailTopology.isCollinearFloorAnchor(RailTopology.ofLevel(level), pos, horizontalStep);
    }

    public static boolean findSignalAlongStrip(
            Level level,
            BlockPos pos,
            BlockState state,
            Direction step,
            RailKind expectedKind,
            int depth
    ) {
        return RailTopology.findSignalAlongStrip(
                RailTopology.ofLevel(level), pos, state.getValue(ATTACHED_FACE), step, expectedKind, depth
        );
    }

    public static boolean isRailShapeCollinearWithStep(RailShape shape, Direction step) {
        return RailTopology.isRailShapeCollinearWithStep(shape, step);
    }

    public static boolean isRailShapeAscendingToward(RailShape shape, Direction step) {
        return RailTopology.isRailShapeAscendingToward(shape, step);
    }

    @Override
    protected boolean isSignalSource(BlockState state) {
        return state.getValue(RAIL_KIND) == RailKind.DETECTOR;
    }

    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return state.getValue(RAIL_KIND) == RailKind.DETECTOR && state.getValue(POWERED) ? 15 : 0;
    }

    @Override
    protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        if (state.getValue(RAIL_KIND) != RailKind.DETECTOR || !state.getValue(POWERED)) {
            return 0;
        }
        return direction == state.getValue(ATTACHED_FACE).getOpposite() ? 15 : 0;
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return state.getValue(RAIL_KIND) == RailKind.DETECTOR;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        if (state.getValue(RAIL_KIND) == RailKind.DETECTOR
                && state.getValue(POWERED)
                && level.getBlockEntity(pos) instanceof SplineRailAnchorBlockEntity be) {
            return be.getDetectorComparatorSignal();
        }
        return 0;
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (state.getValue(RAIL_KIND) == RailKind.DETECTOR && state.getValue(POWERED)) {
            if (level.getBlockEntity(pos) instanceof SplineRailAnchorBlockEntity be
                    && be.isDetectorStillOccupied(level.getGameTime())) {
                level.scheduleTick(pos, this, 10);
                return;
            }
            level.setBlock(pos, state.setValue(POWERED, false), Block.UPDATE_ALL);
            level.updateNeighborsAt(pos, this);
            level.updateNeighborsAt(pos.relative(state.getValue(ATTACHED_FACE)), this);
            level.updateNeighbourForOutputSignal(pos, this);
        }
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && player.isCreative()
                && level.getBlockEntity(pos) instanceof SplineRailAnchorBlockEntity be) {
            be.suppressDrops();
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock())) {
            if (!level.isClientSide && level.getBlockEntity(pos) instanceof SplineRailAnchorBlockEntity be) {
                boolean dropItems = !movedByPiston && !be.isDropsSuppressed();
                if (dropItems) {
                    dropRails(level, pos, state.getValue(RAIL_KIND).item(), 1);
                }
                for (SplineConnection connection : be.detachAllConnections(level)) {
                    if (dropItems && connection.railCost() > 0) {
                        dropRails(level, pos, connection.railKind().item(), connection.railCost());
                    }
                }
            }
            super.onRemove(state, level, pos, newState, movedByPiston);
        }
    }

    private static void dropRails(Level level, BlockPos pos, Item railItem, int count) {
        int remaining = count;
        int maxStack = railItem.getDefaultMaxStackSize();
        while (remaining > 0) {
            int dropCount = Math.min(remaining, maxStack);
            Containers.dropItemStack(level, pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D, new ItemStack(railItem, dropCount));
            remaining -= dropCount;
        }
    }

    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        // Drops are handled deterministically in onRemove (anchor rail + refunded spline segment rails).
        return Collections.emptyList();
    }

    @Override
    public ItemStack getCloneItemStack(BlockState state, HitResult target, LevelReader level, BlockPos pos, Player player) {
        return new ItemStack(state.getValue(RAIL_KIND).item());
    }
}
