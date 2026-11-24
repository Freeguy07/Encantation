package com.encantation.mixin;

import com.encantation.sign.SignCoalHelper;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.SignItem;
import net.minecraft.world.level.block.SignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(SignItem.class)
public abstract class SignItemMixin {
    @WrapOperation(
            method = "updateCustomBlockEntityTag",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/block/SignBlock;openTextEdit(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/block/entity/SignBlockEntity;Z)V"
            )
    )
    private void encantation$requireCoalOnSignPlacement(
            SignBlock signBlock,
            Player player,
            SignBlockEntity signBlockEntity,
            boolean isFrontText,
            Operation<Void> original
    ) {
        if (SignCoalHelper.shouldRequireCoal(player)) {
            InteractionHand coalHand = SignCoalHelper.findCoalHand(player, null);
            if (coalHand == null) {
                return;
            }
            SignCoalHelper.recordPendingEdit(player, signBlockEntity, isFrontText, coalHand);
        }
        original.call(signBlock, player, signBlockEntity, isFrontText);
    }
}
