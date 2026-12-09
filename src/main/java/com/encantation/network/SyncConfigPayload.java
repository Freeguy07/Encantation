package com.encantation.network;

import com.encantation.Encantation;
import com.encantation.config.EncantationConfig;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record SyncConfigPayload(
        boolean removeShieldBlockDelay,
        boolean requireCoalToEditSigns,
        boolean snowAboveClouds,
        boolean modestMealsStaminaOnSwordBlocking,
        boolean removeGlowLichen,
        boolean removePhantoms,
        boolean turtleScuteDrops,
        boolean turtleShellUpgrade,
        boolean cowMilkingCooldown,
        boolean milkNutritionalValue,
        boolean reworkAnvil,
        boolean endLowGravity,
        double endGravityMultiplier,
        boolean splineRailsEnabled,
        int splineRailMaxLength,
        boolean minecartMomentumPhysicsEnabled,
        boolean boatJumpingEnabled,
        boolean noExtraWeaponDurabilityLoss,
        boolean shovelExtraKnockback,
        boolean hoeExtraReach,
        double hoeAdditionalReach,
        boolean pickaxeIgnoresArmor,
        boolean preventItemLossOnBreak,
        boolean persistentSoil
) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<SyncConfigPayload> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "sync_config"));

    private static volatile Runnable clientSyncCallback;

    public static final StreamCodec<ByteBuf, SyncConfigPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeBoolean(payload.removeShieldBlockDelay());
                buf.writeBoolean(payload.requireCoalToEditSigns());
                buf.writeBoolean(payload.snowAboveClouds());
                buf.writeBoolean(payload.modestMealsStaminaOnSwordBlocking());
                buf.writeBoolean(payload.removeGlowLichen());
                buf.writeBoolean(payload.removePhantoms());
                buf.writeBoolean(payload.turtleScuteDrops());
                buf.writeBoolean(payload.turtleShellUpgrade());
                buf.writeBoolean(payload.cowMilkingCooldown());
                buf.writeBoolean(payload.milkNutritionalValue());
                buf.writeBoolean(payload.reworkAnvil());
                buf.writeBoolean(payload.endLowGravity());
                buf.writeDouble(payload.endGravityMultiplier());
                buf.writeBoolean(payload.splineRailsEnabled());
                buf.writeInt(payload.splineRailMaxLength());
                buf.writeBoolean(payload.minecartMomentumPhysicsEnabled());
                buf.writeBoolean(payload.boatJumpingEnabled());
                buf.writeBoolean(payload.noExtraWeaponDurabilityLoss());
                buf.writeBoolean(payload.shovelExtraKnockback());
                buf.writeBoolean(payload.hoeExtraReach());
                buf.writeDouble(payload.hoeAdditionalReach());
                buf.writeBoolean(payload.pickaxeIgnoresArmor());
                buf.writeBoolean(payload.preventItemLossOnBreak());
                buf.writeBoolean(payload.persistentSoil());
            },
            buf -> new SyncConfigPayload(
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readDouble(),
                    buf.readBoolean(),
                    buf.readInt(),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readDouble(),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readBoolean()
            )
    );

    public static void setClientSyncCallback(Runnable callback) {
        clientSyncCallback = callback;
    }

    public static SyncConfigPayload fromLocalConfig() {
        return new SyncConfigPayload(
                EncantationConfig.getLocalRemoveShieldBlockDelayEnabled(),
                EncantationConfig.getLocalRequireCoalToEditSignsEnabled(),
                EncantationConfig.getLocalSnowAboveCloudsEnabled(),
                EncantationConfig.getLocalModestMealsSwordBlockingStaminaEnabled(),
                EncantationConfig.getLocalRemoveGlowLichen(),
                EncantationConfig.getLocalRemovePhantoms(),
                EncantationConfig.getLocalTurtleScuteDropsEnabled(),
                EncantationConfig.getLocalTurtleShellUpgradeEnabled(),
                EncantationConfig.getLocalCowMilkingCooldownEnabled(),
                EncantationConfig.getLocalMilkNutritionalValueEnabled(),
                EncantationConfig.getLocalAnvilReworkEnabled(),
                EncantationConfig.getLocalEndLowGravityEnabled(),
                EncantationConfig.getLocalEndGravityMultiplier(),
                EncantationConfig.getLocalSplineRailsEnabled(),
                EncantationConfig.getLocalSplineRailMaxLength(),
                EncantationConfig.getLocalMinecartMomentumPhysicsEnabled(),
                EncantationConfig.getLocalBoatJumpingEnabled(),
                EncantationConfig.getLocalNoExtraWeaponDurabilityLossEnabled(),
                EncantationConfig.getLocalShovelExtraKnockbackEnabled(),
                EncantationConfig.getLocalHoeExtraReachEnabled(),
                EncantationConfig.getLocalHoeAdditionalReach(),
                EncantationConfig.getLocalPickaxeIgnoresArmorEnabled(),
                EncantationConfig.getLocalPreventItemLossOnBreakEnabled(),
                EncantationConfig.getLocalPersistentSoilEnabled()
        );
    }

    public static void handleClient(SyncConfigPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            EncantationConfig.applyServerSync(
                    payload.removeShieldBlockDelay(),
                    payload.requireCoalToEditSigns(),
                    payload.snowAboveClouds(),
                    payload.modestMealsStaminaOnSwordBlocking(),
                    payload.removeGlowLichen(),
                    payload.removePhantoms(),
                    payload.turtleScuteDrops(),
                    payload.turtleShellUpgrade(),
                    payload.cowMilkingCooldown(),
                    payload.milkNutritionalValue(),
                    payload.reworkAnvil(),
                    payload.endLowGravity(),
                    payload.endGravityMultiplier(),
                    payload.splineRailsEnabled(),
                    payload.splineRailMaxLength(),
                    payload.minecartMomentumPhysicsEnabled(),
                    payload.boatJumpingEnabled(),
                    payload.noExtraWeaponDurabilityLoss(),
                    payload.shovelExtraKnockback(),
                    payload.hoeExtraReach(),
                    payload.hoeAdditionalReach(),
                    payload.pickaxeIgnoresArmor(),
                    payload.preventItemLossOnBreak(),
                    payload.persistentSoil()
            );
            Runnable callback = clientSyncCallback;
            if (callback != null) {
                callback.run();
            }
        });
    }

    @Override
    public Type<SyncConfigPayload> type() {
        return TYPE;
    }
}
