package com.encantation.mixin;

import com.encantation.combat.SwordBlockingHelper;
import com.encantation.config.EncantationConfig;
import com.encantation.equipment.BrokenItemHelper;
import com.encantation.equipment.EquipmentHandlingHelper;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.Consumer;

@Mixin(ItemStack.class)
public abstract class ItemStackMixin {
    @Inject(method = "getUseAnimation", at = @At("RETURN"), cancellable = true)
    private void encantation$getSwordBlockUseAnimation(CallbackInfoReturnable<UseAnim> cir) {
        if (cir.getReturnValue() == UseAnim.NONE
                && SwordBlockingHelper.canSwordBlock((ItemStack) (Object) this)) {
            cir.setReturnValue(UseAnim.BLOCK);
        }
    }

    @Inject(method = "getUseDuration", at = @At("RETURN"), cancellable = true)
    private void encantation$getSwordBlockUseDuration(LivingEntity entity, CallbackInfoReturnable<Integer> cir) {
        if (cir.getReturnValueI() <= 0
                && SwordBlockingHelper.canSwordBlock((ItemStack) (Object) this)) {
            cir.setReturnValue(SwordBlockingHelper.SWORD_BLOCK_DURATION);
        }
    }

    @Inject(method = "getDestroySpeed", at = @At("HEAD"), cancellable = true)
    private void encantation$bareHandSpeedWhenBroken(BlockState state, CallbackInfoReturnable<Float> cir) {
        if (BrokenItemHelper.isBroken((ItemStack) (Object) this)) {
            cir.setReturnValue(1.0F);
        }
    }

    @Inject(method = "isCorrectToolForDrops", at = @At("HEAD"), cancellable = true)
    private void encantation$failHarvestWhenBroken(BlockState state, CallbackInfoReturnable<Boolean> cir) {
        if (BrokenItemHelper.isBroken((ItemStack) (Object) this)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "mineBlock", at = @At("HEAD"), cancellable = true)
    private void encantation$skipMineBlockWhenBroken(
            Level level,
            BlockState state,
            BlockPos pos,
            Player player,
            CallbackInfo ci
    ) {
        if (BrokenItemHelper.isBroken((ItemStack) (Object) this, level.isClientSide())) {
            ci.cancel();
        }
    }

    @Inject(method = "interactLivingEntity", at = @At("HEAD"), cancellable = true)
    private void encantation$skipEntityToolInteractWhenBroken(
            Player player,
            LivingEntity entity,
            InteractionHand usedHand,
            CallbackInfoReturnable<InteractionResult> cir
    ) {
        if (BrokenItemHelper.isBroken((ItemStack) (Object) this, player.level().isClientSide())) {
            cir.setReturnValue(InteractionResult.PASS);
        }
    }

    @Inject(method = "hurtEnemy", at = @At("HEAD"), cancellable = true)
    private void encantation$skipHurtEnemyWhenBroken(
            LivingEntity target,
            Player attacker,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (BrokenItemHelper.isBroken((ItemStack) (Object) this, attacker.level().isClientSide())) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "postHurtEnemy", at = @At("HEAD"), cancellable = true)
    private void encantation$skipPostHurtEnemyWhenBroken(
            LivingEntity target,
            Player attacker,
            CallbackInfo ci
    ) {
        if (BrokenItemHelper.isBroken((ItemStack) (Object) this, attacker.level().isClientSide())) {
            ci.cancel();
        }
    }

    @WrapOperation(
            method = "hurtEnemy",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/item/Item;hurtEnemy(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;)Z"
            )
    )
    private boolean encantation$trackEnemyHitDuringHurtEnemy(
            Item item,
            ItemStack stack,
            LivingEntity target,
            LivingEntity attacker,
            Operation<Boolean> original
    ) {
        EquipmentHandlingHelper.enterEnemyHit();
        try {
            return original.call(item, stack, target, attacker);
        } finally {
            EquipmentHandlingHelper.exitEnemyHit();
        }
    }

    @WrapOperation(
            method = "postHurtEnemy",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/item/Item;postHurtEnemy(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;)V"
            )
    )
    private void encantation$trackEnemyHitDuringPostHurtEnemy(
            Item item,
            ItemStack stack,
            LivingEntity target,
            LivingEntity attacker,
            Operation<Void> original
    ) {
        EquipmentHandlingHelper.enterEnemyHit();
        try {
            original.call(item, stack, target, attacker);
        } finally {
            EquipmentHandlingHelper.exitEnemyHit();
        }
    }

    @ModifyVariable(
            method = "hurtAndBreak(ILnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/EquipmentSlot;)V",
            at = @At("HEAD"),
            argsOnly = true,
            ordinal = 0
    )
    private int encantation$suppressExtraEnemyHitDurability(
            int amount,
            @Local(argsOnly = true) LivingEntity entity
    ) {
        if (!EquipmentHandlingHelper.isInEnemyHit()) {
            return amount;
        }
        boolean enabled = EncantationConfig.isNoExtraWeaponDurabilityLossEnabled(entity.level().isClientSide());
        return EquipmentHandlingHelper.resolveEnemyHitDurabilityDamage(amount, enabled);
    }

    @Inject(
            method = "hurtAndBreak(ILnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;Ljava/util/function/Consumer;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void encantation$preventFurtherDamageWhileBroken(
            int damage,
            ServerLevel level,
            @Nullable LivingEntity entity,
            Consumer<Item> onBreak,
            CallbackInfo ci
    ) {
        if (damage > 0 && BrokenItemHelper.isBroken((ItemStack) (Object) this, false)) {
            ci.cancel();
        }
    }

    @Inject(
            method = "hurtAndBreak(ILnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;Ljava/util/function/Consumer;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/item/ItemStack;setDamageValue(I)V"
            ),
            cancellable = true
    )
    private void encantation$freezeBrokenItemOnBreak(
            int damage,
            ServerLevel level,
            @Nullable LivingEntity entity,
            Consumer<Item> onBreak,
            CallbackInfo ci
    ) {
        if (damage <= 0) {
            return;
        }
        ItemStack self = (ItemStack) (Object) this;
        if (!BrokenItemHelper.isEligible(self, false)) {
            return;
        }
        BrokenItemHelper.DamageResolution resolution = BrokenItemHelper.resolveDurabilityDamage(
                self.getDamageValue(),
                damage,
                self.getMaxDamage()
        );
        if (resolution.alreadyBroken()) {
            ci.cancel();
            return;
        }
        if (resolution.transitionedToBroken()) {
            self.setDamageValue(resolution.clampedDamage());
            BrokenItemHelper.notifyBrokenTransition(self, level, entity);
            ci.cancel();
        }
    }
}
