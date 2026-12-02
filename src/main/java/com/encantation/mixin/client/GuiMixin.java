package com.encantation.mixin.client;

import com.encantation.oxygen.OxygenMechanicsHelper;
import com.encantation.turtle.TurtleUpgradeHelper;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
public abstract class GuiMixin {
    @Shadow
    @Final
    private static ResourceLocation AIR_SPRITE;

    @Shadow
    @Final
    private static ResourceLocation AIR_BURSTING_SPRITE;

    @Shadow
    @Final
    private Minecraft minecraft;

    @Shadow
    public int rightHeight;

    @Shadow
    protected abstract Player getCameraPlayer();

    @Inject(method = "renderAirLevel", at = @At("HEAD"), cancellable = true)
    private void encantation$renderMultiRowAirLevel(GuiGraphics guiGraphics, CallbackInfo ci) {
        Player player = this.getCameraPlayer();
        if (player == null) {
            return;
        }
        int maxAir = player.getMaxAirSupply();
        if (maxAir <= OxygenMechanicsHelper.VANILLA_BASE_MAX_AIR) {
            return;
        }

        ci.cancel();
        int rightX = guiGraphics.guiWidth() / 2 + 91;
        this.minecraft.getProfiler().push("air");
        int clampedAir = Math.min(player.getAirSupply(), maxAir);
        if (player.isEyeInFluid(FluidTags.WATER) || clampedAir < maxAir) {
            int baseY = guiGraphics.guiHeight() - this.rightHeight;
            int fullBubbles = TurtleUpgradeHelper.computeHudFullBubbles(clampedAir, maxAir);
            int totalBubbles = Math.min(
                    TurtleUpgradeHelper.computeHudTotalBubbles(clampedAir, maxAir),
                    TurtleUpgradeHelper.BUBBLES_PER_ROW * 6
            );
            int visibleRows = TurtleUpgradeHelper.computeHudVisibleRows(totalBubbles);

            if (totalBubbles > 0) {
                RenderSystem.enableBlend();
                for (int index = 0; index < totalBubbles; index++) {
                    int row = index / TurtleUpgradeHelper.BUBBLES_PER_ROW;
                    int col = index % TurtleUpgradeHelper.BUBBLES_PER_ROW;
                    int x = rightX - col * 8 - 9;
                    int y = baseY - row * 10;
                    ResourceLocation sprite = index < fullBubbles ? AIR_SPRITE : AIR_BURSTING_SPRITE;
                    guiGraphics.blitSprite(sprite, x, y, 9, 9);
                }
                RenderSystem.disableBlend();
            }
            this.rightHeight += 10 * visibleRows;
        }
        this.minecraft.getProfiler().pop();
    }
}
