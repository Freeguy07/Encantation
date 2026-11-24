package com.encantation.mixin;

import com.encantation.sign.SignCoalHelper;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SignApplicator;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SignBlock.class)
public abstract class SignBlockMixin {
    @Shadow
    private boolean otherPlayerIsEditingSign(Player player, SignBlockEntity signEntity) {
        throw new AssertionError();
    }

    @Shadow
    private boolean hasEditableText(Player player, SignBlockEntity signEntity, boolean isFrontText) {
        throw new AssertionError();
    }

    @Shadow
    public abstract void openTextEdit(Player player, SignBlockEntity signEntity, boolean isFrontText);

    @Inject(method = "useItemOn", at = @At("HEAD"), cancellable = true)
    private void encantation$requireCoalToEditSign(
            ItemStack stack,
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            InteractionHand hand,
            BlockHitResult hitResult,
            CallbackInfoReturnable<ItemInteractionResult> cir
    ) {
        if (!SignCoalHelper.shouldRequireCoal(player)) {
            return;
        }
        if (!(level.getBlockEntity(pos) instanceof SignBlockEntity signBlockEntity)) {
            return;
        }
        if (signBlockEntity.isWaxed() || stack.getItem() instanceof SignApplicator) {
            return;
        }

        boolean isFrontText = signBlockEntity.isFacingFrontText(player);
        if (SignCoalHelper.isCoalItem(stack)) {
            if (level.isClientSide()) {
                cir.setReturnValue(ItemInteractionResult.CONSUME);
                return;
            }
            if (signBlockEntity.executeClickCommandsIfPresent(player, level, pos, isFrontText)) {
                cir.setReturnValue(ItemInteractionResult.SUCCESS);
                return;
            }
            if (!this.otherPlayerIsEditingSign(player, signBlockEntity)
                    && player.mayBuild()
                    && this.hasEditableText(player, signBlockEntity, isFrontText)) {
                SignCoalHelper.recordPendingEdit(player, signBlockEntity, isFrontText, hand);
                this.openTextEdit(player, signBlockEntity, isFrontText);
                cir.setReturnValue(ItemInteractionResult.SUCCESS);
                return;
            }
            cir.setReturnValue(ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION);
            return;
        }

        if (!signBlockEntity.getText(isFrontText).hasAnyClickCommands(player)) {
            cir.setReturnValue(ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION);
        }
    }

    @WrapOperation(
            method = "useWithoutItem",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/block/SignBlock;hasEditableText(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/block/entity/SignBlockEntity;Z)Z"
            )
    )
    private boolean encantation$preventBareRightClickSignEdit(
            SignBlock instance,
            Player player,
            SignBlockEntity signBlockEntity,
            boolean isFrontText,
            Operation<Boolean> original
    ) {
        if (SignCoalHelper.shouldRequireCoal(player)) {
            return false;
        }
        return original.call(instance, player, signBlockEntity, isFrontText);
    }
}
