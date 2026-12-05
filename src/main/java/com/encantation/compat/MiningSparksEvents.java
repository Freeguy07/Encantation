package com.encantation.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Server-side event listener that broadcasts Caverns &amp; Chasms mining sparks to other nearby
 * players in multiplayer when a player begins striking an unbreakable or wrong-tier block.
 */
public final class MiningSparksEvents {
    private MiningSparksEvents() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(MiningSparksEvents::onLeftClickBlock);
    }

    private static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (event.isCanceled()
                || event.getAction() != PlayerInteractEvent.LeftClickBlock.Action.START
                || event.getLevel().isClientSide()
                || !(event.getLevel() instanceof ServerLevel serverLevel)
                || !(event.getEntity() instanceof ServerPlayer serverPlayer)) {
            return;
        }
        BlockPos pos = event.getPos();
        Direction face = event.getFace();
        if (face == null) {
            return;
        }
        BlockState state = serverLevel.getBlockState(pos);
        if (MiningSparksHelper.shouldEmitMiningSparks(serverLevel, pos, state, serverPlayer)) {
            MiningSparksHelper.broadcastServerMiningSparks(serverLevel, serverPlayer, pos, face);
        }
    }
}
