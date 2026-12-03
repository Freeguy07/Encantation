package com.encantation.mixin;

import com.encantation.config.EncantationConfig;
import com.encantation.rail.RailPose;
import com.encantation.rail.SplineRailAnchorBlock;
import com.encantation.rail.SplineRailAnchorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MinecartItem;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MinecartItem.class)
public abstract class MinecartItemMixin {
    @Shadow
    @Final
    private AbstractMinecart.Type type;

    /**
     * Allows placing any vanilla Minecart directly onto floor, wall, or ceiling
     * {@link SplineRailAnchorBlock}s.
     */
    @Inject(method = "useOn", at = @At("HEAD"), cancellable = true)
    private void encantation$placeMinecartOnSplineAnchor(UseOnContext context, CallbackInfoReturnable<InteractionResult> cir) {
        Level level = context.getLevel();
        if (!EncantationConfig.isSplineRailsEnabled(level.isClientSide)) {
            return;
        }
        BlockPos pos = context.getClickedPos();
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof SplineRailAnchorBlock)) {
            return;
        }
        ItemStack stack = context.getItemInHand();
        Player player = context.getPlayer();
        if (player != null && !player.mayUseItemAt(pos, context.getClickedFace(), stack)) {
            cir.setReturnValue(InteractionResult.FAIL);
            return;
        }
        if (level instanceof ServerLevel serverLevel) {
            Vec3 spawnPos = Vec3.atCenterOf(pos);
            if (level.getBlockEntity(pos) instanceof SplineRailAnchorBlockEntity be) {
                RailPose pose = be.getAnchorPose();
                spawnPos = pose.position();
            }
            AbstractMinecart cart = AbstractMinecart.createMinecart(
                    serverLevel,
                    spawnPos.x,
                    spawnPos.y,
                    spawnPos.z,
                    this.type,
                    stack,
                    player
            );
            serverLevel.addFreshEntity(cart);
            serverLevel.gameEvent(GameEvent.ENTITY_PLACE, pos, GameEvent.Context.of(player, state));
        }
        if (player == null || !player.getAbilities().instabuild) {
            stack.shrink(1);
        }
        cir.setReturnValue(InteractionResult.sidedSuccess(level.isClientSide));
    }
}
