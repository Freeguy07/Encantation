package com.encantation.rail;

import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.AbstractMinecartContainer;
import net.minecraft.world.entity.vehicle.MinecartChest;
import net.minecraft.world.entity.vehicle.MinecartHopper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3d;
import org.joml.Quaternionf;
import org.joml.Vector3d;

import javax.annotation.Nullable;

/**
 * Pure constants and stateless physics/geometry formulas for the unified minecart engine:
 * fuel-tiered furnace propulsion, uncapped momentum &amp; energy conservation, corner derailment,
 * inverted stall detachment, clear ceiling/wall exit math, light-probe offsetting, and 3D flight
 * orientation.
 */
public final class MinecartMomentumPhysics {
    public static final boolean DEFAULT_ENABLED = true;

    // Cart model/hitbox vertical center (AbstractMinecart height is 0.70 blocks).
    public static final double CART_HALF_HEIGHT = 0.35D;

    // Vanilla-calibrated fallback track constants (used when momentum physics is toggled off).
    public static final double VANILLA_MAX_SPEED_LAND = 8.0D / 20.0D;
    public static final double VANILLA_MAX_SPEED_WATER = 4.0D / 20.0D;
    public static final double SLOPE_GRAVITY = 0.0078125D * Math.sqrt(2.0D);
    public static final double WATER_SLOPE_GRAVITY = SLOPE_GRAVITY * 0.2D;
    public static final double ELEVATION_ENERGY_FACTOR = 0.05D;
    public static final double OCCUPIED_DRAG = 0.997D;
    public static final double EMPTY_DRAG = 0.96D;
    public static final double WATER_DRAG = 0.95D;
    public static final double POWERED_BOOST_ACCEL = 0.06D;
    public static final double UNPOWERED_BRAKE_FACTOR = 0.50D;
    public static final double UNPOWERED_STOP_THRESHOLD = 0.03D;

    // Anti-NaN / chunk stability safety ceiling (no artificial gameplay speed cap).
    public static final double MAX_SAFE_SPEED_LAND = 80.0D / 20.0D;   // 4.0 b/t (80 b/s)
    public static final double MAX_SAFE_SPEED_WATER = 40.0D / 20.0D;  // 2.0 b/t (40 b/s)

    // Per-source propulsion top speeds (blocks per tick = blocks/sec / 20).
    public static final double POWERED_RAIL_MAX_SPEED_LAND = 8.0D / 20.0D;   // 8 b/s
    public static final double POWERED_RAIL_MAX_SPEED_WATER = 4.0D / 20.0D;  // 4 b/s
    public static final double PLAYER_PUSH_MAX_SPEED_LAND = 1.0D / 20.0D;    // 1 b/s
    public static final double PLAYER_PUSH_MAX_SPEED_WATER = 0.5D / 20.0D;   // 0.5 b/s
    public static final double RIDER_PUSH_ACCEL = 0.015D;

    // Conservative gravitational energy constant on sloped rails: v'^2 = v^2 + 2 * g * deltaYDown.
    public static final double RAIL_GRAVITY_LAND = 0.025D;
    public static final double RAIL_GRAVITY_WATER = 0.005D;

    // Furnace minecart fuel-tiered top speeds (blocks per tick), uniform 8-minute single-fuel
    // duration (9,600 ticks), and smooth locomotive ramp-up calibrated under fueled rolling drag
    // (0.997) to ~2s (other), ~4s (coal), and ~8s (lava).
    public static final double FURNACE_SPEED_LAVA = 32.0D / 20.0D;   // 32 b/s
    public static final double FURNACE_SPEED_COAL = 16.0D / 20.0D;   // 16 b/s
    public static final double FURNACE_SPEED_OTHER = 8.0D / 20.0D;   // 8 b/s
    public static final double FURNACE_ACCEL_BASE = 0.0100D;
    public static final double FURNACE_ACCEL_TIER_SCALE = 0.00163D;
    public static final double FUELED_FURNACE_DRAG = 0.997D;
    public static final int FURNACE_SINGLE_FUEL_TICKS = 8 * 60 * 20; // 9,600 ticks (8 minutes)
    public static final int FURNACE_MAX_FUEL_TICKS = FURNACE_SINGLE_FUEL_TICKS;

    // Default client minecart rolling/riding sound volume multiplier (50% of vanilla).
    public static final double DEFAULT_MINECART_SOUND_VOLUME_MULTIPLIER = 0.50D;

    // Airborne & ground off-track momentum constants.
    public static final double AIR_DRAG = 0.992D;
    public static final double WATER_AIR_DRAG = 0.85D;
    public static final double GROUND_SKID_DRAG = 0.86D;
    public static final double ICE_SKID_DRAG = 0.97D;
    public static final double STICKY_SKID_DRAG = 0.70D;
    public static final double WATER_GROUND_DRAG = 0.80D;

    // Realism thresholds.
    public static final double VANILLA_CORNER_DERAIL_SPEED = 8.5D / 20.0D; // 8.5 b/s (0.425 b/t)
    public static final double INVERTED_DETACH_MIN_SPEED = 0.12D;          // 2.4 b/s at full inversion
    public static final double WALL_RIDE_DETACH_MIN_SPEED = 0.10D;         // 2.0 b/s sideways on wall
    public static final double INSTANT_INVERTED_DETACH_SPEED = 0.04D;
    public static final int DETACH_GRACE_TICKS = 3;

    // Sub-stepping and mid-air rail/spline capture tolerances.
    public static final double SUBSTEP_MAX_DIST = 0.35D;
    public static final int MAX_AIR_SUBSTEPS = 12;
    public static final double MID_SPAN_CATCH_RADIUS = 0.65D;
    public static final double FLAT_RAIL_AIRBORNE_CATCH_HEIGHT = 0.60D;
    public static final double ASCENDING_RAIL_CATCH_HEIGHT = 1.25D;
    public static final double DERAIL_LIP_HOP_Y = 0.05D;
    public static final int DERAIL_COOLDOWN_TICKS = 6;
    public static final int RAMP_LAUNCH_COOLDOWN_TICKS = 4;

    // Swept cart-to-cart collision & pushing constants.
    public static final double CART_CONTACT_SPACING = 1.02D;
    public static final double CART_COLLISION_PERP_MAX = 0.85D;
    public static final double CART_TRACK_SUBSTEP_MAX = 0.20D;
    public static final double CART_COLLISION_RESTITUTION = 0.85D;
    public static final double FURNACE_COLLISION_RESTITUTION = 0.25D;
    public static final double FURNACE_COUPLED_CLOSING_THRESHOLD = 0.25D;
    public static final double FURNACE_MASS = 2.0D;
    public static final double REGULAR_CART_MASS = 1.0D;

    // Container minecart weight slowdown, manual rider handbrake, horse-charged jump, and spark thresholds.
    public static final double CONTAINER_MAX_SLOWDOWN_MULTIPLIER = 2.0D;
    public static final double RIDER_BRAKE_FACTOR = 0.90D;
    public static final double RIDER_BRAKE_DECEL = 0.035D;
    public static final double RIDER_BRAKE_STOP_THRESHOLD = 0.01D;

    public static final double MAX_MINECART_JUMP_HEIGHT = 1.50D;
    public static final double DEFAULT_MINECART_GRAVITY_LAND = 0.04D;
    public static final int HORSE_JUMP_SWEET_SPOT_TICKS = 10;
    public static final int MINECART_JUMP_COOLDOWN_TICKS = 10;
    public static final int JUMP_DEPART_COOLDOWN_TICKS = 5;
    public static final double MAX_JUMP_VERTICAL_VELOCITY = solveLaunchVelocityForHeight(
            MAX_MINECART_JUMP_HEIGHT, DEFAULT_MINECART_GRAVITY_LAND, AIR_DRAG
    );

    public static final double BRAKE_SPARK_MIN_SPEED = 0.08D;
    public static final double BRAKE_SPARK_MIN_DECEL = 0.025D;
    public static final double TURN_SPARK_MIN_SPEED = 0.16D;
    public static final double LANDING_SPARK_MIN_NORMAL_SPEED = 0.06D;
    public static final double LANDING_SPARK_MIN_TOTAL_SPEED = 0.14D;

    private MinecartMomentumPhysics() {
    }

    public record FurnaceFuelSpec(double maxSpeedBpt, int fuelTicks, ItemStack remainder) {
    }

    public record DetachDecision(boolean shouldDetach, int nextStallTicks) {
    }

    public record CurveProjection(double distance, SplineCurve.Frame frame, double distSq) {
    }

    public record CartCollisionResult(double pusherSpeed, double targetSpeed) {
    }

    public static double maxSafeSpeed(boolean inWater) {
        return inWater ? MAX_SAFE_SPEED_WATER : MAX_SAFE_SPEED_LAND;
    }

    public static double poweredRailMaxSpeed(boolean inWater) {
        return inWater ? POWERED_RAIL_MAX_SPEED_WATER : POWERED_RAIL_MAX_SPEED_LAND;
    }

    public static double playerPushMaxSpeed(boolean inWater) {
        return inWater ? PLAYER_PUSH_MAX_SPEED_WATER : PLAYER_PUSH_MAX_SPEED_LAND;
    }

    /**
     * Pure tier speed lookup for furnace minecart fuel (unit-testable without Minecraft bootstrap).
     */
    public static double computeFuelSpeedCap(boolean isLava, boolean isCoalOrCharcoal, int burnTime) {
        if (isLava) {
            return FURNACE_SPEED_LAVA;
        }
        if (isCoalOrCharcoal) {
            return FURNACE_SPEED_COAL;
        }
        return burnTime > 0 ? FURNACE_SPEED_OTHER : 0.0D;
    }

    /**
     * Pure fuel duration lookup: every valid furnace minecart fuel burns for 8 minutes (9,600 ticks),
     * and non-fuels return {@code 0}.
     */
    public static int computeFuelTicks(boolean isLava, boolean isCoalOrCharcoal, int burnTime) {
        return (isLava || isCoalOrCharcoal || burnTime > 0) ? FURNACE_SINGLE_FUEL_TICKS : 0;
    }

    /**
     * Enforces the single-fuel rule: a furnace minecart accepts a new fuel item if and only if its
     * current fuel is completely depleted.
     */
    public static boolean canAcceptFurnaceFuel(int currentFuelTicks, boolean hasFuelFlag) {
        return currentFuelTicks <= 0 && !hasFuelFlag;
    }

    /**
     * Resolves the active speed tier from remaining per-tier furnace fuel pools (burns highest tier first
     * so adding cheap fuels never extends lava-tier speed).
     */
    public static double resolveActiveFuelTierSpeed(int lavaTicks, int coalTicks, int otherTicks) {
        if (lavaTicks > 0) {
            return FURNACE_SPEED_LAVA;
        }
        if (coalTicks > 0) {
            return FURNACE_SPEED_COAL;
        }
        return otherTicks > 0 ? FURNACE_SPEED_OTHER : 0.0D;
    }

    /**
     * Updates signed speed along a sloped rail using exact kinetic energy conservation:
     * {@code v'^2 = v^2 + 2 * g_rail * deltaYDown}. Eliminates exponential runaway downhill and
     * stops cleanly at the apex of uphill climbs.
     */
    public static double applyElevationEnergy(double signedSpeed, double deltaYDown, double safeMax, boolean inWater) {
        if (Math.abs(deltaYDown) < 1.0E-7D || Math.abs(signedSpeed) < 1.0E-7D) {
            return signedSpeed;
        }
        double g = inWater ? RAIL_GRAVITY_WATER : RAIL_GRAVITY_LAND;
        double vSq = signedSpeed * signedSpeed + 2.0D * g * deltaYDown;
        if (vSq <= 0.0D) {
            return 0.0D;
        }
        double nextMag = Math.min(safeMax, Math.sqrt(vSq));
        return Math.copySign(nextMag, signedSpeed);
    }

    /**
     * Checks whether a cart at {@code cartY} is within vertical capture range of a vanilla rail block
     * at integer {@code railY}, preventing airborne carts from snapping down onto rails far below.
     */
    public static boolean isVanillaRailWithinCatchHeight(
            double cartY, int railY, boolean ascending, boolean airborneCatch
    ) {
        double relY = cartY - railY;
        if (ascending) {
            return relY >= -0.25D && relY <= ASCENDING_RAIL_CATCH_HEIGHT;
        }
        double maxRelY = airborneCatch ? FLAT_RAIL_AIRBORNE_CATCH_HEIGHT : 0.9999D;
        return relY >= -0.15D && relY <= maxRelY;
    }

    @Nullable
    public static FurnaceFuelSpec resolveFurnaceFuel(ItemStack stack) {
        if (stack.isEmpty()) {
            return null;
        }
        boolean isLava = stack.is(Items.LAVA_BUCKET);
        boolean isCoal = stack.is(Items.COAL) || stack.is(Items.CHARCOAL);
        int burnTime = stack.getBurnTime(RecipeType.SMELTING);
        double speedCap = computeFuelSpeedCap(isLava, isCoal, burnTime);
        if (speedCap <= 0.0D) {
            return null;
        }
        int fuelTicks = computeFuelTicks(isLava, isCoal, burnTime);
        ItemStack remainder = isLava ? new ItemStack(Items.BUCKET) : stack.getCraftingRemainingItem();
        return new FurnaceFuelSpec(speedCap, fuelTicks, remainder);
    }

    /**
     * Accelerates {@code currentSpeed} along {@code directionSign} (+1 or -1) by {@code accel}
     * up to {@code maxSpeed}, without ever slowing down a cart that is already moving faster.
     */
    public static double applyCappedBoost(double currentSpeed, double accel, double maxSpeed, double directionSign) {
        if (accel <= 0.0D || maxSpeed <= 0.0D || Math.abs(directionSign) < 1.0E-6D) {
            return currentSpeed;
        }
        double dir = Math.signum(directionSign);
        double signedProj = currentSpeed * dir;
        if (signedProj >= maxSpeed) {
            return currentSpeed;
        }
        double nextProj = Math.min(maxSpeed, signedProj + accel);
        return nextProj * dir;
    }

    /**
     * Powered rail acceleration capped at 8 b/s (0.4 b/t on land) without slowing already-faster carts.
     */
    public static double applyPoweredRailBoost(double speed, double poweredMaxSpeed) {
        double dir = Math.abs(speed) >= 0.01D ? Math.signum(speed) : 1.0D;
        return applyCappedBoost(speed, POWERED_BOOST_ACCEL, poweredMaxSpeed, dir);
    }

    /**
     * Player push acceleration capped at 1 b/s (0.05 b/t on land) without slowing already-faster carts.
     */
    public static double applyPlayerPushCap(double currentSpeed, double pushDir, double accel, double maxPushSpeed) {
        return applyCappedBoost(currentSpeed, accel, maxPushSpeed, pushDir);
    }

    /**
     * Applies active manual reverse handbraking when a seated rider holds backward ({@code S})
     * opposing the minecart's current travel direction ({@code pushDir * currentSpeed < 0}).
     * Clamps cleanly to {@code 0.0} without reversing sign in the same tick.
     */
    public static double applyRiderHandbrake(double currentSpeed, double pushDir) {
        if (Math.abs(currentSpeed) <= 1.0E-6D || Math.abs(pushDir) <= 1.0E-6D) {
            return currentSpeed;
        }
        if (currentSpeed * pushDir >= 0.0D) {
            return currentSpeed;
        }
        double absSpeed = Math.abs(currentSpeed);
        if (absSpeed <= RIDER_BRAKE_STOP_THRESHOLD) {
            return 0.0D;
        }
        double nextAbs = Math.max(0.0D, absSpeed * RIDER_BRAKE_FACTOR - RIDER_BRAKE_DECEL);
        return nextAbs <= RIDER_BRAKE_STOP_THRESHOLD ? 0.0D : Math.copySign(nextAbs, currentSpeed);
    }

    /**
     * Returns {@code true} for container minecarts whose item payload increases rolling and braking
     * slowdown ({@link MinecartChest} and {@link MinecartHopper}).
     */
    public static boolean isWeightedContainerCart(@Nullable AbstractMinecart cart) {
        return cart instanceof MinecartChest || cart instanceof MinecartHopper;
    }

    /**
     * Pure unit-testable slot fill-ratio accumulation for one inventory slot.
     */
    public static double computeNormalizedSlotFill(int count, int itemMaxStackSize, int containerMaxStackSize) {
        if (count <= 0 || itemMaxStackSize <= 0 || containerMaxStackSize <= 0) {
            return 0.0D;
        }
        int effectiveMax = Math.min(containerMaxStackSize, itemMaxStackSize);
        return Mth.clamp((double) count / (double) effectiveMax, 0.0D, 1.0D);
    }

    /**
     * Computes normalized item capacity fill ratio in {@code [0.0, 1.0]} for {@link MinecartChest}
     * and {@link MinecartHopper} without unpacking unopened worldgen loot tables.
     */
    public static double computeContainerFillRatio(@Nullable AbstractMinecart cart) {
        if (!isWeightedContainerCart(cart) || !(cart instanceof AbstractMinecartContainer containerCart)) {
            return 0.0D;
        }
        // Never unpack an unopened mineshaft/worldgen loot-table chest cart prematurely.
        if (containerCart.getLootTable() != null) {
            return 0.0D;
        }
        int slotCount = containerCart.getContainerSize();
        if (slotCount <= 0) {
            return 0.0D;
        }
        int containerMax = containerCart.getMaxStackSize();
        NonNullList<ItemStack> stacks = containerCart.getItemStacks();
        int limit = Math.min(slotCount, stacks.size());
        double totalFill = 0.0D;
        for (int i = 0; i < limit; i++) {
            ItemStack stack = stacks.get(i);
            if (!stack.isEmpty()) {
                totalFill += computeNormalizedSlotFill(stack.getCount(), stack.getMaxStackSize(), containerMax);
            }
        }
        return Mth.clamp(totalFill / (double) slotCount, 0.0D, 1.0D);
    }

    public static int quantizeFillRatio(double fillRatio) {
        return Mth.clamp((int) Math.round(Mth.clamp(fillRatio, 0.0D, 1.0D) * 255.0D), 0, 255);
    }

    public static double dequantizeFillRatio(int fillByte) {
        return Mth.clamp(fillByte, 0, 255) / 255.0D;
    }

    /**
     * Scales a per-tick retention/drag factor {@code baseDrag} in {@code (0, 1]} by normalized
     * container fill ratio {@code fillRatio} in {@code [0, 1]} so damping rate increases linearly
     * from {@code 1x} when empty to {@code 2x} at full item capacity ({@code baseDrag^(1 + fillRatio)}).
     */
    public static double scaleDragByFillRatio(double baseDrag, double fillRatio) {
        double clampedBase = Mth.clamp(baseDrag, 0.0D, 1.0D);
        double clampedFill = Mth.clamp(fillRatio, 0.0D, 1.0D);
        if (clampedFill <= 1.0E-6D || clampedBase <= 0.0D || clampedBase >= 1.0D) {
            return clampedBase;
        }
        double exponent = 1.0D + (CONTAINER_MAX_SLOWDOWN_MULTIPLIER - 1.0D) * clampedFill;
        return Math.pow(clampedBase, exponent);
    }

    /**
     * Returns {@code true} when {@code cart} is an actively fueled furnace minecart whose engine
     * drives its wheels with low rolling resistance rather than unpowered empty-cart braking drag.
     */
    public static boolean isActivelyFueledFurnace(AbstractMinecart cart) {
        return cart instanceof FurnaceCartAccess furnace && furnace.encantation$hasFuel();
    }

    /**
     * Computes per-tick rail rolling drag: regular minecarts always use uniform {@link #EMPTY_DRAG}
     * ({@code 0.96}) whether empty or occupied so physics is identical with or without a rider;
     * actively fueled furnace locomotives use {@link #FUELED_FURNACE_DRAG} ({@code 0.997}) while
     * their engine is driving the wheels.
     */
    public static double railDragFor(boolean isOccupied, boolean isFueledFurnace, boolean inWater) {
        return railDragFor(isOccupied, isFueledFurnace, inWater, 0.0D);
    }

    /**
     * Computes per-tick rail rolling drag including container minecart payload weight slowdown
     * (up to {@code 2x} damping rate at 100% item capacity). Occupancy does not alter rolling
     * drag so ridden and empty minecarts behave identically.
     */
    public static double railDragFor(
            boolean isOccupied,
            boolean isFueledFurnace,
            boolean inWater,
            double containerFillRatio
    ) {
        double baseDrag = isFueledFurnace ? FUELED_FURNACE_DRAG : EMPTY_DRAG;
        double drag = scaleDragByFillRatio(baseDrag, containerFillRatio);
        if (inWater) {
            drag *= WATER_DRAG;
        }
        return drag;
    }

    /**
     * Vanilla horse jump-meter charge curve ({@code LocalPlayer.aiStep}):
     * ramps linearly {@code 0.1 -> 0.9} across ticks {@code 1..9}, peaks at {@code 1.0} on tick {@code 10},
     * and settles smoothly toward {@code 0.8} if over-held past tick {@code 10}.
     */
    public static float computeHorseJumpScale(int chargeTicks) {
        if (chargeTicks <= 0) {
            return 0.0F;
        }
        if (chargeTicks < HORSE_JUMP_SWEET_SPOT_TICKS) {
            return chargeTicks * 0.1F;
        }
        return 0.8F + 2.0F / (float) (chargeTicks - 9) * 0.1F;
    }

    /**
     * Simulates the exact discrete-tick vertical apex height reached by {@code MinecartEngine.stepAirborne}
     * starting from vertical launch speed {@code initialVy} under per-tick {@code gravity} and {@code airDrag}.
     */
    public static double simulateDiscreteJumpApex(double initialVy, double gravity, double airDrag) {
        if (initialVy <= gravity || gravity <= 0.0D) {
            return 0.0D;
        }
        double y = 0.0D;
        double vy = initialVy;
        for (int tick = 0; tick < 256; tick++) {
            double stepVy = vy - gravity;
            if (stepVy <= 0.0D) {
                break;
            }
            y += stepVy;
            vy = stepVy * airDrag;
        }
        return y;
    }

    /**
     * Solves for the exact initial launch velocity {@code v0} whose discrete {@code stepAirborne}
     * trajectory peaks at {@code targetHeight} blocks (reaching {@code 1.50} blocks at full charge).
     */
    public static double solveLaunchVelocityForHeight(double targetHeight, double gravity, double airDrag) {
        if (targetHeight <= 0.0D || gravity <= 0.0D) {
            return 0.0D;
        }
        double lo = gravity;
        double hi = Math.max(1.0D, Math.sqrt(2.0D * gravity * targetHeight) * 3.0D + gravity * 2.0D);
        while (simulateDiscreteJumpApex(hi, gravity, airDrag) < targetHeight && hi < 16.0D) {
            hi *= 2.0D;
        }
        for (int i = 0; i < 56; i++) {
            double mid = 0.5D * (lo + hi);
            if (simulateDiscreteJumpApex(mid, gravity, airDrag) < targetHeight) {
                lo = mid;
            } else {
                hi = mid;
            }
        }
        return 0.5D * (lo + hi);
    }

    /**
     * Maps a normalized horse jump charge {@code jumpScale} in {@code (0, 1]} to an upward/normal
     * launch velocity calibrated so {@code jumpScale == 1.0} peaks at {@link #MAX_MINECART_JUMP_HEIGHT}
     * ({@code 1.50} blocks on land) and partial charges scale jump height proportionally.
     */
    public static double computeMinecartJumpVelocity(float jumpScale) {
        if (jumpScale <= 0.0F) {
            return 0.0D;
        }
        double clampedScale = Mth.clamp(jumpScale, 0.0F, 1.0F);
        if (clampedScale >= 0.999D) {
            return MAX_JUMP_VERTICAL_VELOCITY;
        }
        return solveLaunchVelocityForHeight(
                MAX_MINECART_JUMP_HEIGHT * clampedScale,
                DEFAULT_MINECART_GRAVITY_LAND,
                AIR_DRAG
        );
    }

    /**
     * Furnace minecart acceleration calibrated under fueled rolling drag ({@code 0.997}) so
     * acceleration from standstill reaches top speed in ~2s (other, 8 b/s), ~4s (coal, 16 b/s),
     * and ~8s (lava, 32 b/s), without slowing a cart that gravity pushed even faster.
     */
    public static double applyFurnaceAccel(double currentSpeed, double pushDir, double fuelMaxSpeed) {
        if (fuelMaxSpeed <= 0.0D || Math.abs(pushDir) < 1.0E-6D) {
            return currentSpeed;
        }
        double accel = FURNACE_ACCEL_BASE + fuelMaxSpeed * FURNACE_ACCEL_TIER_SCALE;
        return applyCappedBoost(currentSpeed, accel, fuelMaxSpeed, pushDir);
    }

    /**
     * Pure 1D along-contact collision impulse between a moving cart ({@code pusherSpeed > 0}) and
     * another cart ({@code targetSpeed} signed along the same contact axis). Guarantees
     * {@code targetSpeed >= pusherSpeed} after impact (preventing clipping and pass-through) while
     * supporting elastic momentum transfer and smooth fueled-furnace locomotive train pushing.
     */
    public static CartCollisionResult resolveCartCollision(
            double pusherSpeed,
            double targetSpeed,
            boolean pusherIsFueledFurnace,
            boolean targetIsFueledFurnace,
            double pusherFuelCap,
            double pusherMaxSpeed,
            double targetMaxSpeed
    ) {
        double closing = pusherSpeed - targetSpeed;

        // Coupled fueled furnace locomotive smoothly pushing a non-furnace train ahead of it.
        if (pusherIsFueledFurnace && !targetIsFueledFurnace && targetSpeed >= -0.05D
                && closing < FURNACE_COUPLED_CLOSING_THRESHOLD) {
            double desired = Math.max(
                    pusherSpeed,
                    Math.min(pusherFuelCap, Math.max(pusherSpeed, targetSpeed) + 0.02D)
            );
            double nextTarget = Mth.clamp(Math.max(targetSpeed, desired), -targetMaxSpeed, targetMaxSpeed);
            double nextPusher = Mth.clamp(Math.min(pusherSpeed, nextTarget), -pusherMaxSpeed, pusherMaxSpeed);
            return new CartCollisionResult(nextPusher, nextTarget);
        }

        if (closing <= 1.0E-6D) {
            return new CartCollisionResult(
                    Mth.clamp(pusherSpeed, -pusherMaxSpeed, pusherMaxSpeed),
                    Mth.clamp(targetSpeed, -targetMaxSpeed, targetMaxSpeed)
            );
        }

        double m1 = pusherIsFueledFurnace ? FURNACE_MASS : REGULAR_CART_MASS;
        double m2 = targetIsFueledFurnace ? FURNACE_MASS : REGULAR_CART_MASS;
        double e = (pusherIsFueledFurnace && !targetIsFueledFurnace)
                ? FURNACE_COLLISION_RESTITUTION
                : CART_COLLISION_RESTITUTION;

        double invTotalMass = 1.0D / (m1 + m2);
        double nextPusher = ((m1 - e * m2) * pusherSpeed + (1.0D + e) * m2 * targetSpeed) * invTotalMass;
        double nextTarget = ((1.0D + e) * m1 * pusherSpeed + (m2 - e * m1) * targetSpeed) * invTotalMass;

        nextPusher = Mth.clamp(nextPusher, -pusherMaxSpeed, pusherMaxSpeed);
        nextTarget = Mth.clamp(nextTarget, -targetMaxSpeed, targetMaxSpeed);
        if (nextPusher > nextTarget) {
            nextPusher = nextTarget;
        }
        return new CartCollisionResult(nextPusher, nextTarget);
    }

    /**
     * Tests whether a cart advancing from {@code prevCenter} to {@code candCenter} along unit
     * {@code travelDir} makes blocking contact with another cart at {@code otherCenter}, ignoring
     * carts on adjacent parallel tracks ({@code perpDist >= CART_COLLISION_PERP_MAX}) or carts
     * already cleanly behind the moving cart.
     */
    public static boolean isCartContactBlocking(
            Vec3 prevCenter,
            Vec3 candCenter,
            Vec3 travelDir,
            Vec3 otherCenter
    ) {
        Vec3 delta = otherCenter.subtract(candCenter);
        double along = delta.dot(travelDir);
        if (along > CART_CONTACT_SPACING || along < -CART_CONTACT_SPACING * 0.5D) {
            return false;
        }
        double perpSq = delta.lengthSqr() - along * along;
        if (perpSq >= CART_COLLISION_PERP_MAX * CART_COLLISION_PERP_MAX) {
            return false;
        }
        Vec3 prevDelta = otherCenter.subtract(prevCenter);
        double prevAlong = prevDelta.dot(travelDir);
        // Never block a cart that is already moving away from a cart strictly behind it.
        if (prevAlong < -0.05D && delta.lengthSqr() > prevDelta.lengthSqr()) {
            return false;
        }
        return along >= -0.25D || prevAlong >= -0.05D;
    }

    public static boolean isCurvedVanillaRail(RailShape shape) {
        return shape == RailShape.SOUTH_EAST
                || shape == RailShape.SOUTH_WEST
                || shape == RailShape.NORTH_WEST
                || shape == RailShape.NORTH_EAST;
    }

    public static boolean isComplementaryDiagonalPair(@Nullable RailShape prev, RailShape curr) {
        if (prev == null) {
            return false;
        }
        return (prev == RailShape.SOUTH_EAST && curr == RailShape.NORTH_WEST)
                || (prev == RailShape.NORTH_WEST && curr == RailShape.SOUTH_EAST)
                || (prev == RailShape.SOUTH_WEST && curr == RailShape.NORTH_EAST)
                || (prev == RailShape.NORTH_EAST && curr == RailShape.SOUTH_WEST);
    }

    /**
     * Returns {@code true} when a minecart entering a sharp 90-degree vanilla corner exceeds the
     * corner derailment threshold (8.5 b/s) from a non-diagonal approach.
     */
    public static boolean shouldDerailVanillaCorner(@Nullable RailShape prevShape, RailShape currShape, double speed) {
        if (!isCurvedVanillaRail(currShape) || speed <= VANILLA_CORNER_DERAIL_SPEED) {
            return false;
        }
        return !isComplementaryDiagonalPair(prevShape, currShape);
    }

    /**
     * Evaluates whether a minecart riding an inverted/overhanging or sideways wall-ride spline
     * has stalled and should detach from the track.
     */
    public static DetachDecision evaluateSplineDetachment(
            Vec3 frameUp,
            Vec3 frameForward,
            double speed,
            int currentStallTicks
    ) {
        double absSpeed = Math.abs(speed);
        if (frameUp.y < -0.15D) {
            double overhang = -frameUp.y;
            double requiredSpeed = INVERTED_DETACH_MIN_SPEED * overhang;
            if (absSpeed < INSTANT_INVERTED_DETACH_SPEED) {
                return new DetachDecision(true, 0);
            }
            if (absSpeed < requiredSpeed) {
                int next = currentStallTicks + 1;
                return new DetachDecision(next >= DETACH_GRACE_TICKS, next >= DETACH_GRACE_TICKS ? 0 : next);
            }
            return new DetachDecision(false, 0);
        }

        // Sideways wall-ride (track nearly horizontal while attached to a vertical wall):
        // straight vertical climbs (|forward.y| >= 0.35) naturally roll back down instead of detaching.
        if (Math.abs(frameUp.y) < 0.25D && Math.abs(frameForward.y) < 0.35D) {
            if (absSpeed < WALL_RIDE_DETACH_MIN_SPEED) {
                int next = currentStallTicks + 1;
                return new DetachDecision(next >= DETACH_GRACE_TICKS, next >= DETACH_GRACE_TICKS ? 0 : next);
            }
            return new DetachDecision(false, 0);
        }

        return new DetachDecision(false, 0);
    }

    /**
     * Finds the closest point on a 3D spline curve to {@code worldPos} using a coarse scan followed
     * by local golden-section refinement.
     */
    public static CurveProjection findClosestPointOnCurve(SplineCurve curve, Vec3 worldPos) {
        double len = curve.arcLength();
        int samples = 16;
        double bestDist = 0.0D;
        double bestDistSq = Double.MAX_VALUE;
        for (int i = 0; i <= samples; i++) {
            double d = (len * i) / samples;
            double dSq = curve.distanceToSqrAtDistance(d, worldPos);
            if (dSq < bestDistSq) {
                bestDistSq = dSq;
                bestDist = d;
            }
        }

        double step = len / samples;
        double lo = Math.max(0.0D, bestDist - step);
        double hi = Math.min(len, bestDist + step);
        double phi = 0.6180339887498949D;
        double x1 = hi - phi * (hi - lo);
        double x2 = lo + phi * (hi - lo);
        double f1 = curve.distanceToSqrAtDistance(x1, worldPos);
        double f2 = curve.distanceToSqrAtDistance(x2, worldPos);
        for (int iter = 0; iter < 8; iter++) {
            if (f1 < f2) {
                hi = x2;
                x2 = x1;
                f2 = f1;
                x1 = hi - phi * (hi - lo);
                f1 = curve.distanceToSqrAtDistance(x1, worldPos);
            } else {
                lo = x1;
                x1 = x2;
                f1 = f2;
                x2 = lo + phi * (hi - lo);
                f2 = curve.distanceToSqrAtDistance(x2, worldPos);
            }
        }

        double refinedDist = 0.5D * (lo + hi);
        SplineCurve.Frame frame = curve.evaluateAtDistance(refinedDist);
        return new CurveProjection(refinedDist, frame, frame.position().distanceToSqr(worldPos));
    }

    /**
     * Converts a track-contact exit point {@code rawExitPos} with track normal {@code exitUp}
     * into the upright entity origin whose visual center {@code p + (0, 0.35, 0)} matches the
     * cart's on-track visual center {@code rawExitPos + exitUp * 0.35}.
     * <ul>
     *   <li>Floor ({@code up = (0, +1, 0)}): zero shift.</li>
     *   <li>Ceiling ({@code up = (0, -1, 0)}): {@code -0.70} Y shift so the upright hitbox
     *       clears the solid ceiling block completely while keeping the visual cart in place.</li>
     *   <li>Wall ({@code up = (±1, 0, 0)}): {@code (±0.35, -0.35, 0)} shift toward open air.</li>
     * </ul>
     */
    public static Vec3 computeClearExitPositionMath(Vec3 rawExitPos, Vec3 exitUp) {
        Vec3 normUp = exitUp.lengthSqr() > 1.0E-6D ? exitUp.normalize() : new Vec3(0.0D, 1.0D, 0.0D);
        return rawExitPos.add(
                normUp.x * CART_HALF_HEIGHT,
                (normUp.y - 1.0D) * CART_HALF_HEIGHT,
                normUp.z * CART_HALF_HEIGHT
        );
    }

    /**
     * Computes the resting arc-length parameter {@code s} in {@code [0, arcLength]} when a cart is
     * stopped by a solid bumper block directly ahead of a flat or descending rail exit, keeping the
     * cart's hitbox flush against the block face rather than protruding halfway into the block.
     */
    public static double computeBumperStopDistance(
            double arcLength,
            boolean forwardExit,
            double rawBoundaryProjection,
            double cartHalfWidth,
            double slopeHorizontalFactor
    ) {
        if (arcLength <= 1.0E-6D) {
            return 0.0D;
        }
        double clampedProj = Mth.clamp(rawBoundaryProjection, 0.0D, 0.5D);
        double distToFace = 0.5D - clampedProj;
        double horizBackoff = Math.max(0.05D, cartHalfWidth - distToFace);
        double arcBackoff = horizBackoff / Math.max(0.5D, slopeHorizontalFactor);
        double cappedBackoff = Math.min(arcBackoff, arcLength * 0.5D);
        return forwardExit
                ? Mth.clamp(arcLength - cappedBackoff, 0.0D, arcLength)
                : Mth.clamp(cappedBackoff, 0.0D, arcLength);
    }

    /**
     * Computes a guaranteed collision-free entity origin inside the {@code 1x1x1} rail/anchor block
     * cell {@code cellPos} ({@code 0.98 x 0.70} minecart AABB fits strictly inside {@code (0, 1)^3}
     * without touching any of the 26 surrounding neighbor blocks). Used as a pre-impact sweep origin
     * when the track endpoint itself already penetrates an adjacent solid block.
     */
    public static Vec3 computeSafeCellInteriorOrigin(BlockPos cellPos, Vec3 exitUp, double cartHeight) {
        double safeHeight = Mth.clamp(cartHeight, 0.1D, 0.98D);
        double localY;
        if (exitUp.y >= 0.25D) {
            localY = Math.min(RailPose.SURFACE_OFFSET, 0.99D - safeHeight);
        } else if (exitUp.y <= -0.25D) {
            localY = Math.max(0.01D, 1.0D - RailPose.SURFACE_OFFSET - safeHeight);
        } else {
            localY = Math.max(0.01D, (1.0D - safeHeight) * 0.5D);
        }
        return new Vec3(cellPos.getX() + 0.5D, cellPos.getY() + localY, cellPos.getZ() + 0.5D);
    }

    /**
     * Zeroes any axis of {@code vectorToClamp} directed along {@code requestedStep} where actual
     * post-collision displacement was blocked to less than 25% of {@code requestedStep}.
     */
    public static Vec3 clampBlockedVelocityAxes(Vec3 requestedStep, Vec3 actualStep, Vec3 vectorToClamp) {
        double x = vectorToClamp.x;
        double y = vectorToClamp.y;
        double z = vectorToClamp.z;
        if (Math.abs(requestedStep.x) > 1.0E-4D
                && requestedStep.x * x > 0.0D
                && Math.abs(actualStep.x) < Math.abs(requestedStep.x) * 0.25D) {
            x = 0.0D;
        }
        if (Math.abs(requestedStep.y) > 1.0E-4D
                && requestedStep.y * y > 0.0D
                && Math.abs(actualStep.y) < Math.abs(requestedStep.y) * 0.25D) {
            y = 0.0D;
        }
        if (Math.abs(requestedStep.z) > 1.0E-4D
                && requestedStep.z * z > 0.0D
                && Math.abs(actualStep.z) < Math.abs(requestedStep.z) * 0.25D) {
            z = 0.0D;
        }
        return new Vec3(x, y, z);
    }

    /**
     * Computes a light-probe point offset from {@code cartPos} along {@code trackUp} so ceiling
     * and wall carts sample open air instead of the opaque supporting block behind their wheels.
     */
    public static Vec3 computeLightProbePoint(Vec3 cartPos, Vec3 trackUp, double offset) {
        Vec3 normUp = trackUp.lengthSqr() > 1.0E-6D ? trackUp.normalize() : new Vec3(0.0D, 1.0D, 0.0D);
        return cartPos.add(normUp.scale(offset));
    }

    /**
     * Computes the rotated passenger/camera eye position pivoting around the cart's visual center
     * {@code cartPos + (0, CART_HALF_HEIGHT, 0)} during post-exit tilt blending.
     * Continuous with on-track foot-pivoted eye position when {@code cartPos} was shifted by
     * {@link #computeClearExitPositionMath} at exit, and equals vanilla eye position at identity.
     */
    public static Vec3 computeCenterPivotedEyePosition(Vec3 cartPos, double localEyeY, Quaternionf tiltRot) {
        Vector3d offset = new Vector3d(0.0D, localEyeY - CART_HALF_HEIGHT, 0.0D);
        tiltRot.transform(offset);
        return cartPos.add(offset.x, CART_HALF_HEIGHT + offset.y, offset.z);
    }

    /**
     * Builds a full 3D cart orientation quaternion (local {@code +Z} forward, local {@code +Y} up)
     * aligned with a horizontal heading and ballistic velocity pitch, without gimbal lock.
     */
    public static Quaternionf computeBallisticOrientation(
            Vec3 velocity,
            double fallbackHorizX,
            double fallbackHorizZ,
            Quaternionf out
    ) {
        double horizLenSq = velocity.x * velocity.x + velocity.z * velocity.z;
        double hx;
        double hz;
        double horizSpeed;
        if (horizLenSq > 1.0E-6D) {
            horizSpeed = Math.sqrt(horizLenSq);
            hx = velocity.x / horizSpeed;
            hz = velocity.z / horizSpeed;
        } else {
            double fbLenSq = fallbackHorizX * fallbackHorizX + fallbackHorizZ * fallbackHorizZ;
            if (fbLenSq > 1.0E-6D) {
                double inv = 1.0D / Math.sqrt(fbLenSq);
                hx = fallbackHorizX * inv;
                hz = fallbackHorizZ * inv;
            } else {
                hx = 0.0D;
                hz = 1.0D;
            }
            horizSpeed = 0.0D;
        }
        double pitchRad = Mth.clamp(
                Math.atan2(velocity.y, Math.max(horizSpeed, 0.14D)),
                Math.toRadians(-70.0D),
                Math.toRadians(70.0D)
        );
        double cosP = Math.cos(pitchRad);
        double sinP = Math.sin(pitchRad);
        Vec3 fwd = new Vec3(hx * cosP, sinP, hz * cosP).normalize();
        Vec3 right = new Vec3(hz, 0.0D, -hx).normalize();
        Vec3 up = fwd.cross(right).normalize();
        return orientationFromBasis(right, up, fwd, out);
    }

    /**
     * Builds an upright horizontal cart orientation quaternion (local {@code +Z} forward, {@code +Y} up).
     */
    public static Quaternionf computeUprightOrientation(double horizX, double horizZ, Quaternionf out) {
        double lenSq = horizX * horizX + horizZ * horizZ;
        double hx;
        double hz;
        if (lenSq > 1.0E-8D) {
            double inv = 1.0D / Math.sqrt(lenSq);
            hx = horizX * inv;
            hz = horizZ * inv;
        } else {
            hx = 0.0D;
            hz = 1.0D;
        }
        Vec3 fwd = new Vec3(hx, 0.0D, hz);
        Vec3 up = new Vec3(0.0D, 1.0D, 0.0D);
        Vec3 right = up.cross(fwd).normalize();
        return orientationFromBasis(right, up, fwd, out);
    }

    /**
     * Converts a right-handed orthonormal basis {@code (right, up, forward)} where
     * {@code right = up x forward} into a unit {@link Quaternionf}.
     */
    public static Quaternionf orientationFromBasis(Vec3 right, Vec3 up, Vec3 forward, Quaternionf out) {
        Matrix3d basis = new Matrix3d(
                right.x, right.y, right.z,
                up.x, up.y, up.z,
                forward.x, forward.y, forward.z
        );
        return basis.getNormalizedRotation(out);
    }

    /**
     * Caps external player body-push velocity applied to a minecart at 1 b/s (0.05 b/t) without
     * slowing down an already-faster cart.
     */
    public static void applyPlayerBodyPush(AbstractMinecart cart, Player player) {
        double dx = player.getX() - cart.getX();
        double dz = player.getZ() - cart.getZ();
        double distSq = dx * dx + dz * dz;
        if (distSq < 1.0E-4D) {
            return;
        }
        double dist = Math.sqrt(distSq);
        double nx = dx / dist;
        double nz = dz / dist;
        double pushStrength = Math.min(1.0D, 1.0D / dist) * 0.05D;
        double pushDirX = -nx;
        double pushDirZ = -nz;

        double maxPush = playerPushMaxSpeed(cart.isInWater());
        Vec3 vel = cart.getDeltaMovement();
        double currentAlongPush = vel.x * pushDirX + vel.z * pushDirZ;
        if (currentAlongPush < maxPush) {
            double delta = Math.min(pushStrength, maxPush - currentAlongPush);
            cart.setDeltaMovement(vel.x + pushDirX * delta, vel.y, vel.z + pushDirZ * delta);
        }
        player.push(nx * pushStrength * 0.25D, 0.0D, nz * pushStrength * 0.25D);
    }

    public static double computeGroundSkidDrag(Level level, AbstractMinecart cart) {
        return computeGroundSkidDrag(level, cart, 0.0D);
    }

    public static double computeGroundSkidDrag(Level level, AbstractMinecart cart, double containerFillRatio) {
        double baseDrag;
        if (cart.isInWater()) {
            baseDrag = WATER_GROUND_DRAG;
        } else {
            BlockPos below = BlockPos.containing(cart.getX(), cart.getY() - 0.1D, cart.getZ());
            BlockState state = level.getBlockState(below);
            if (state.is(BlockTags.ICE)) {
                baseDrag = ICE_SKID_DRAG;
            } else if (state.is(Blocks.SOUL_SAND) || state.is(Blocks.HONEY_BLOCK) || state.is(Blocks.SLIME_BLOCK)) {
                baseDrag = STICKY_SKID_DRAG;
            } else {
                baseDrag = GROUND_SKID_DRAG;
            }
        }
        return scaleDragByFillRatio(baseDrag, containerFillRatio);
    }

    /**
     * Locates a vanilla {@link BaseRailBlock} at or immediately below {@code pos}, checking the cart's
     * current block first so stacked overpasses work properly and enforcing vertical catch bounds so
     * airborne carts never snap down onto rails far underneath.
     */
    @Nullable
    public static BlockPos findVanillaRail(Level level, Vec3 pos, boolean airborneCatch) {
        int i = Mth.floor(pos.x);
        int j = Mth.floor(pos.y);
        int k = Mth.floor(pos.z);

        BlockPos at = new BlockPos(i, j, k);
        if (level.isLoaded(at)) {
            BlockState atState = level.getBlockState(at);
            if (BaseRailBlock.isRail(atState)) {
                boolean ascending = ((BaseRailBlock) atState.getBlock())
                        .getRailDirection(atState, level, at, null).isAscending();
                if (isVanillaRailWithinCatchHeight(pos.y, j, ascending, airborneCatch)) {
                    return at;
                }
            }
        }

        BlockPos below = new BlockPos(i, j - 1, k);
        if (level.isLoaded(below)) {
            BlockState belowState = level.getBlockState(below);
            if (BaseRailBlock.isRail(belowState)) {
                boolean ascending = ((BaseRailBlock) belowState.getBlock())
                        .getRailDirection(belowState, level, below, null).isAscending();
                if (isVanillaRailWithinCatchHeight(pos.y, j - 1, ascending, airborneCatch)) {
                    return below;
                }
            }
        }
        return null;
    }

    /**
     * Locates a {@link SplineRailAnchorBlock} at or immediately below {@code pos}. When
     * {@code airborneVel} is non-null, enforces contact-surface proximity and rejects catching
     * anchors the cart is actively moving away from (e.g., falling downward past a ceiling anchor).
     */
    @Nullable
    public static BlockPos findAnchor(Level level, Vec3 pos, @Nullable Vec3 airborneVel) {
        BlockPos at = BlockPos.containing(pos);
        if (isAnchorCatchable(level, at, pos, airborneVel)) {
            return at;
        }
        BlockPos below = at.below();
        if (pos.y - below.getY() < 0.75D && isAnchorCatchable(level, below, pos, airborneVel)) {
            return below;
        }
        return null;
    }

    private static boolean isAnchorCatchable(
            Level level, BlockPos candidatePos, Vec3 cartPos, @Nullable Vec3 airborneVel
    ) {
        if (!level.isLoaded(candidatePos)) {
            return false;
        }
        BlockState state = level.getBlockState(candidatePos);
        if (!(state.getBlock() instanceof SplineRailAnchorBlock)) {
            return false;
        }
        if (!(level.getBlockEntity(candidatePos) instanceof SplineRailAnchorBlockEntity be)) {
            return false;
        }
        RailPose pose = be.getAnchorPose();
        if (airborneVel == null) {
            return pose.up().y > 0.25D && Math.abs(cartPos.y - pose.position().y) <= 0.65D;
        }
        Vec3 cartVisualCenter = cartPos.add(0.0D, CART_HALF_HEIGHT, 0.0D);
        Vec3 anchorVisualCenter = pose.position().add(pose.up().scale(CART_HALF_HEIGHT));
        if (cartPos.distanceToSqr(pose.position()) > MID_SPAN_CATCH_RADIUS * MID_SPAN_CATCH_RADIUS
                && cartVisualCenter.distanceToSqr(anchorVisualCenter) > MID_SPAN_CATCH_RADIUS * MID_SPAN_CATCH_RADIUS) {
            return false;
        }
        // Do not re-grab a surface when actively moving away from it along its outward normal.
        return airborneVel.dot(pose.up()) <= 0.15D;
    }
}
