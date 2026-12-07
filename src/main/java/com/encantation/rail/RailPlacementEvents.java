package com.encantation.rail;

import com.encantation.config.EncantationConfig;
import com.encantation.network.EncantationNetwork;
import com.encantation.network.PlaceSplineRailPayload;
import com.encantation.network.SyncRailSelectionPayload;
import com.encantation.registry.ModBlocks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.DiodeBlock;
import net.minecraft.world.level.block.DragonEggBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.RailBlock;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Handles vanilla rail placement overhaul interactions:
 * <ul>
 *   <li>Top face of solid block (not in spline mode) -> 100% vanilla rail placement.</li>
 *   <li>Wall/ceiling face of solid block (not in spline mode) -> flush {@link SplineRailAnchorBlock} for all 4 rail types.</li>
 *   <li>Shift + Right-Clicking an existing rail with a normal vanilla rail -> enters Create-style bendy spline placement.</li>
 * </ul>
 */
public final class RailPlacementEvents {
    private static volatile BooleanSupplier clientSmoothCurveSupplier = () -> false;

    private RailPlacementEvents() {
    }

    public static void setClientSmoothCurveSupplier(BooleanSupplier supplier) {
        clientSmoothCurveSupplier = supplier != null ? supplier : () -> false;
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(RailPlacementEvents::onRightClickBlock);
        NeoForge.EVENT_BUS.addListener(RailPlacementEvents::onRightClickItem);
        NeoForge.EVENT_BUS.addListener(RailPlacementEvents::onPlayerTickPost);
        NeoForge.EVENT_BUS.addListener(RailPlacementEvents::onPlayerLoggedOut);
        NeoForge.EVENT_BUS.addListener(RailPlacementEvents::onPlayerChangedDimension);
        NeoForge.EVENT_BUS.addListener(RailPlacementEvents::onLevelUnload);
    }

    private static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof Level level) {
            SplineRailAnchorBlockEntity.clearSpatialIndex(level);
        }
    }

    private static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        Level level = event.getLevel();
        if (!EncantationConfig.isSplineRailsEnabled(level.isClientSide)) {
            return;
        }
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        Player player = event.getEntity();
        if (player.isSpectator() || !player.mayBuild()) {
            return;
        }
        ItemStack stack = event.getItemStack();
        RailKind heldKind = RailKind.fromItemStack(stack);
        if (heldKind == null) {
            return;
        }

        BlockPos clickedPos = event.getPos();
        Direction clickedFace = event.getFace();
        if (clickedFace == null) {
            return;
        }

        // Case 1: Already in spline placement mode (only possible while holding normal rails).
        if (heldKind.canCreateSpline()) {
            RailPlacementSession.Selection active = level.isClientSide
                    ? RailPlacementSession.getClientSelection(level)
                    : RailPlacementSession.getServerSelection(player);
            if (active != null) {
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
                if (level.isClientSide) {
                    EncantationNetwork.sendToServer(new PlaceSplineRailPayload(
                            clickedPos,
                            clickedFace,
                            player.getLookAngle(),
                            event.getHitVec().getLocation(),
                            clientSmoothCurveSupplier.getAsBoolean()
                    ));
                }
                return;
            }
        }

        BlockState clickedState = level.getBlockState(clickedPos);

        // Case 2: Shift + Right-Clicking an existing rail with a NORMAL vanilla rail enters spline placement mode.
        if (heldKind.canCreateSpline() && player.isShiftKeyDown() && RailPlacementSolver.isAnyRailBlock(clickedState)) {
            if (!level.mayInteract(player, clickedPos)) {
                return;
            }
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
            if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) {
                startSplineSelection(serverPlayer, level, clickedPos, clickedState);
            }
            return;
        }

        // Case 3: Clicking a wall or ceiling face of a sturdy block places a flush cardinal rail anchor (all 4 rail types).
        if (clickedFace != Direction.UP && !RailPlacementSolver.isAnyRailBlock(clickedState)) {
            if (shouldDeferToBlockInteraction(level, clickedPos, clickedState, player)) {
                return;
            }
            BlockPos placePos = clickedState.canBeReplaced() ? clickedPos : clickedPos.relative(clickedFace);
            if (!level.isInWorldBounds(placePos)
                    || !level.mayInteract(player, placePos)
                    || !player.mayUseItemAt(placePos, clickedFace, stack)) {
                return;
            }
            BlockState existing = level.getBlockState(placePos);
            if (!existing.canBeReplaced()) {
                return;
            }
            Direction attachedFace = clickedFace.getOpposite();
            BlockPos supportPos = placePos.relative(attachedFace);
            if (!level.getBlockState(supportPos).isFaceSturdy(level, supportPos, attachedFace.getOpposite())) {
                return;
            }
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
            if (!level.isClientSide) {
                RailPose placementPose = RailPose.resolveSurfacePlacementPose(
                        level,
                        placePos,
                        attachedFace,
                        player.getLookAngle(),
                        event.getHitVec().getLocation(),
                        !player.isShiftKeyDown()
                );
                if (placeOrGetAnchor(level, placePos, attachedFace, placementPose, heldKind) != null) {
                    if (!player.getAbilities().instabuild) {
                        stack.shrink(1);
                    }
                    level.playSound(null, placePos, SoundEvents.METAL_PLACE, SoundSource.BLOCKS, 0.9F, 1.1F);
                }
            }
        }
        // Case 4: Clicking top face of solid block -> falls through untouched to 100% vanilla rail placement!
    }

    public static boolean shouldDeferToBlockInteraction(Level level, BlockPos pos, BlockState state, Player player) {
        if (player.isShiftKeyDown()) {
            return false;
        }
        if (state.hasBlockEntity() || state.getMenuProvider(level, pos) != null) {
            return true;
        }
        if (state.is(BlockTags.DOORS) || state.is(BlockTags.TRAPDOORS) || state.is(BlockTags.FENCE_GATES)
                || state.is(BlockTags.BUTTONS) || state.is(BlockTags.BEDS)
                || state.is(BlockTags.CANDLES) || state.is(BlockTags.FLOWER_POTS)) {
            return true;
        }
        Block block = state.getBlock();
        return block instanceof LeverBlock || block instanceof DiodeBlock || block instanceof NoteBlock
                || block instanceof ComposterBlock || block instanceof CakeBlock
                || block instanceof RespawnAnchorBlock || block instanceof DragonEggBlock;
    }

    private static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        Level level = event.getLevel();
        if (!EncantationConfig.isSplineRailsEnabled(level.isClientSide) || event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        Player player = event.getEntity();
        if (!player.isShiftKeyDown()) {
            return;
        }
        if (!level.isClientSide && player instanceof ServerPlayer serverPlayer
                && RailPlacementSession.getServerSelection(serverPlayer) != null) {
            clearSelection(serverPlayer, true);
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
        } else if (level.isClientSide && RailPlacementSession.getClientSelection(level) != null) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
        }
    }

    private static void onPlayerTickPost(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (player.level().isClientSide || !(player instanceof ServerPlayer serverPlayer)) {
            return;
        }
        RailPlacementSession.Selection selection = RailPlacementSession.getServerSelection(serverPlayer);
        if (selection == null) {
            return;
        }
        RailKind held = RailKind.fromItemStack(serverPlayer.getMainHandItem());
        if (held == null || !held.canCreateSpline()) {
            clearSelection(serverPlayer, false);
            return;
        }
        if (serverPlayer.level().isLoaded(selection.startPos())
                && !RailPlacementSolver.isAnyRailBlock(serverPlayer.level().getBlockState(selection.startPos()))) {
            clearSelection(serverPlayer, false);
        }
    }

    private static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        RailPlacementSession.clearServerSelection(event.getEntity().getUUID());
    }

    private static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer) {
            clearSelection(serverPlayer, false);
        }
    }

    private static void startSplineSelection(ServerPlayer player, Level level, BlockPos pos, BlockState state) {
        Direction attachedFace = Direction.DOWN;
        RailPose startPose;
        if (state.getBlock() instanceof SplineRailAnchorBlock
                && level.getBlockEntity(pos) instanceof SplineRailAnchorBlockEntity be) {
            be.reconcileLoadedPartners();
            attachedFace = state.getValue(SplineRailAnchorBlock.ATTACHED_FACE);
            startPose = be.getAnchorPose();
            if (startPose.forward().dot(player.getLookAngle()) < 0.0D) {
                startPose = startPose.flippedForward();
            }
        } else {
            startPose = RailPlacementSolver.resolveVanillaAnchorPose(pos, state, player.getLookAngle());
        }

        boolean posFree = !RailPlacementSolver.isRailPortOccupied(level, pos, attachedFace, startPose, true);
        boolean negFree = !RailPlacementSolver.isRailPortOccupied(level, pos, attachedFace, startPose, false);
        if (!posFree && !negFree) {
            sendPlacementError(player, level, pos, "encantation.rail.status.rail_full");
            return;
        }
        if (!posFree) {
            startPose = startPose.flippedForward();
        }

        RailPlacementSession.Selection selection = new RailPlacementSession.Selection(level.dimension(), pos.immutable(), startPose);
        RailPlacementSession.setServerSelection(player, selection);
        EncantationNetwork.sendToPlayer(player, SyncRailSelectionPayload.of(selection));
        level.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.55F, 1.55F);
        player.displayClientMessage(Component.translatable("encantation.rail.status.start_selected").withStyle(ChatFormatting.GREEN), true);
    }

    /**
     * Authoritative server-side spline placement confirmation triggered by {@link PlaceSplineRailPayload}.
     */
    public static void handleConfirmPlacement(
            ServerPlayer player,
            BlockPos clickedPos,
            Direction clickedFace,
            Vec3 playerLook,
            Vec3 hitLocation,
            boolean smoothCurve
    ) {
        if (!EncantationConfig.isSplineRailsEnabled(false) || player.isSpectator() || !player.mayBuild()) {
            clearSelection(player, false);
            return;
        }
        RailKind held = RailKind.fromItemStack(player.getMainHandItem());
        if (held == null || !held.canCreateSpline()) {
            clearSelection(player, false);
            return;
        }
        RailPlacementSession.Selection selection = RailPlacementSession.getServerSelection(player);
        if (selection == null) {
            return;
        }
        Level level = player.level();
        if (!level.isLoaded(selection.startPos()) || !level.isLoaded(clickedPos)) {
            return;
        }
        // Validate clickedPos against actual player block-interaction range (honoring hoe extra reach)
        // and bound startPos within maxSplineLength + reach so spoofed packets cannot place remotely.
        if (!player.canInteractWithBlock(clickedPos, 4.0D)) {
            return;
        }
        int maxSpanReach = EncantationConfig.getSplineRailMaxLength(false) + 16;
        if (selection.startPos().distSqr(clickedPos) > (double) maxSpanReach * maxSpanReach) {
            return;
        }

        RailPlacementSolver.Result result = RailPlacementSolver.solve(
                level,
                player,
                selection,
                clickedPos,
                clickedFace,
                playerLook,
                hitLocation,
                smoothCurve
        );

        if (!result.valid() || result.curve() == null) {
            sendPlacementError(player, level, clickedPos, result.statusTranslationKey(),
                    result.requiredRails(), result.availableRails());
            return;
        }

        if (!level.isInWorldBounds(result.startPos())
                || !level.isInWorldBounds(result.endPos())
                || !level.mayInteract(player, result.startPos())
                || !level.mayInteract(player, result.endPos())
                || !player.mayUseItemAt(result.endPos(), clickedFace, player.getMainHandItem())) {
            sendPlacementError(player, level, clickedPos, "encantation.rail.status.blocked");
            return;
        }

        // Straight ground placements on sturdy terrain become real vanilla rails instead of a spline.
        if (result.straightVanillaGround()) {
            List<BlockPos> vanillaPositions = RailPlacementSolver.resolveStraightGroundVanillaPositions(level, player, result);
            Direction step = RailPlacementSolver.detectStraightGroundDirection(
                    result.startPos(), result.startAttachedFace(), result.resolvedStartPose(),
                    result.endPos(), result.endAttachedFace(), result.resolvedEndPose()
            );
            if (!vanillaPositions.isEmpty() && step != null) {
                int railCost = vanillaPositions.size();
                if (!RailPlacementSolver.consumeNormalRails(player, railCost)) {
                    sendPlacementError(player, level, clickedPos, "encantation.rail.status.not_enough_rails",
                            railCost, result.availableRails());
                    return;
                }
                placeStraightVanillaRails(level, vanillaPositions, step, result.startPos(), result.endPos(), result.endIsExistingRail());
                level.playSound(null, result.endPos(), SoundEvents.METAL_PLACE, SoundSource.BLOCKS, 1.0F, 1.05F);
                player.displayClientMessage(
                        Component.translatable("encantation.rail.status.placed_straight", railCost).withStyle(ChatFormatting.GREEN),
                        true
                );
                clearSelection(player, false);
                return;
            }
        }

        // Take payment before mutating the world so a failed payment never leaves converted anchors.
        if (!RailPlacementSolver.consumeNormalRails(player, result.requiredRails())) {
            sendPlacementError(player, level, clickedPos, "encantation.rail.status.not_enough_rails",
                    result.requiredRails(), result.availableRails());
            return;
        }

        SplineRailAnchorBlockEntity startBe = placeOrGetAnchor(
                level, result.startPos(), result.startAttachedFace(), result.resolvedStartPose(), RailKind.NORMAL
        );
        SplineRailAnchorBlockEntity endBe = placeOrGetAnchor(level, result.endPos(), result.endAttachedFace(), result.resolvedEndPose(), RailKind.NORMAL);
        if (startBe == null || endBe == null) {
            refundNormalRails(player, result.requiredRails());
            return;
        }

        // Subtract 1 when creating a new end anchor (which already drops 1 rail when broken) so breaking both anchors refunds exact rails spent.
        int spanRailCost = Math.max(0, result.requiredRails() - (result.endIsExistingRail() ? 0 : 1));
        SplineConnection primary = SplineConnection.fromCurve(result.startPos(), result.endPos(), result.curve(), RailKind.NORMAL, spanRailCost);
        startBe.addConnection(primary);
        endBe.addConnection(primary.secondary());

        level.playSound(null, result.endPos(), SoundEvents.METAL_PLACE, SoundSource.BLOCKS, 1.0F, 1.05F);
        player.displayClientMessage(
                Component.translatable("encantation.rail.status.placed", result.requiredRails()).withStyle(ChatFormatting.GREEN),
                true
        );
        clearSelection(player, false);
    }

    private static void placeStraightVanillaRails(
            Level level,
            List<BlockPos> positions,
            Direction step,
            BlockPos startPos,
            BlockPos endPos,
            boolean endIsExistingRail
    ) {
        RailShape straightShape = step.getAxis() == Direction.Axis.X ? RailShape.EAST_WEST : RailShape.NORTH_SOUTH;
        maybeConvertUnconnectedFloorAnchorToVanilla(level, startPos, straightShape);
        if (endIsExistingRail) {
            maybeConvertUnconnectedFloorAnchorToVanilla(level, endPos, straightShape);
        }

        for (BlockPos pos : positions) {
            boolean waterlogged = level.getFluidState(pos).getType() == Fluids.WATER;
            level.setBlock(pos, RailKind.NORMAL.vanillaStraightState(straightShape, waterlogged), Block.UPDATE_ALL);
        }
        // Second pass locks any newly placed rail that auto-curved into an unrelated adjacent side rail.
        for (BlockPos pos : positions) {
            BlockState current = level.getBlockState(pos);
            if (current.is(Blocks.RAIL) && current.getValue(RailBlock.SHAPE) != straightShape) {
                level.setBlock(pos, current.setValue(RailBlock.SHAPE, straightShape), Block.UPDATE_ALL);
            }
        }
    }

    private static void maybeConvertUnconnectedFloorAnchorToVanilla(Level level, BlockPos pos, RailShape straightShape) {
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof SplineRailAnchorBlock)
                || state.getValue(SplineRailAnchorBlock.ATTACHED_FACE) != Direction.DOWN) {
            return;
        }
        if (!(level.getBlockEntity(pos) instanceof SplineRailAnchorBlockEntity be) || be.hasConnections()) {
            return;
        }
        if (!Block.canSupportRigidBlock(level, pos.below())) {
            return;
        }
        RailKind kind = state.getValue(SplineRailAnchorBlock.RAIL_KIND);
        boolean waterlogged = state.getValue(SplineRailAnchorBlock.WATERLOGGED);
        be.suppressDrops();
        level.setBlock(pos, kind.vanillaStraightState(straightShape, waterlogged), Block.UPDATE_ALL);
    }

    /**
     * Single canonical anchor-placement path shared by flush wall/ceiling placement and spline
     * endpoint conversion. Ensures identical blockstate, pose, redstone power, and neighbor updates.
     */
    @Nullable
    private static SplineRailAnchorBlockEntity placeOrGetAnchor(
            Level level,
            BlockPos pos,
            Direction fallbackAttachedFace,
            RailPose pose,
            RailKind defaultKind
    ) {
        BlockState current = level.getBlockState(pos);
        if (current.getBlock() instanceof SplineRailAnchorBlock
                && level.getBlockEntity(pos) instanceof SplineRailAnchorBlockEntity existingBe) {
            return existingBe;
        }

        RailKind preservedKind = RailKind.fromBlockState(current);
        if (preservedKind == null) {
            preservedKind = defaultKind;
        }
        Direction attachedFace = current.getBlock() instanceof BaseRailBlock ? Direction.DOWN : fallbackAttachedFace;
        boolean waterlogged = level.getFluidState(pos).getType() == Fluids.WATER;

        SplineRailAnchorBlock anchorBlock = ModBlocks.SPLINE_RAIL_ANCHOR.get();
        BlockState anchorState = anchorBlock.defaultBlockState()
                .setValue(SplineRailAnchorBlock.ATTACHED_FACE, attachedFace)
                .setValue(SplineRailAnchorBlock.RAIL_KIND, preservedKind)
                .setValue(SplineRailAnchorBlock.WATERLOGGED, waterlogged);
        level.setBlock(pos, anchorState, Block.UPDATE_ALL);
        if (level.getBlockEntity(pos) instanceof SplineRailAnchorBlockEntity be) {
            be.setAnchorPose(pose);
            anchorBlock.updateRedstonePower(level, pos, level.getBlockState(pos));
            level.updateNeighborsAt(pos, anchorBlock);
            level.updateNeighborsAt(pos.relative(attachedFace), anchorBlock);
            if (attachedFace == Direction.DOWN) {
                level.updateNeighborsAt(pos.above(), anchorBlock);
            }
            return be;
        }
        return null;
    }

    private static void sendPlacementError(
            ServerPlayer player,
            Level level,
            BlockPos soundPos,
            String translationKey,
            Object... args
    ) {
        player.displayClientMessage(
                Component.translatable(translationKey, args).withStyle(ChatFormatting.RED),
                true
        );
        level.playSound(null, soundPos, SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.BLOCKS, 0.5F, 0.6F);
    }

    private static void refundNormalRails(ServerPlayer player, int count) {
        if (player.getAbilities().instabuild || count <= 0) {
            return;
        }
        int remaining = count;
        int maxStack = Items.RAIL.getDefaultMaxStackSize();
        while (remaining > 0) {
            int give = Math.min(remaining, maxStack);
            player.getInventory().placeItemBackInInventory(new ItemStack(Items.RAIL, give));
            remaining -= give;
        }
    }

    private static void clearSelection(ServerPlayer player, boolean showMessage) {
        RailPlacementSession.clearServerSelection(player.getUUID());
        EncantationNetwork.sendToPlayer(player, SyncRailSelectionPayload.cleared());
        if (showMessage) {
            player.displayClientMessage(Component.translatable("encantation.rail.status.cancelled").withStyle(ChatFormatting.GRAY), true);
        }
    }
}
