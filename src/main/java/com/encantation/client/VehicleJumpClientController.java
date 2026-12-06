package com.encantation.client;

import com.encantation.boat.BoatJumpAccess;
import com.encantation.config.EncantationConfig;
import com.encantation.network.EncantationNetwork;
import com.encantation.network.MinecartJumpPayload;
import com.encantation.rail.MinecartEngine;
import com.encantation.rail.MinecartEngineState;
import com.encantation.rail.MinecartMomentumPhysics;
import com.encantation.rail.SplineCartAccess;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.Boat;

import javax.annotation.Nullable;

/**
 * Client-side controller reproducing vanilla horse jump charging, sweet-spot timing, HUD linger,
 * cooldown overlay, and release dispatch for both minecarts on rails ({@code ON_TRACK}) and
 * boats on water/land ({@code IN_WATER} / {@code ON_LAND}).
 */
public final class VehicleJumpClientController {
    private static final int POST_RELEASE_LINGER_TICKS = 10;

    private static int chargingVehicleId = -1;
    private static int chargeTicks = 0;
    private static float jumpScale = 0.0F;

    private VehicleJumpClientController() {
    }

    public static void reset() {
        chargingVehicleId = -1;
        chargeTicks = 0;
        jumpScale = 0.0F;
    }

    public static void tick(LocalPlayer player) {
        if (player.jumpableVehicle() != null
                || player.input == null
                || player.input.shiftKeyDown) {
            reset();
            return;
        }

        Entity vehicle = player.getVehicle();
        if (vehicle instanceof AbstractMinecart cart
                && cart.getFirstPassenger() == player
                && MinecartEngine.isFullEngineEnabled(true)) {
            MinecartEngineState state = ((SplineCartAccess) cart).encantation$getEngineState();
            tickVehicleCharge(
                    player,
                    cart.getId(),
                    state.isOnTrack(),
                    state.jumpCooldownTicks(),
                    releaseScale -> {
                        state.queuePendingJump(releaseScale);
                        EncantationNetwork.sendToServer(new MinecartJumpPayload(cart.getId(), releaseScale));
                    }
            );
            return;
        }

        if (vehicle instanceof Boat boat
                && boat.getControllingPassenger() == player
                && EncantationConfig.isBoatJumpingEnabled(true)) {
            BoatJumpAccess access = (BoatJumpAccess) boat;
            tickVehicleCharge(
                    player,
                    boat.getId(),
                    access.encantation$canJumpFromCurrentStatus(),
                    access.encantation$getJumpCooldownTicks(),
                    access::encantation$queuePendingJump
            );
            return;
        }

        reset();
    }

    private static void tickVehicleCharge(
            LocalPlayer player,
            int vehicleId,
            boolean onJumpableSurface,
            int cooldownTicks,
            JumpReleaseConsumer onRelease
    ) {
        if (chargingVehicleId != vehicleId) {
            reset();
            chargingVehicleId = vehicleId;
        }

        // Count down post-release HUD linger (-10 -> 0), matching vanilla LocalPlayer.jumpRidingTicks.
        if (chargeTicks < 0) {
            chargeTicks++;
            if (chargeTicks == 0) {
                jumpScale = 0.0F;
            }
        }

        // Cancel any un-released charge immediately if the vehicle leaves its jumpable surface before release.
        if (!onJumpableSurface) {
            if (chargeTicks > 0) {
                chargeTicks = 0;
                jumpScale = 0.0F;
            }
            return;
        }

        boolean jumpKeyHeld = player.input.jumping;
        if (cooldownTicks > 0) {
            if (chargeTicks > 0) {
                chargeTicks = 0;
                jumpScale = 0.0F;
            }
            // If the rider landed back early and presses Spacebar during cooldown, end the post-release
            // scale linger so the HUD displays the cooldown overlay sprite.
            if (jumpKeyHeld && chargeTicks < 0) {
                chargeTicks = 0;
                jumpScale = 0.0F;
            }
            return;
        }

        if (jumpKeyHeld) {
            if (chargeTicks < 0) {
                chargeTicks = 1;
            } else {
                chargeTicks++;
            }
            jumpScale = MinecartMomentumPhysics.computeHorseJumpScale(chargeTicks);
        } else if (chargeTicks > 0) {
            float releaseScale = Mth.clamp(jumpScale, 0.0F, 1.0F);
            jumpScale = releaseScale;
            chargeTicks = -POST_RELEASE_LINGER_TICKS;
            if (releaseScale > 0.0F) {
                onRelease.accept(releaseScale);
            }
        }
    }

    public static boolean shouldRenderJumpMeter(@Nullable LocalPlayer player) {
        if (player == null || player.jumpableVehicle() != null) {
            return false;
        }
        Entity vehicle = player.getVehicle();
        if (vehicle instanceof AbstractMinecart cart
                && cart.getFirstPassenger() == player
                && MinecartEngine.isFullEngineEnabled(true)) {
            if (chargeTicks != 0) {
                return true;
            }
            MinecartEngineState state = ((SplineCartAccess) cart).encantation$getEngineState();
            return state.isOnTrack()
                    && state.jumpCooldownTicks() > 0
                    && player.input != null
                    && player.input.jumping;
        }
        if (vehicle instanceof Boat boat
                && boat.getControllingPassenger() == player
                && EncantationConfig.isBoatJumpingEnabled(true)) {
            if (chargeTicks != 0) {
                return true;
            }
            BoatJumpAccess access = (BoatJumpAccess) boat;
            return access.encantation$canJumpFromCurrentStatus()
                    && access.encantation$getJumpCooldownTicks() > 0
                    && player.input != null
                    && player.input.jumping;
        }
        return false;
    }

    public static float getJumpScale() {
        return Mth.clamp(jumpScale, 0.0F, 1.0F);
    }

    public static boolean isShowingCooldown(@Nullable LocalPlayer player) {
        if (player == null || chargeTicks != 0) {
            return false;
        }
        Entity vehicle = player.getVehicle();
        if (vehicle instanceof AbstractMinecart cart
                && cart.getFirstPassenger() == player
                && MinecartEngine.isFullEngineEnabled(true)) {
            MinecartEngineState state = ((SplineCartAccess) cart).encantation$getEngineState();
            return state.isOnTrack() && state.jumpCooldownTicks() > 0;
        }
        if (vehicle instanceof Boat boat
                && boat.getControllingPassenger() == player
                && EncantationConfig.isBoatJumpingEnabled(true)) {
            BoatJumpAccess access = (BoatJumpAccess) boat;
            return access.encantation$canJumpFromCurrentStatus()
                    && access.encantation$getJumpCooldownTicks() > 0;
        }
        return false;
    }

    @FunctionalInterface
    private interface JumpReleaseConsumer {
        void accept(float releaseScale);
    }
}
