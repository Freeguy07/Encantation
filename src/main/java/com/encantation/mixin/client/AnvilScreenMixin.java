package com.encantation.mixin.client;

import com.encantation.anvil.AnvilMenuExtension;
import com.encantation.client.gui.AnvilScreenExtension;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import net.minecraft.client.gui.screens.inventory.CyclingSlotBackground;
import net.minecraft.client.gui.screens.inventory.ItemCombinerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundRenameItemPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SmithingTemplateItem;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Updates {@link AnvilScreen} for the reworked 4-slot Anvil layout:
 * <ul>
 *     <li>Renders 4 symmetrically spaced slots (Template, Item, Material, Output) sampled directly
 *         from {@code anvil.png} so custom/dark GUI resource packs match seamlessly.</li>
 *     <li>Displays Smithing-style cycling hint icons and onboarding tooltips for the template/base/addition slots.</li>
 *     <li>Removes XP cost and "Too Expensive!" labels and binds the rename box to the Item slot (slot 1).</li>
 * </ul>
 */
@Mixin(AnvilScreen.class)
public abstract class AnvilScreenMixin extends ItemCombinerScreen<AnvilMenu> implements AnvilScreenExtension {
    @Shadow
    @Final
    private static ResourceLocation TEXT_FIELD_SPRITE;

    @Shadow
    @Final
    private static ResourceLocation TEXT_FIELD_DISABLED_SPRITE;

    @Shadow
    @Final
    private static ResourceLocation ERROR_SPRITE;

    @Shadow
    @Final
    private static ResourceLocation ANVIL_LOCATION;

    @Shadow
    private EditBox name;

    @Unique
    private static final ResourceLocation ENCANTATION$EMPTY_SLOT_TRIM =
            ResourceLocation.withDefaultNamespace("item/empty_slot_smithing_template_armor_trim");
    @Unique
    private static final ResourceLocation ENCANTATION$EMPTY_SLOT_UPGRADE =
            ResourceLocation.withDefaultNamespace("item/empty_slot_smithing_template_netherite_upgrade");
    @Unique
    private static final List<ResourceLocation> ENCANTATION$EMPTY_SLOT_TEMPLATES =
            List.of(ENCANTATION$EMPTY_SLOT_TRIM, ENCANTATION$EMPTY_SLOT_UPGRADE);
    @Unique
    private static final Component ENCANTATION$MISSING_TEMPLATE_TOOLTIP =
            Component.translatable("container.upgrade.missing_template_tooltip");
    @Unique
    private static final int ENCANTATION$TOOLTIP_WIDTH = 115;

    @Unique
    private static final int ENCANTATION$PLUS_X = 64;
    @Unique
    private static final int ENCANTATION$PLUS_Y = 49;
    @Unique
    private static final int ENCANTATION$ARROW_X = 110;
    @Unique
    private static final int ENCANTATION$ARROW_Y = 48;
    @Unique
    private static final int ENCANTATION$ERROR_X = 107;
    @Unique
    private static final int ENCANTATION$ERROR_Y = 45;

    @Unique
    private final CyclingSlotBackground encantation$templateIcon =
            new CyclingSlotBackground(AnvilMenuExtension.REWORK_TEMPLATE_SLOT);
    @Unique
    private final CyclingSlotBackground encantation$baseIcon =
            new CyclingSlotBackground(AnvilMenuExtension.REWORK_ITEM_SLOT);
    @Unique
    private final CyclingSlotBackground encantation$additionalIcon =
            new CyclingSlotBackground(AnvilMenuExtension.REWORK_MATERIAL_SLOT);

    protected AnvilScreenMixin(AnvilMenu menu, Inventory playerInventory, Component title, ResourceLocation menuResource) {
        super(menu, playerInventory, title, menuResource);
    }

    @Unique
    private boolean encantation$isReworkEnabled() {
        return this.menu instanceof AnvilMenuExtension ext && ext.encantation$isReworkEnabled();
    }

    @Unique
    @Nullable
    private SmithingTemplateItem encantation$getTemplateItem() {
        ItemStack stack = this.menu.getSlot(AnvilMenuExtension.REWORK_TEMPLATE_SLOT).getItem();
        if (!stack.isEmpty() && stack.getItem() instanceof SmithingTemplateItem templateItem) {
            return templateItem;
        }
        return null;
    }

    @Inject(method = "subInit", at = @At("TAIL"))
    private void encantation$bindRenameBoxToItemSlot(CallbackInfo ci) {
        if (this.encantation$isReworkEnabled()) {
            this.name.setEditable(this.menu.getSlot(AnvilMenuExtension.REWORK_ITEM_SLOT).hasItem());
        }
    }

    @Inject(method = "onNameChanged", at = @At("HEAD"), cancellable = true)
    private void encantation$onNameChangedForItemSlot(String newName, CallbackInfo ci) {
        if (!this.encantation$isReworkEnabled()) {
            return;
        }
        ci.cancel();
        Slot itemSlot = this.menu.getSlot(AnvilMenuExtension.REWORK_ITEM_SLOT);
        if (itemSlot.hasItem()) {
            String effective = newName;
            if (!itemSlot.getItem().has(DataComponents.CUSTOM_NAME)
                    && newName.equals(itemSlot.getItem().getHoverName().getString())) {
                effective = "";
            }
            if (this.menu.setItemName(effective) && this.minecraft != null && this.minecraft.player != null) {
                this.minecraft.player.connection.send(new ServerboundRenameItemPacket(effective));
            }
        }
    }

    @Inject(method = "slotChanged", at = @At("HEAD"), cancellable = true)
    private void encantation$slotChangedForItemSlot(AbstractContainerMenu container, int slotInd, ItemStack stack, CallbackInfo ci) {
        if (!this.encantation$isReworkEnabled()) {
            return;
        }
        ci.cancel();
        if (slotInd == AnvilMenuExtension.REWORK_ITEM_SLOT) {
            this.name.setValue(stack.isEmpty() ? "" : stack.getHoverName().getString());
            this.name.setEditable(!stack.isEmpty());
            this.setFocused(this.name);
        }
    }

    @Inject(method = "renderLabels", at = @At("HEAD"), cancellable = true)
    private void encantation$hideXpCostLabel(GuiGraphics guiGraphics, int mouseX, int mouseY, CallbackInfo ci) {
        if (!this.encantation$isReworkEnabled()) {
            return;
        }
        super.renderLabels(guiGraphics, mouseX, mouseY);
        ci.cancel();
    }

    @Inject(method = "renderBg", at = @At("HEAD"), cancellable = true)
    private void encantation$renderReworkedAnvilBg(GuiGraphics guiGraphics, float partialTick, int mouseX, int mouseY, CallbackInfo ci) {
        if (!this.encantation$isReworkEnabled()) {
            return;
        }
        ci.cancel();

        int x = this.leftPos;
        int y = this.topPos;
        guiGraphics.blit(ANVIL_LOCATION, x, y, 0, 0, this.imageWidth, this.imageHeight);

        // Erase vanilla's 3-slot row (x=7..168, y=44..65) using anvil.png's own uniform background strip (y=66..81)
        guiGraphics.blit(ANVIL_LOCATION, x + 7, y + 44, 7, 66, 162, 16);
        guiGraphics.blit(ANVIL_LOCATION, x + 7, y + 50, 7, 66, 162, 16);

        // Draw all 4 18x18 slot frames sampled directly from anvil.png (u=26, v=46)
        guiGraphics.blit(ANVIL_LOCATION, x + AnvilMenuExtension.REWORK_TEMPLATE_SLOT_X - 1, y + AnvilMenuExtension.REWORK_SLOT_Y - 1, 26, 46, 18, 18);
        guiGraphics.blit(ANVIL_LOCATION, x + AnvilMenuExtension.REWORK_ITEM_SLOT_X - 1, y + AnvilMenuExtension.REWORK_SLOT_Y - 1, 26, 46, 18, 18);
        guiGraphics.blit(ANVIL_LOCATION, x + AnvilMenuExtension.REWORK_MATERIAL_SLOT_X - 1, y + AnvilMenuExtension.REWORK_SLOT_Y - 1, 26, 46, 18, 18);
        guiGraphics.blit(ANVIL_LOCATION, x + AnvilMenuExtension.REWORK_RESULT_SLOT_X - 1, y + AnvilMenuExtension.REWORK_SLOT_Y - 1, 26, 46, 18, 18);

        // Draw '+' (u=53, v=49, 13x13) and '->' (u=102, v=48, 22x15)
        guiGraphics.blit(ANVIL_LOCATION, x + ENCANTATION$PLUS_X, y + ENCANTATION$PLUS_Y, 53, 49, 13, 13);
        guiGraphics.blit(ANVIL_LOCATION, x + ENCANTATION$ARROW_X, y + ENCANTATION$ARROW_Y, 102, 48, 22, 15);

        // Render Smithing-style cycling slot hint icons
        this.encantation$templateIcon.render(this.menu, guiGraphics, partialTick, x, y);
        this.encantation$baseIcon.render(this.menu, guiGraphics, partialTick, x, y);
        this.encantation$additionalIcon.render(this.menu, guiGraphics, partialTick, x, y);

        // Render active/disabled text field background based on the Item slot (slot 1)
        boolean hasItem = this.menu.getSlot(AnvilMenuExtension.REWORK_ITEM_SLOT).hasItem();
        guiGraphics.blitSprite(hasItem ? TEXT_FIELD_SPRITE : TEXT_FIELD_DISABLED_SPRITE, x + 59, y + 20, 110, 16);

        this.renderErrorIcon(guiGraphics, x, y);
    }

    @Inject(method = "renderErrorIcon", at = @At("HEAD"), cancellable = true)
    private void encantation$renderReworkedErrorIcon(GuiGraphics guiGraphics, int x, int y, CallbackInfo ci) {
        if (!this.encantation$isReworkEnabled()) {
            return;
        }
        ci.cancel();
        boolean hasItem = this.menu.getSlot(AnvilMenuExtension.REWORK_ITEM_SLOT).hasItem();
        boolean hasMaterial = this.menu.getSlot(AnvilMenuExtension.REWORK_MATERIAL_SLOT).hasItem();
        boolean hasResult = this.menu.getSlot(this.menu.getResultSlot()).hasItem();

        if (!hasResult && hasItem && hasMaterial) {
            guiGraphics.blitSprite(ERROR_SPRITE, x + ENCANTATION$ERROR_X, y + ENCANTATION$ERROR_Y, 28, 21);
        }
    }

    @Override
    public void encantation$tickReworkedHints() {
        if (!this.encantation$isReworkEnabled()) {
            return;
        }
        SmithingTemplateItem template = this.encantation$getTemplateItem();
        this.encantation$templateIcon.tick(ENCANTATION$EMPTY_SLOT_TEMPLATES);
        this.encantation$baseIcon.tick(template != null ? template.getBaseSlotEmptyIcons() : List.of());
        this.encantation$additionalIcon.tick(template != null ? template.getAdditionalSlotEmptyIcons() : List.of());
    }

    @Override
    public void encantation$renderReworkedTooltips(GuiGraphics guiGraphics, int mouseX, int mouseY) {
        if (!this.encantation$isReworkEnabled() || this.hoveredSlot == null || this.hoveredSlot.hasItem()) {
            return;
        }
        Component tooltip = null;
        ItemStack templateStack = this.menu.getSlot(AnvilMenuExtension.REWORK_TEMPLATE_SLOT).getItem();
        if (templateStack.isEmpty()) {
            if (this.hoveredSlot.index == AnvilMenuExtension.REWORK_TEMPLATE_SLOT) {
                tooltip = ENCANTATION$MISSING_TEMPLATE_TOOLTIP;
            }
        } else if (templateStack.getItem() instanceof SmithingTemplateItem templateItem) {
            if (this.hoveredSlot.index == AnvilMenuExtension.REWORK_ITEM_SLOT) {
                tooltip = templateItem.getBaseSlotDescription();
            } else if (this.hoveredSlot.index == AnvilMenuExtension.REWORK_MATERIAL_SLOT) {
                tooltip = templateItem.getAdditionSlotDescription();
            }
        }
        if (tooltip != null) {
            guiGraphics.renderTooltip(this.font, this.font.split(tooltip, ENCANTATION$TOOLTIP_WIDTH), mouseX, mouseY);
        }
    }
}
