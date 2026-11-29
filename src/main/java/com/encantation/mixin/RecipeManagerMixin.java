package com.encantation.mixin;

import com.encantation.config.EncantationConfig;
import com.google.common.collect.ImmutableMap;
import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.Multimap;
import com.google.gson.JsonElement;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Suppresses crafting recipes that produce {@link Items#SMITHING_TABLE} (including vanilla
 * {@code minecraft:smithing_table}) when the Anvil Rework is enabled.
 */
@Mixin(RecipeManager.class)
public abstract class RecipeManagerMixin {
    @Unique
    private static final ResourceLocation ENCANTATION$SMITHING_TABLE_RECIPE =
            ResourceLocation.withDefaultNamespace("smithing_table");

    @Shadow
    @Final
    private HolderLookup.Provider registries;

    @Shadow
    private Multimap<RecipeType<?>, RecipeHolder<?>> byType;

    @Shadow
    private Map<ResourceLocation, RecipeHolder<?>> byName;

    @Inject(method = "apply(Ljava/util/Map;Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)V", at = @At("TAIL"))
    private void encantation$removeSmithingTableRecipes(
            Map<ResourceLocation, JsonElement> object,
            ResourceManager resourceManager,
            ProfilerFiller profiler,
            CallbackInfo ci
    ) {
        if (!EncantationConfig.getLocalAnvilReworkEnabled()) {
            return;
        }

        Set<ResourceLocation> suppressedIds = null;
        if (this.byName.containsKey(ENCANTATION$SMITHING_TABLE_RECIPE)) {
            suppressedIds = new HashSet<>(2);
            suppressedIds.add(ENCANTATION$SMITHING_TABLE_RECIPE);
        }
        for (RecipeHolder<?> holder : this.byType.get(RecipeType.CRAFTING)) {
            if (suppressedIds != null && suppressedIds.contains(holder.id())) {
                continue;
            }
            Recipe<?> recipe = holder.value();
            ItemStack result = recipe.getResultItem(this.registries);
            if (result != null && !result.isEmpty() && result.is(Items.SMITHING_TABLE)) {
                if (suppressedIds == null) {
                    suppressedIds = new HashSet<>(2);
                }
                suppressedIds.add(holder.id());
            }
        }
        if (suppressedIds == null) {
            return;
        }

        ImmutableMultimap.Builder<RecipeType<?>, RecipeHolder<?>> filteredByType = ImmutableMultimap.builder();
        ImmutableMap.Builder<ResourceLocation, RecipeHolder<?>> filteredByName = ImmutableMap.builder();
        for (RecipeHolder<?> holder : this.byName.values()) {
            if (!suppressedIds.contains(holder.id())) {
                filteredByType.put(holder.value().getType(), holder);
                filteredByName.put(holder.id(), holder);
            }
        }
        this.byType = filteredByType.build();
        this.byName = filteredByName.build();
    }
}
