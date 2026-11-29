package com.encantation.registry;

import com.encantation.Encantation;
import com.encantation.anvil.MaterialRepairRecipe;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModRecipeSerializers {
    public static final DeferredRegister<RecipeSerializer<?>> RECIPE_SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, Encantation.MODID);

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<MaterialRepairRecipe>> MATERIAL_REPAIR =
            RECIPE_SERIALIZERS.register("material_repair", () -> new SimpleCraftingRecipeSerializer<>(MaterialRepairRecipe::new));

    private ModRecipeSerializers() {
    }
}
