package com.encantation.rail;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DetectorRailBlock;
import net.minecraft.world.level.block.PoweredRailBlock;
import net.minecraft.world.level.block.RailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;

import javax.annotation.Nullable;

/**
 * The four vanilla rail variants supported by Encantation's rail overhaul.
 * Only {@link #NORMAL} can form curved spline tracks; the other three can still be placed
 * on walls and ceilings as flush rail anchors with their full redstone behavior.
 */
public enum RailKind implements StringRepresentable {
    NORMAL("normal", true,
            ResourceLocation.withDefaultNamespace("textures/block/rail.png"),
            ResourceLocation.withDefaultNamespace("textures/block/rail.png")),
    POWERED("powered", false,
            ResourceLocation.withDefaultNamespace("textures/block/powered_rail.png"),
            ResourceLocation.withDefaultNamespace("textures/block/powered_rail_on.png")),
    DETECTOR("detector", false,
            ResourceLocation.withDefaultNamespace("textures/block/detector_rail.png"),
            ResourceLocation.withDefaultNamespace("textures/block/detector_rail_on.png")),
    ACTIVATOR("activator", false,
            ResourceLocation.withDefaultNamespace("textures/block/activator_rail.png"),
            ResourceLocation.withDefaultNamespace("textures/block/activator_rail_on.png"));

    private final String serializedName;
    private final boolean bendyAllowed;
    private final ResourceLocation unpoweredTexture;
    private final ResourceLocation poweredTexture;

    RailKind(String serializedName, boolean bendyAllowed, ResourceLocation unpoweredTexture, ResourceLocation poweredTexture) {
        this.serializedName = serializedName;
        this.bendyAllowed = bendyAllowed;
        this.unpoweredTexture = unpoweredTexture;
        this.poweredTexture = poweredTexture;
    }

    @Override
    public String getSerializedName() {
        return this.serializedName;
    }

    public ResourceLocation vanillaTexture(boolean powered) {
        return powered ? this.poweredTexture : this.unpoweredTexture;
    }

    public boolean canCreateSpline() {
        return this.bendyAllowed;
    }

    public Item item() {
        return switch (this) {
            case NORMAL -> Items.RAIL;
            case POWERED -> Items.POWERED_RAIL;
            case DETECTOR -> Items.DETECTOR_RAIL;
            case ACTIVATOR -> Items.ACTIVATOR_RAIL;
        };
    }

    /**
     * Builds the corresponding vanilla rail {@link BlockState} with the given flat straight
     * {@link RailShape} ({@link RailShape#NORTH_SOUTH} or {@link RailShape#EAST_WEST}) and
     * waterlogged flag.
     */
    public BlockState vanillaStraightState(RailShape shape, boolean waterlogged) {
        return switch (this) {
            case NORMAL -> Blocks.RAIL.defaultBlockState()
                    .setValue(RailBlock.SHAPE, shape)
                    .setValue(RailBlock.WATERLOGGED, waterlogged);
            case POWERED -> Blocks.POWERED_RAIL.defaultBlockState()
                    .setValue(PoweredRailBlock.SHAPE, shape)
                    .setValue(PoweredRailBlock.WATERLOGGED, waterlogged);
            case DETECTOR -> Blocks.DETECTOR_RAIL.defaultBlockState()
                    .setValue(DetectorRailBlock.SHAPE, shape)
                    .setValue(DetectorRailBlock.WATERLOGGED, waterlogged);
            case ACTIVATOR -> Blocks.ACTIVATOR_RAIL.defaultBlockState()
                    .setValue(PoweredRailBlock.SHAPE, shape)
                    .setValue(PoweredRailBlock.WATERLOGGED, waterlogged);
        };
    }

    @Nullable
    public static RailKind fromItem(Item item) {
        if (item == Items.RAIL) return NORMAL;
        if (item == Items.POWERED_RAIL) return POWERED;
        if (item == Items.DETECTOR_RAIL) return DETECTOR;
        if (item == Items.ACTIVATOR_RAIL) return ACTIVATOR;
        return null;
    }

    @Nullable
    public static RailKind fromItemStack(ItemStack stack) {
        return stack.isEmpty() ? null : fromItem(stack.getItem());
    }

    @Nullable
    public static RailKind fromBlock(Block block) {
        if (block == Blocks.RAIL) return NORMAL;
        if (block == Blocks.POWERED_RAIL) return POWERED;
        if (block == Blocks.DETECTOR_RAIL) return DETECTOR;
        if (block == Blocks.ACTIVATOR_RAIL) return ACTIVATOR;
        return null;
    }

    @Nullable
    public static RailKind fromSerializedName(@Nullable String name) {
        if (name == null) {
            return null;
        }
        return switch (name) {
            case "normal" -> NORMAL;
            case "powered" -> POWERED;
            case "detector" -> DETECTOR;
            case "activator" -> ACTIVATOR;
            default -> null;
        };
    }

    @Nullable
    public static RailKind fromBlockState(BlockState state) {
        if (state.getBlock() instanceof SplineRailAnchorBlock) {
            return state.getValue(SplineRailAnchorBlock.RAIL_KIND);
        }
        return fromBlock(state.getBlock());
    }
}
