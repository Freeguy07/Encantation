package com.encantation.tag;

import com.encantation.Encantation;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.Fluid;

public final class ModTags {
    private ModTags() {
    }

    public static final class Items {
        public static final TagKey<Item> SWORD_CAN_BLOCK = TagKey.create(
                Registries.ITEM,
                ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "sword_can_block")
        );

        public static final TagKey<Item> WATERPROOF = TagKey.create(
                Registries.ITEM,
                ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "waterproof")
        );

        public static final TagKey<Item> IGNORE_BROKEN_STATE = TagKey.create(
                Registries.ITEM,
                ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "ignore_broken_state")
        );

        private Items() {
        }
    }

    public static final class EntityTypes {
        public static final TagKey<EntityType<?>> WETABLE = TagKey.create(
                Registries.ENTITY_TYPE,
                ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "wetable")
        );

        public static final TagKey<EntityType<?>> SPAWN_ANIMATION_BLACKLIST = TagKey.create(
                Registries.ENTITY_TYPE,
                ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "spawn_animation_blacklist")
        );

        public static final TagKey<EntityType<?>> SPAWN_ANIMATION_WHITELIST = TagKey.create(
                Registries.ENTITY_TYPE,
                ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "spawn_animation_whitelist")
        );

        private EntityTypes() {
        }
    }

    public static final class Fluids {
        public static final TagKey<Fluid> WET_LIQUID = TagKey.create(
                Registries.FLUID,
                ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "wet_liquid")
        );

        private Fluids() {
        }
    }

    public static final class Blocks {
        public static final TagKey<Block> DRYING = TagKey.create(
                Registries.BLOCK,
                ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "drying")
        );

        private Blocks() {
        }
    }
}
