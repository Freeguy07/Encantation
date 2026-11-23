package com.encantation.tag;

import com.encantation.Encantation;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

public final class ModTags {
    private ModTags() {
    }

    public static final class Items {
        public static final TagKey<Item> SWORD_CAN_BLOCK = TagKey.create(
                Registries.ITEM,
                ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "sword_can_block")
        );

        private Items() {
        }
    }
}
