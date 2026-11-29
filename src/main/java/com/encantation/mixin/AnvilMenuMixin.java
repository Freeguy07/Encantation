package com.encantation.mixin;

import com.encantation.anvil.AnvilMenuExtension;
import com.encantation.anvil.AnvilReworkMath;
import com.encantation.config.EncantationConfig;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.StringUtil;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.ItemCombinerMenu;
import net.minecraft.world.inventory.ItemCombinerMenuSlotDefinition;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SmithingRecipe;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.util.thread.EffectiveSide;
import net.neoforged.neoforge.common.CommonHooks;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Reworks {@link AnvilMenu} into an XP-free, limit-free 4-slot workstation:
 * <ol>
 *     <li>Slot 0: Armor trim / smithing upgrade template</li>
 *     <li>Slot 1: Target item (repair, rename, or smithing base)</li>
 *     <li>Slot 2: Repair material (+50% durability, strictly 1 material per craft) or smithing addition</li>
 *     <li>Slot 3: Output</li>
 * </ol>
 * Suppresses same-item durability/enchantment combining and Enchanted Book application.
 */
@Mixin(AnvilMenu.class)
public abstract class AnvilMenuMixin extends ItemCombinerMenu implements AnvilMenuExtension {
    @Unique
    private static final int ENCANTATION$OP_NONE = 0;
    @Unique
    private static final int ENCANTATION$OP_RENAME = 1;
    @Unique
    private static final int ENCANTATION$OP_REPAIR = 2;
    @Unique
    private static final int ENCANTATION$OP_SMITHING = 3;

    @Shadow
    public int repairItemCountCost;

    @Shadow
    @Nullable
    private String itemName;

    @Shadow
    @Final
    private DataSlot cost;

    @Shadow
    @Nullable
    private static String validateName(String itemName) {
        throw new AssertionError();
    }

    // Intentionally left without inline initializers so subclass field init does not clobber values
    // populated inside super(...) -> createInputSlotDefinitions().
    @Unique
    @Nullable
    private Boolean encantation$reworkEnabled;

    @Unique
    @Nullable
    private List<RecipeHolder<SmithingRecipe>> encantation$smithingRecipes;

    @Unique
    @Nullable
    private RecipeHolder<SmithingRecipe> encantation$selectedSmithingRecipe;

    @Unique
    private int encantation$operationMode;

    @Unique
    private boolean encantation$suppressCreateResult;

    protected AnvilMenuMixin(@Nullable MenuType<?> type, int containerId, Inventory playerInventory, ContainerLevelAccess access) {
        super(type, containerId, playerInventory, access);
    }

    @Override
    public boolean encantation$isReworkEnabled() {
        Boolean cached = this.encantation$reworkEnabled;
        if (cached == null) {
            boolean isClient = this.player != null
                    ? this.player.level().isClientSide
                    : EffectiveSide.get().isClient();
            cached = EncantationConfig.isAnvilReworkEnabled(isClient);
            this.encantation$reworkEnabled = cached;
        }
        return cached;
    }

    @Unique
    private List<RecipeHolder<SmithingRecipe>> encantation$getSmithingRecipes() {
        List<RecipeHolder<SmithingRecipe>> cached = this.encantation$smithingRecipes;
        if (cached == null) {
            if (this.player == null || this.player.level() == null) {
                return List.of();
            }
            cached = this.player.level().getRecipeManager().getAllRecipesFor(RecipeType.SMITHING);
            this.encantation$smithingRecipes = cached;
        }
        return cached;
    }

    @Unique
    private boolean encantation$isTemplateIngredient(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        for (RecipeHolder<SmithingRecipe> holder : this.encantation$getSmithingRecipes()) {
            if (holder.value().isTemplateIngredient(stack)) {
                return true;
            }
        }
        return false;
    }

    @Unique
    private boolean encantation$isSmithingBaseForTemplate(ItemStack template, ItemStack candidate) {
        if (candidate.isEmpty()) {
            return false;
        }
        for (RecipeHolder<SmithingRecipe> holder : this.encantation$getSmithingRecipes()) {
            SmithingRecipe recipe = holder.value();
            if (recipe.isTemplateIngredient(template) && recipe.isBaseIngredient(candidate)) {
                return true;
            }
        }
        return false;
    }

    @Unique
    private boolean encantation$isSmithingAdditionForTemplate(ItemStack template, ItemStack candidate) {
        if (candidate.isEmpty()) {
            return false;
        }
        for (RecipeHolder<SmithingRecipe> holder : this.encantation$getSmithingRecipes()) {
            SmithingRecipe recipe = holder.value();
            if (recipe.isTemplateIngredient(template) && recipe.isAdditionIngredient(candidate)) {
                return true;
            }
        }
        return false;
    }

    @Inject(method = "createInputSlotDefinitions", at = @At("HEAD"), cancellable = true)
    private void encantation$createReworkedSlotDefinitions(CallbackInfoReturnable<ItemCombinerMenuSlotDefinition> cir) {
        if (!this.encantation$isReworkEnabled()) {
            return;
        }
        cir.setReturnValue(
                ItemCombinerMenuSlotDefinition.create()
                        .withSlot(REWORK_TEMPLATE_SLOT, REWORK_TEMPLATE_SLOT_X, REWORK_SLOT_Y, this::encantation$isTemplateIngredient)
                        .withSlot(REWORK_ITEM_SLOT, REWORK_ITEM_SLOT_X, REWORK_SLOT_Y, stack -> true)
                        .withSlot(REWORK_MATERIAL_SLOT, REWORK_MATERIAL_SLOT_X, REWORK_SLOT_Y, stack -> true)
                        .withResultSlot(REWORK_RESULT_SLOT, REWORK_RESULT_SLOT_X, REWORK_SLOT_Y)
                        .build()
        );
    }

    @Inject(method = "mayPickup", at = @At("HEAD"), cancellable = true)
    private void encantation$mayPickupWithoutXpCost(Player player, boolean hasStack, CallbackInfoReturnable<Boolean> cir) {
        if (!this.encantation$isReworkEnabled()) {
            return;
        }
        if (!hasStack) {
            cir.setReturnValue(false);
            return;
        }
        if (this.encantation$operationMode == ENCANTATION$OP_SMITHING) {
            Level level = player.level();
            cir.setReturnValue(
                    this.encantation$selectedSmithingRecipe != null
                            && this.encantation$selectedSmithingRecipe.value().matches(this.encantation$createSmithingInput(), level)
            );
            return;
        }
        cir.setReturnValue(
                this.encantation$operationMode == ENCANTATION$OP_RENAME
                        || this.encantation$operationMode == ENCANTATION$OP_REPAIR
        );
    }

    @Inject(method = "onTake", at = @At("HEAD"), cancellable = true)
    private void encantation$onTakeReworked(Player player, ItemStack stack, CallbackInfo ci) {
        if (!this.encantation$isReworkEnabled()) {
            return;
        }
        ci.cancel();

        int mode = this.encantation$operationMode;
        int materialCost = this.repairItemCountCost;
        ItemStack template = this.inputSlots.getItem(REWORK_TEMPLATE_SLOT);
        ItemStack base = this.inputSlots.getItem(REWORK_ITEM_SLOT);
        ItemStack material = this.inputSlots.getItem(REWORK_MATERIAL_SLOT);

        float breakChance = CommonHooks.onAnvilRepair(player, stack, base, material);
        int intactSoundEvent = mode == ENCANTATION$OP_SMITHING ? 1044 : 1030;

        this.cost.set(0);
        this.repairItemCountCost = 0;
        this.encantation$selectedSmithingRecipe = null;
        this.encantation$operationMode = ENCANTATION$OP_NONE;

        this.encantation$suppressCreateResult = true;
        try {
            if (mode == ENCANTATION$OP_SMITHING) {
                stack.onCraftedBy(player.level(), player, stack.getCount());
                this.resultSlots.awardUsedRecipes(player, List.of(template, base, material));
                this.encantation$shrinkSlotByOne(REWORK_TEMPLATE_SLOT);
                this.encantation$shrinkSlotByOne(REWORK_ITEM_SLOT);
                this.encantation$shrinkSlotByOne(REWORK_MATERIAL_SLOT);
            } else {
                this.inputSlots.setItem(REWORK_ITEM_SLOT, ItemStack.EMPTY);
                if (mode == ENCANTATION$OP_REPAIR && materialCost > 0) {
                    this.encantation$shrinkSlotByCount(REWORK_MATERIAL_SLOT, materialCost);
                }
            }
        } finally {
            this.encantation$suppressCreateResult = false;
        }
        this.createResult();

        this.access.execute((level, pos) -> {
            BlockState blockState = level.getBlockState(pos);
            if (!player.getAbilities().instabuild && blockState.is(BlockTags.ANVIL) && player.getRandom().nextFloat() < breakChance) {
                BlockState damaged = AnvilBlock.damage(blockState);
                if (damaged == null) {
                    level.removeBlock(pos, false);
                    level.levelEvent(1029, pos, 0);
                } else {
                    level.setBlock(pos, damaged, 2);
                    level.levelEvent(intactSoundEvent, pos, 0);
                }
            } else {
                level.levelEvent(intactSoundEvent, pos, 0);
            }
        });
    }

    @Inject(method = "createResult", at = @At("HEAD"), cancellable = true)
    private void encantation$createReworkedResult(CallbackInfo ci) {
        if (!this.encantation$isReworkEnabled()) {
            return;
        }
        ci.cancel();
        if (this.encantation$suppressCreateResult) {
            return;
        }

        this.cost.set(0);
        this.repairItemCountCost = 0;
        this.encantation$selectedSmithingRecipe = null;
        this.encantation$operationMode = ENCANTATION$OP_NONE;

        ItemStack template = this.inputSlots.getItem(REWORK_TEMPLATE_SLOT);
        ItemStack base = this.inputSlots.getItem(REWORK_ITEM_SLOT);
        ItemStack material = this.inputSlots.getItem(REWORK_MATERIAL_SLOT);

        Level level = this.player != null ? this.player.level() : null;

        // 1. Smithing recipe (when template slot is filled)
        if (!template.isEmpty()) {
            if (level != null && this.encantation$tryPopulateSmithingResult(level, template, base, material)) {
                return;
            }
            this.resultSlots.setItem(0, ItemStack.EMPTY);
            this.broadcastChanges();
            return;
        }

        if (base.isEmpty()) {
            this.resultSlots.setItem(0, ItemStack.EMPTY);
            this.broadcastChanges();
            return;
        }

        // 2. Material repair (+50% max durability, strictly 1 material consumed) or template-less smithing recipe
        if (!material.isEmpty()) {
            if (base.isDamageableItem()
                    && base.isDamaged()
                    && base.isRepairable()
                    && base.getItem().isValidRepairItem(base, material)) {
                ItemStack output = base.copy();
                int newDamage = AnvilReworkMath.computeAnvilRepairedDamage(output.getDamageValue(), output.getMaxDamage());
                output.setDamageValue(newDamage);
                this.encantation$applyOptionalRename(base, output);
                this.repairItemCountCost = 1;
                this.encantation$operationMode = ENCANTATION$OP_REPAIR;
                this.resultSlots.setItem(0, output);
                this.broadcastChanges();
                return;
            }

            if (level != null && this.encantation$tryPopulateSmithingResult(level, template, base, material)) {
                return;
            }

            // Item + Item combining and Item + Enchanted Book are intentionally suppressed
            this.resultSlots.setItem(0, ItemStack.EMPTY);
            this.broadcastChanges();
            return;
        }

        // 3. Standalone item rename (free, no XP or prior-work cost)
        ItemStack renamed = base.copy();
        if (this.encantation$applyOptionalRename(base, renamed)) {
            this.encantation$operationMode = ENCANTATION$OP_RENAME;
            this.resultSlots.setItem(0, renamed);
            this.broadcastChanges();
            return;
        }

        this.resultSlots.setItem(0, ItemStack.EMPTY);
        this.broadcastChanges();
    }

    @Inject(method = "setItemName", at = @At("HEAD"), cancellable = true)
    private void encantation$setItemNameReworked(String itemName, CallbackInfoReturnable<Boolean> cir) {
        if (!this.encantation$isReworkEnabled()) {
            return;
        }
        String validated = validateName(itemName);
        if (validated != null && !validated.equals(this.itemName)) {
            this.itemName = validated;
            Slot resultSlot = this.getSlot(this.getResultSlot());
            if (resultSlot.hasItem()) {
                ItemStack output = resultSlot.getItem();
                if (StringUtil.isBlank(validated)) {
                    output.remove(DataComponents.CUSTOM_NAME);
                } else {
                    output.set(DataComponents.CUSTOM_NAME, Component.literal(validated));
                }
            }
            this.createResult();
            cir.setReturnValue(true);
        } else {
            cir.setReturnValue(false);
        }
    }

    @Override
    public int getSlotToQuickMoveTo(ItemStack stack) {
        if (!this.encantation$isReworkEnabled()) {
            return super.getSlotToQuickMoveTo(stack);
        }
        if (this.encantation$isTemplateIngredient(stack)) {
            ItemStack existingTemplate = this.inputSlots.getItem(REWORK_TEMPLATE_SLOT);
            if (existingTemplate.isEmpty() || ItemStack.isSameItemSameComponents(existingTemplate, stack)) {
                return REWORK_TEMPLATE_SLOT;
            }
        }
        ItemStack template = this.inputSlots.getItem(REWORK_TEMPLATE_SLOT);
        ItemStack base = this.inputSlots.getItem(REWORK_ITEM_SLOT);
        if (!template.isEmpty() && base.isEmpty()) {
            if (!this.encantation$isSmithingBaseForTemplate(template, stack)
                    && this.encantation$isSmithingAdditionForTemplate(template, stack)) {
                return REWORK_MATERIAL_SLOT;
            }
            return REWORK_ITEM_SLOT;
        }
        if (base.isEmpty()) {
            return REWORK_ITEM_SLOT;
        }
        if ((base.isDamageableItem() && base.getItem().isValidRepairItem(base, stack))
                || (!template.isEmpty() && this.encantation$isSmithingAdditionForTemplate(template, stack))) {
            return REWORK_MATERIAL_SLOT;
        }
        return REWORK_ITEM_SLOT;
    }

    @Override
    public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        if (this.encantation$isReworkEnabled()) {
            return slot.container != this.resultSlots && super.canTakeItemForPickAll(stack, slot);
        }
        return super.canTakeItemForPickAll(stack, slot);
    }

    @Unique
    private SmithingRecipeInput encantation$createSmithingInput() {
        return new SmithingRecipeInput(
                this.inputSlots.getItem(REWORK_TEMPLATE_SLOT),
                this.inputSlots.getItem(REWORK_ITEM_SLOT),
                this.inputSlots.getItem(REWORK_MATERIAL_SLOT)
        );
    }

    @Unique
    private boolean encantation$tryPopulateSmithingResult(Level level, ItemStack template, ItemStack base, ItemStack material) {
        SmithingRecipeInput smithingInput = new SmithingRecipeInput(template, base, material);
        RecipeHolder<SmithingRecipe> holder = null;
        for (RecipeHolder<SmithingRecipe> candidate : this.encantation$getSmithingRecipes()) {
            if (candidate.value().matches(smithingInput, level)) {
                holder = candidate;
                break;
            }
        }
        if (holder == null) {
            return false;
        }
        ItemStack assembled = holder.value().assemble(smithingInput, level.registryAccess());
        if (assembled.isEmpty() || !assembled.isItemEnabled(level.enabledFeatures())) {
            return false;
        }
        if (!base.isEmpty()) {
            this.encantation$applyOptionalRename(base, assembled);
        }
        this.encantation$selectedSmithingRecipe = holder;
        this.encantation$operationMode = ENCANTATION$OP_SMITHING;
        this.resultSlots.setRecipeUsed(holder);
        this.resultSlots.setItem(0, assembled);
        this.broadcastChanges();
        return true;
    }

    @Unique
    private boolean encantation$applyOptionalRename(ItemStack originalBase, ItemStack output) {
        if (this.itemName != null && !StringUtil.isBlank(this.itemName)) {
            if (!this.itemName.equals(originalBase.getHoverName().getString())) {
                output.set(DataComponents.CUSTOM_NAME, Component.literal(this.itemName));
                return true;
            }
            return false;
        }
        if (originalBase.has(DataComponents.CUSTOM_NAME)) {
            output.remove(DataComponents.CUSTOM_NAME);
            return true;
        }
        return false;
    }

    @Unique
    private void encantation$shrinkSlotByOne(int slotIndex) {
        this.encantation$shrinkSlotByCount(slotIndex, 1);
    }

    @Unique
    private void encantation$shrinkSlotByCount(int slotIndex, int count) {
        ItemStack stack = this.inputSlots.getItem(slotIndex);
        if (!stack.isEmpty()) {
            if (stack.getCount() > count) {
                stack.shrink(count);
                this.inputSlots.setItem(slotIndex, stack);
            } else {
                this.inputSlots.setItem(slotIndex, ItemStack.EMPTY);
            }
        }
    }
}
