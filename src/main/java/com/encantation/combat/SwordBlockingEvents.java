package com.encantation.combat;

import com.encantation.Encantation;
import com.encantation.compat.ModestMealsCompat;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

@EventBusSubscriber(modid = Encantation.MODID)
public final class SwordBlockingEvents {
    private SwordBlockingEvents() {
    }

    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        Player player = event.getEntity();
        InteractionHand hand = event.getHand();
        ItemStack stack = event.getItemStack();

        if (player.isSpectator()
                || player.isUsingItem()
                || !SwordBlockingHelper.canSwordBlock(stack)
                || !ModestMealsCompat.canStartSwordBlocking(player)) {
            return;
        }

        if (hand == InteractionHand.MAIN_HAND
                && SwordBlockingHelper.shouldYieldToOffhand(player, player.getOffhandItem())) {
            return;
        }

        player.startUsingItem(hand);
        SwordBlockingHelper.stopSprintingIfBlocking(player);
        event.setCancellationResult(InteractionResult.CONSUME);
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onUseItemStart(LivingEntityUseItemEvent.Start event) {
        if (event.getEntity() instanceof Player player
                && player.isSprinting()
                && SwordBlockingHelper.isBlockingItem(event.getItem())) {
            player.setSprinting(false);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onPlayerTickPost(PlayerTickEvent.Post event) {
        SwordBlockingHelper.stopSprintingIfBlocking(event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onLivingDamagePre(LivingDamageEvent.Pre event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        float damageBeforeBlock = event.getNewDamage();
        if (damageBeforeBlock <= 0.0F) {
            return;
        }

        var source = event.getSource();
        if (!SwordBlockingHelper.isBlockablePhysicalDamage(source)) {
            return;
        }

        boolean swordBlock = SwordBlockingHelper.isSwordBlocking(player);
        boolean shieldSideOrBackBlock = !swordBlock
                && SwordBlockingHelper.isShieldBlocking(player)
                && event.getContainer().getBlockedDamage() <= 0.0F
                && !player.isDamageSourceBlocked(source)
                && !SwordBlockingHelper.isPiercingArrow(source);

        if (swordBlock || shieldSideOrBackBlock) {
            float reducedDamage = damageBeforeBlock * SwordBlockingHelper.DAMAGE_MULTIPLIER;
            float blockedDamage = damageBeforeBlock - reducedDamage;
            event.setNewDamage(reducedDamage);
            SwordBlockingHelper.hurtBlockingItem(player, blockedDamage);
        }
    }
}
