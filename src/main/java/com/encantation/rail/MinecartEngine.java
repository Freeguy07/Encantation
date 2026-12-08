package com.encantation.rail;

import com.encantation.config.EncantationConfig;
import com.encantation.network.EncantationNetwork;
import com.encantation.network.SyncMinecartStatePayload;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PoweredRailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Unified 3-mode minecart physics &amp; synchronization engine ({@code ON_TRACK}, {@code AIRBORNE},
 * {@code GROUND}) running identically on server and client across vanilla rails, 3D spline rails,
 * ballistic flight, and ground skidding.
 */
public final class MinecartEngine {
    private static final double RIDER_PUSH_ACCEL_VANILLA = 0.02D;
    private static final double RIDER_PUSH_MAX_SPEED_VANILLA = 0.20D;
    private static final double ANCHOR_EFFECT_MARGIN = 0.65D;
    private static final int MAX_CASCADE_DEPTH = 16;
    private static final double TRACK_IMPACT_CURVE_SUBSTEP = 0.50D;
    private static final ResourceKey<DamageType> MINECART_IMPACT_DAMAGE_TYPE = ResourceKey.create(
            Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath("encantation", "minecart_impact")
    );

    private MinecartEngine() {
    }

    public static boolean isFullEngineEnabled(boolean clientSide) {
        return EncantationConfig.isMinecartMomentumPhysicsEnabled(clientSide);
    }

    public static boolean isEngineManagingCart(AbstractMinecart cart, MinecartEngineState state) {
        boolean clientSide = cart.level().isClientSide;
        if (isFullEngineEnabled(clientSide)) {
            return true;
        }
        return EncantationConfig.isSplineRailsEnabled(clientSide) && state.isOnSpline();
    }

    public static double maxSpeedFor(AbstractMinecart cart) {
        if (isFullEngineEnabled(cart.level().isClientSide)) {
            return MinecartMomentumPhysics.maxSafeSpeed(cart.isInWater());
        }
        return cart.isInWater()
                ? MinecartMomentumPhysics.VANILLA_MAX_SPEED_WATER
                : MinecartMomentumPhysics.VANILLA_MAX_SPEED_LAND;
    }

    /**
     * Checks on the client whether a minecart is currently on any rail (engine track, vanilla rail,
     * or spline anchor) — used by sound mixins when running in fallback vanilla mode.
     */
    public static boolean isCartOnAnyRailClient(AbstractMinecart cart) {
        MinecartEngineState state = ((SplineCartAccess) cart).encantation$getEngineState();
        if (isEngineManagingCart(cart, state)) {
            return state.isOnTrack();
        }
        Level level = cart.level();
        Vec3 pos = cart.position();
        if (MinecartMomentumPhysics.findVanillaRail(level, pos, true) != null) {
            return true;
        }
        return EncantationConfig.isSplineRailsEnabled(true)
                && MinecartMomentumPhysics.findAnchor(level, pos, null) != null;
    }

    /**
     * Fallback entry hook used only when {@code minecartMomentumPhysicsEnabled == false} and
     * {@code splineRailsEnabled == true}, allowing a vanilla-controlled cart to enter a spline
     * anchor cleanly.
     */
    public static boolean tryEnterSplineFallbackServer(AbstractMinecart cart, MinecartEngineState state) {
        if (cart.level().isClientSide || !EncantationConfig.isSplineRailsEnabled(false)) {
            return false;
        }
        Level level = cart.level();
        BlockPos anchorPos = MinecartMomentumPhysics.findAnchor(level, cart.position(), null);
        if (anchorPos == null || state.isBlockIgnored(anchorPos)) {
            return false;
        }
        TrackSegment seg = TrackSegment.resolve(level, TrackSegment.Kind.SINGLE_ANCHOR, anchorPos, anchorPos, cart);
        if (seg == null) {
            return false;
        }
        double dist = seg.projectPositionToDistance(cart.position());
        SplineCurve.Frame frame = seg.evaluateAtDistance(dist);
        double signedSpeed = cart.getDeltaMovement().dot(frame.forward());
        double maxSpeed = maxSpeedFor(cart);
        signedSpeed = Mth.clamp(signedSpeed, -maxSpeed, maxSpeed);
        state.enterTrack(seg, dist, signedSpeed, frame, true);
        applyTrackCartPose(cart, frame, signedSpeed);
        syncToTracking(cart, state, true, null);
        return true;
    }

    public static boolean canPlayerChargeJump(@Nullable Player player, @Nullable AbstractMinecart cart) {
        if (player == null || cart == null || !cart.isAlive() || cart.getFirstPassenger() != player) {
            return false;
        }
        boolean clientSide = cart.level().isClientSide;
        if (!isFullEngineEnabled(clientSide)) {
            return false;
        }
        MinecartEngineState state = ((SplineCartAccess) cart).encantation$getEngineState();
        return state.isOnTrack() && state.jumpCooldownTicks() <= 0;
    }

    public static boolean refreshServerContainerFill(AbstractMinecart cart, MinecartEngineState state) {
        if (cart.level().isClientSide) {
            return false;
        }
        if (!MinecartMomentumPhysics.isWeightedContainerCart(cart)) {
            return state.setContainerFillByte(0);
        }
        int quantized = MinecartMomentumPhysics.quantizeFillRatio(
                MinecartMomentumPhysics.computeContainerFillRatio(cart)
        );
        return state.setContainerFillByte(quantized);
    }

    public static void tickServer(AbstractMinecart cart, MinecartEngineState state) {
        tickServerInternal(cart, state, 0);
    }

    private static void tickServerInternal(AbstractMinecart cart, MinecartEngineState state, int cascadeDepth) {
        long now = cart.level().getGameTime();
        if (state.hasTickedAt(now) || state.isTickInProgress()) {
            return;
        }
        state.beginEngineTick(now);
        try {
            ensureInitialized(cart, state, false);
            boolean fillChanged = refreshServerContainerFill(cart, state);
            int seqBefore = state.stateSeq();
            switch (state.mode()) {
                case ON_TRACK -> stepOnTrack(cart, state, false, cascadeDepth);
                case AIRBORNE -> stepAirborne(cart, state, false);
                case GROUND -> stepGround(cart, state, false);
            }
            if (fillChanged && state.stateSeq() == seqBefore) {
                syncToTracking(cart, state, false, null);
            }
        } finally {
            state.endEngineTick();
        }
    }

    public static void tickClient(AbstractMinecart cart, MinecartEngineState state) {
        long now = cart.level().getGameTime();
        if (state.hasTickedAt(now) || state.isTickInProgress()) {
            return;
        }
        state.beginEngineTick(now);
        try {
            ensureInitialized(cart, state, true);
            switch (state.mode()) {
                case ON_TRACK -> stepOnTrack(cart, state, true, 0);
                case AIRBORNE -> stepAirborne(cart, state, true);
                case GROUND -> stepGround(cart, state, true);
            }
        } finally {
            state.endEngineTick();
        }
    }

    private static void ensureInitialized(AbstractMinecart cart, MinecartEngineState state, boolean clientSide) {
        if (state.isEngineInitialized()) {
            return;
        }
        Level level = cart.level();
        Vec3 pos = cart.position();
        Vec3 vel = cart.getDeltaMovement();

        if (EncantationConfig.isSplineRailsEnabled(clientSide)) {
            BlockPos anchorPos = MinecartMomentumPhysics.findAnchor(level, pos, null);
            if (anchorPos != null) {
                TrackSegment seg = TrackSegment.resolve(level, TrackSegment.Kind.SINGLE_ANCHOR, anchorPos, anchorPos, cart);
                if (seg != null) {
                    double dist = seg.projectPositionToDistance(pos);
                    SplineCurve.Frame frame = seg.evaluateAtDistance(dist);
                    double speed = Mth.clamp(vel.dot(frame.forward()), -maxSpeedFor(cart), maxSpeedFor(cart));
                    state.enterTrack(seg, dist, speed, frame, true);
                    applyTrackCartPose(cart, frame, speed);
                    if (!clientSide) {
                        syncToTracking(cart, state, true, null);
                    }
                    return;
                }
            }
        }

        BlockPos railPos = MinecartMomentumPhysics.findVanillaRail(level, pos, false);
        if (railPos != null) {
            TrackSegment seg = TrackSegment.resolve(level, TrackSegment.Kind.VANILLA_RAIL, railPos, railPos, cart);
            if (seg != null) {
                double dist = seg.projectPositionToDistance(pos);
                SplineCurve.Frame frame = seg.evaluateAtDistance(dist);
                double speed = Mth.clamp(vel.dot(frame.forward()), -maxSpeedFor(cart), maxSpeedFor(cart));
                state.enterTrack(seg, dist, speed, frame, true);
                applyTrackCartPose(cart, frame, speed);
                if (!clientSide) {
                    syncToTracking(cart, state, true, null);
                }
                return;
            }
        }

        if (cart.onGround()) {
            state.transitionToGround(vel, true);
        } else {
            state.transitionToAirborne(vel, null);
        }
        MinecartEngineState.lockRendererYaw(cart);
        if (!clientSide) {
            syncToTracking(cart, state, true, null);
        }
    }

    private record TrackAdvanceProbe(
            TrackSegment seg,
            double dist,
            double moveSign,
            SplineCurve.Frame frame,
            boolean crossedSegment
    ) {
    }

    private record RiderControlResult(double speed, boolean forwardPushing, boolean handbraking) {
    }

    private record ImpactSweepSpan(Vec3 prevCenter, Vec3 currCenter, Vec3 travelDir, double speedBpt) {
    }

    private static final class TrackStepCursor {
        TrackSegment seg;
        double arcLength;
        double dist;
        double speed;
        double moveSign;
        boolean segmentChanged;
        boolean crossedSeam;
        boolean hitBumper;
        boolean exitedTrack;
        boolean railBraked;

        TrackStepCursor(TrackSegment seg, double dist, double speed, double moveSign) {
            this.seg = seg;
            this.arcLength = seg.arcLength();
            this.dist = dist;
            this.speed = speed;
            this.moveSign = moveSign;
        }
    }

    private static void stepOnTrack(
            AbstractMinecart cart, MinecartEngineState state, boolean clientSide, int cascadeDepth
    ) {
        Level level = cart.level();
        TrackSegment seg = state.resolveTrackSegment(level, cart);
        if (seg == null) {
            if (state.isWaitingForUnloadedTrackChunk(level)) {
                state.holdForUnloadedChunk();
                cart.setDeltaMovement(Vec3.ZERO);
                return;
            }
            BlockPos brokenPos = state.startPos();
            Vec3 exitUp = state.lastTrackUp();
            Vec3 exitDir = state.lastWorldTangent().scale(state.trackSpeed() >= 0.0D ? 1.0D : -1.0D);
            Vec3 exitVel = state.lastWorldTangent().scale(state.trackSpeed());
            Vec3 rawPos = cart.position();
            Vec3 clearPos = computeClearExitPosition(level, cart, rawPos, exitUp);
            ResolvedTrackExit resolved = resolveCollisionFreeExit(
                    level, cart, brokenPos, clearPos, rawPos, exitDir, exitUp, Vec3.ZERO
            );
            state.ignoreBlock(brokenPos, 5);
            if (!isFullEngineEnabled(clientSide)) {
                applyExitOriginAndSweep(cart, resolved, rawPos, exitUp, exitVel);
                state.resetToVanilla();
                if (!clientSide) {
                    sendVanillaReset(cart, state);
                }
                return;
            }
            state.transitionToAirborne(exitVel, exitUp);
            MinecartEngineState.lockRendererYaw(cart);
            Vec3 postVel = applyExitOriginAndSweep(cart, resolved, rawPos, exitUp, exitVel);
            if (cart.onGround() && postVel.y <= 0.01D) {
                Vec3 landVel = new Vec3(postVel.x, 0.0D, postVel.z);
                state.transitionToGround(landVel, true);
                cart.setDeltaMovement(landVel);
            }
            if (!clientSide) {
                syncToTracking(cart, state, false, exitUp);
            }
            return;
        }

        boolean momentumEnabled = isFullEngineEnabled(clientSide);
        double distance = state.distance();
        double arcLength = seg.arcLength();
        double clampedStartDist = Mth.clamp(distance, 0.0D, arcLength);
        SplineCurve.Frame startFrame = seg.evaluateAtDistance(clampedStartDist);

        // Execute queued horse-style charged jump when ON_TRACK.
        float pendingJump = state.consumePendingJump();
        if (pendingJump > 0.0F && momentumEnabled && state.jumpCooldownTicks() <= 0
                && cart.getFirstPassenger() instanceof Player) {
            double vJump = MinecartMomentumPhysics.computeMinecartJumpVelocity(pendingJump);
            if (vJump > 0.0D) {
                executeTrackJump(level, cart, state, seg, clampedStartDist, arcLength, startFrame, vJump, clientSide);
                return;
            }
        }

        double speed = state.trackSpeed();
        if (!momentumEnabled || Math.abs(speed) < 0.05D) {
            double slopeGravity = cart.isInWater()
                    ? MinecartMomentumPhysics.WATER_SLOPE_GRAVITY
                    : MinecartMomentumPhysics.SLOPE_GRAVITY;
            speed -= startFrame.forward().y * slopeGravity;
        }

        double preControlSpeed = speed;
        RiderControlResult riderControl = applyRiderControl(cart, startFrame.forward(), speed);
        double pushed = riderControl.speed();
        boolean riderPushing = riderControl.forwardPushing();
        pushed = applyFurnacePropulsion(cart, startFrame.forward(), pushed);

        Set<BlockPos> triggeredBlocks = clientSide ? null : new HashSet<>(4);
        double postRailEffectSpeed = applySegmentRailEffects(
                level, seg, clampedStartDist, pushed, cart, state, riderPushing, clientSide, triggeredBlocks
        );
        boolean railBraked = Math.abs(pushed) - Math.abs(postRailEffectSpeed)
                >= MinecartMomentumPhysics.BRAKE_SPARK_MIN_DECEL;
        speed = applyDragAndClamp(cart, state, postRailEffectSpeed);

        double totalStep = speed + (clientSide ? state.consumeClientDistanceCorrection(speed) : 0.0D);
        double absTotalStep = Math.abs(totalStep);
        double initialMoveSign = totalStep >= 0.0D ? 1.0D : -1.0D;

        boolean needNearbyCarts = absTotalStep > 1.0E-6D
                || (!clientSide && ((cart.tickCount + cart.getId()) & 3) == 0);
        List<AbstractMinecart> nearbyCarts = needNearbyCarts
                ? level.getEntitiesOfClass(
                        AbstractMinecart.class,
                        cart.getBoundingBox().inflate(absTotalStep + 1.75D),
                        other -> other != cart && other.isAlive() && !cart.isPassengerOfSameVehicle(other)
                )
                : List.of();

        List<LivingEntity> impactCandidates = (!clientSide && absTotalStep > MinecartMomentumPhysics.IMPACT_MIN_SPEED)
                ? queryFrontImpactCandidates(level, cart, absTotalStep)
                : List.of();
        List<ImpactSweepSpan> impactSpans = impactCandidates.isEmpty() ? null : new ArrayList<>(4);
        Set<Integer> struckEntityIds = impactCandidates.isEmpty() ? null : new HashSet<>(4);

        TrackStepCursor cursor = new TrackStepCursor(seg, clampedStartDist, speed, initialMoveSign);
        boolean collidedWithCart = false;
        boolean impactedEntity = false;
        double maxSpeed = maxSpeedFor(cart);

        if (nearbyCarts.isEmpty()) {
            // Fast path: no other minecarts within swept travel radius this tick.
            commitTrackDelta(
                    level, cart, state, cursor, totalStep, momentumEnabled, riderPushing, clientSide, triggeredBlocks,
                    impactSpans, impactCandidates, struckEntityIds
            );
            if (cursor.exitedTrack) {
                return;
            }
        } else if (absTotalStep > 1.0E-6D) {
            // Swept sub-stepped advancement prevents high-speed carts from clipping or tunneling through other carts.
            double remaining = absTotalStep;
            SplineCurve.Frame curFrame = startFrame;
            while (remaining > 1.0E-6D) {
                double stepMag = Math.min(MinecartMomentumPhysics.CART_TRACK_SUBSTEP_MAX, remaining);
                TrackAdvanceProbe probe = probeTrackStep(
                        level, cart, state, cursor.seg, cursor.dist, cursor.moveSign, stepMag, Math.abs(cursor.speed)
                );
                if (probe != null) {
                    Vec3 curCenter = cartBodyCenter(curFrame.position(), curFrame.up(), true);
                    Vec3 candCenter = cartBodyCenter(probe.frame().position(), probe.frame().up(), true);
                    Vec3 candTravelDir = probe.frame().forward().scale(probe.moveSign());
                    AbstractMinecart hitCart = findBlockingCart(
                            level, cart, curCenter, candCenter, candTravelDir, nearbyCarts, clientSide, cascadeDepth
                    );
                    if (hitCart != null) {
                        // One midpoint refinement step lets bumpers kiss cleanly without penetrating.
                        if (stepMag > 0.06D) {
                            double halfMag = stepMag * 0.5D;
                            TrackAdvanceProbe halfProbe = probeTrackStep(
                                    level, cart, state, cursor.seg, cursor.dist, cursor.moveSign, halfMag, Math.abs(cursor.speed)
                            );
                            if (halfProbe != null) {
                                Vec3 halfCenter = cartBodyCenter(halfProbe.frame().position(), halfProbe.frame().up(), true);
                                Vec3 halfDir = halfProbe.frame().forward().scale(halfProbe.moveSign());
                                if (findBlockingCart(level, cart, curCenter, halfCenter, halfDir, nearbyCarts, clientSide, cascadeDepth) == null) {
                                    commitTrackDelta(
                                            level, cart, state, cursor, cursor.moveSign * halfMag,
                                            momentumEnabled, riderPushing, clientSide, triggeredBlocks,
                                            impactSpans, impactCandidates, struckEntityIds
                                    );
                                    if (cursor.exitedTrack) {
                                        return;
                                    }
                                    curFrame = cursor.seg.evaluateAtDistance(cursor.dist);
                                }
                            }
                        }

                        // Apply gravitational energy gained up to the impact point before resolving impulse.
                        cursor.speed = applyTrackElevationDelta(
                                cursor.speed, startFrame.position().y - curFrame.position().y,
                                maxSpeed, momentumEnabled, cart.isInWater()
                        );
                        cursor.speed = resolveOnTrackCartImpact(
                                cart, state, curFrame, cursor.moveSign, cursor.speed, hitCart, maxSpeed, clientSide
                        );
                        collidedWithCart = true;
                        break;
                    }
                }

                commitTrackDelta(
                        level, cart, state, cursor, cursor.moveSign * stepMag,
                        momentumEnabled, riderPushing, clientSide, triggeredBlocks,
                        impactSpans, impactCandidates, struckEntityIds
                );
                if (cursor.exitedTrack) {
                    return;
                }
                curFrame = cursor.seg.evaluateAtDistance(cursor.dist);
                remaining -= stepMag;
                if (cursor.hitBumper) {
                    break;
                }
            }
        }

        seg = cursor.seg;
        double clampedNextDist = Mth.clamp(cursor.dist, 0.0D, seg.arcLength());
        SplineCurve.Frame finalFrame = seg.evaluateAtDistance(clampedNextDist);
        speed = cursor.speed;

        if (!collidedWithCart) {
            speed = applyTrackElevationDelta(
                    speed, startFrame.position().y - finalFrame.position().y,
                    maxSpeed, momentumEnabled, cart.isInWater()
            );
        }
        speed = Mth.clamp(speed, -maxSpeed, maxSpeed);

        if (!clientSide && impactSpans != null && !impactSpans.isEmpty()) {
            int impactHits = applyFrontImpactSpans(level, cart, impactSpans, impactCandidates, struckEntityIds);
            if (impactHits > 0) {
                speed = MinecartMomentumPhysics.applyFrontImpactCartSlowdown(
                        speed, impactHits, MinecartMomentumPhysics.isActivelyFueledFurnace(cart)
                );
                impactedEntity = true;
            }
        }

        // Gently separate two stationary carts stacked/overlapping on the same track.
        if (!collidedWithCart && !clientSide && !nearbyCarts.isEmpty() && Math.abs(speed) <= 0.02D) {
            double sepSpeed = separateOverlappingStationaryTrackCarts(cart, state, finalFrame, speed, nearbyCarts, maxSpeed);
            if (sepSpeed != speed) {
                speed = sepSpeed;
                collidedWithCart = true;
            }
        }

        // Inverted ceiling / sideways wall stall detachment.
        if (momentumEnabled && seg.isSplineType()) {
            MinecartMomentumPhysics.DetachDecision detach = MinecartMomentumPhysics.evaluateSplineDetachment(
                    finalFrame.up(), finalFrame.forward(), speed, state.stallTicks()
            );
            state.setStallTicks(detach.nextStallTicks());
            if (detach.shouldDetach()) {
                Vec3 clearDetachPos = computeClearExitPosition(level, cart, finalFrame.position(), finalFrame.up());
                Vec3 detachDir = finalFrame.forward().scale(speed >= 0.0D ? 1.0D : -1.0D);
                Vec3 detachVel = finalFrame.forward().scale(speed).add(finalFrame.up().scale(0.06D));
                BlockPos nearAnchor = clampedNextDist <= seg.arcLength() * 0.5D ? seg.startPos() : seg.endPos();
                state.ignoreBlock(seg.startPos(), 8);
                state.ignoreBlock(seg.endPos(), 8);
                enterAirborneFromTrackExit(
                        level, cart, state, nearAnchor, clearDetachPos, finalFrame.position(),
                        detachDir, detachVel, finalFrame.up(), 0.0D, clientSide
                );
                return;
            }
        } else {
            state.setStallTicks(0);
        }

        state.updateTrackProgress(clampedNextDist, speed, finalFrame, cursor.crossedSeam);
        if (cart instanceof FurnaceCartAccess furnace && furnace.encantation$hasFuel() && Math.abs(speed) > 0.005D) {
            Vec3 travelDir = finalFrame.forward().scale(Math.signum(speed));
            if (travelDir.lengthSqr() > 0.04D) {
                furnace.encantation$setPushDir(travelDir.x, travelDir.y, travelDir.z);
            }
        }

        applyTrackCartPose(cart, finalFrame, speed);

        boolean brakingThisTick = (riderControl.handbraking() || railBraked || cursor.railBraked)
                && Math.abs(preControlSpeed) >= MinecartMomentumPhysics.BRAKE_SPARK_MIN_SPEED;

        if (clientSide) {
            if (brakingThisTick || state.isActivelyBraking()) {
                CavernsAndChasmsCompat.emitBrakingSparks(
                        level, finalFrame, preControlSpeed, speed, state.isActivelyBraking()
                );
            }
            if (seg.kind() == TrackSegment.Kind.VANILLA_RAIL
                    && MinecartMomentumPhysics.isCurvedVanillaRail(seg.vanillaShape())) {
                CavernsAndChasmsCompat.emitSharpTurnSparks(
                        level, finalFrame, seg.vanillaShape(), speed, false
                );
            }
        } else {
            boolean brakingChanged = state.isActivelyBraking() != brakingThisTick;
            state.setActivelyBraking(brakingThisTick);
            handleOnTrackEntityCollisions(level, cart, finalFrame.forward(), speed, struckEntityIds);
            if (collidedWithCart
                    || impactedEntity
                    || cursor.segmentChanged
                    || brakingChanged
                    || (Math.abs(speed) > 1.0E-5D && state.shouldSyncThisTick())) {
                syncToTracking(cart, state, false, null);
            }
        }
    }

    private static void executeTrackJump(
            Level level,
            AbstractMinecart cart,
            MinecartEngineState state,
            TrackSegment seg,
            double clampedStartDist,
            double arcLength,
            SplineCurve.Frame startFrame,
            double vJump,
            boolean clientSide
    ) {
        state.setJumpCooldownTicks(MinecartMomentumPhysics.MINECART_JUMP_COOLDOWN_TICKS);
        state.ignoreBlock(seg.startPos(), MinecartMomentumPhysics.JUMP_DEPART_COOLDOWN_TICKS);
        if (!seg.endPos().equals(seg.startPos())) {
            state.ignoreBlock(seg.endPos(), MinecartMomentumPhysics.JUMP_DEPART_COOLDOWN_TICKS);
        }

        Vec3 jumpUp = startFrame.up().lengthSqr() > 1.0E-6D
                ? startFrame.up().normalize()
                : new Vec3(0.0D, 1.0D, 0.0D);
        double curSpeed = state.trackSpeed();
        Vec3 launchDir = Math.abs(curSpeed) > 1.0E-4D
                ? startFrame.forward().scale(Math.signum(curSpeed))
                : startFrame.forward();
        Vec3 launchVel = startFrame.forward().scale(curSpeed).add(jumpUp.scale(vJump));
        double safeMax = maxSpeedFor(cart);
        double launchMag = launchVel.length();
        if (launchMag > safeMax && launchMag > 1.0E-6D) {
            launchVel = launchVel.scale(safeMax / launchMag);
        }

        BlockPos nearBlock = clampedStartDist <= arcLength * 0.5D ? seg.startPos() : seg.endPos();
        Vec3 clearJumpPos = computeClearExitPosition(level, cart, startFrame.position(), jumpUp);
        enterAirborneFromTrackExit(
                level, cart, state, nearBlock, clearJumpPos, startFrame.position(),
                launchDir, launchVel, jumpUp, 0.0D, clientSide, false
        );
        if (state.isAirborne()) {
            stepAirborne(cart, state, clientSide);
            if (!clientSide && state.isAirborne()) {
                syncToTracking(cart, state, false, jumpUp);
            }
        }
    }

    private static double applyTrackElevationDelta(
            double speed, double deltaYDown, double maxSpeed, boolean momentumEnabled, boolean inWater
    ) {
        if (Math.abs(speed) <= 1.0E-6D) {
            return speed;
        }
        double next = momentumEnabled
                ? MinecartMomentumPhysics.applyElevationEnergy(speed, deltaYDown, maxSpeed, inWater)
                : speed + deltaYDown * MinecartMomentumPhysics.ELEVATION_ENERGY_FACTOR * Math.signum(speed);
        return Mth.clamp(next, -maxSpeed, maxSpeed);
    }

    /**
     * Read-only probe advancing {@code stepMag} along {@code seg} without mutating {@code state},
     * returning {@code null} when the probe exits the track, derails, or hits an end-of-track boundary.
     */
    @Nullable
    private static TrackAdvanceProbe probeTrackStep(
            Level level,
            AbstractMinecart cart,
            MinecartEngineState state,
            TrackSegment seg,
            double dist,
            double moveSign,
            double stepMag,
            double speedMag
    ) {
        TrackSegment curSeg = seg;
        double curArcLen = curSeg.arcLength();
        double curMoveSign = moveSign;
        double candDist = dist + curMoveSign * stepMag;
        boolean crossed = false;

        for (int hops = 0; hops < 3; hops++) {
            boolean exitedForward = candDist > curArcLen;
            boolean exitedBackward = candDist < 0.0D;
            if (!exitedForward && !exitedBackward) {
                return new TrackAdvanceProbe(
                        curSeg, candDist, curMoveSign, curSeg.evaluateAtDistance(candDist), crossed
                );
            }
            double overflow = exitedForward ? (candDist - curArcLen) : (-candDist);
            SplineCurve.Frame exitFrame = curSeg.evaluateAtDistance(exitedForward ? curArcLen : 0.0D);
            Vec3 exitDir = exitedForward ? exitFrame.forward() : exitFrame.forward().scale(-1.0D);
            TrackSegment.NextSegment nextResult = TrackSegment.findNext(
                    level, curSeg, exitedForward, exitFrame.position(), exitDir, exitFrame.up(),
                    speedMag, getRiderSteerDirection(cart), cart, state
            );
            if (nextResult == null || nextResult.derailedCorner() || nextResult.segment() == null) {
                return null;
            }
            TrackSegment nextSeg = nextResult.segment();
            boolean forwardAlongNext = resolveEntryForward(nextSeg, exitFrame.position(), exitDir);
            curSeg = nextSeg;
            curArcLen = curSeg.arcLength();
            curMoveSign = forwardAlongNext ? 1.0D : -1.0D;
            candDist = forwardAlongNext ? overflow : (curArcLen - overflow);
            crossed = true;
        }
        double clamped = Mth.clamp(candDist, 0.0D, curArcLen);
        return new TrackAdvanceProbe(curSeg, clamped, curMoveSign, curSeg.evaluateAtDistance(clamped), crossed);
    }

    /**
     * Commits a signed displacement {@code signedDelta} along {@code cursor.seg}, traversing
     * connected seams, applying pass-through rail effects, and handling corner derailments,
     * bumper blocks, and end-of-track exits.
     */
    private static void commitTrackDelta(
            Level level,
            AbstractMinecart cart,
            MinecartEngineState state,
            TrackStepCursor cursor,
            double signedDelta,
            boolean momentumEnabled,
            boolean riderPushing,
            boolean clientSide,
            @Nullable Set<BlockPos> triggeredBlocks,
            @Nullable List<ImpactSweepSpan> impactSpans,
            List<LivingEntity> impactCandidates,
            @Nullable Set<Integer> struckEntityIds
    ) {
        double segStartDist = cursor.dist;
        double nextDistance = cursor.dist + signedDelta;
        int maxHops = Math.max(4, Math.min(20, (int) Math.ceil(Math.abs(signedDelta) * 3.0D) + 3));

        for (int hops = 0; hops < maxHops; hops++) {
            boolean exitedForward = nextDistance > cursor.arcLength;
            boolean exitedBackward = nextDistance < 0.0D;
            if (!exitedForward && !exitedBackward) {
                double preBumperSpeedMag = Math.abs(cursor.speed);
                nextDistance = tryClampPreBoundaryBumper(level, cart, state, cursor, nextDistance, signedDelta);
                recordTrackImpactSpans(
                        cursor.seg, segStartDist, nextDistance, cursor.moveSign, preBumperSpeedMag, impactSpans
                );
                break;
            }

            double exitDist = exitedForward ? cursor.arcLength : 0.0D;
            double overflow = exitedForward ? (nextDistance - cursor.arcLength) : (-nextDistance);
            SplineCurve.Frame exitFrame = cursor.seg.evaluateAtDistance(exitDist);
            Vec3 exitDir = exitedForward ? exitFrame.forward() : exitFrame.forward().scale(-1.0D);
            double exitSpeedMag = Math.abs(cursor.speed);
            BlockPos arrivalPos = exitedForward ? cursor.seg.endPos() : cursor.seg.startPos();

            Vec3 steerHint = getRiderSteerDirection(cart);
            TrackSegment.NextSegment nextResult = TrackSegment.findNext(
                    level, cursor.seg, exitedForward, exitFrame.position(), exitDir, exitFrame.up(),
                    exitSpeedMag, steerHint, cart, state
            );

            // Sharp 90-degree vanilla corner derailment (> 8.5 b/s).
            if (nextResult != null && nextResult.derailedCorner()) {
                recordTrackImpactSpans(
                        cursor.seg, segStartDist, exitDist, cursor.moveSign, exitSpeedMag, impactSpans
                );
                double retention = flushTrackExitFrontImpacts(
                        level, cart, impactSpans, impactCandidates, struckEntityIds
                );
                BlockPos cornerPos = nextResult.derailedCornerPos();
                if (clientSide && cornerPos != null && level.isLoaded(cornerPos)) {
                    BlockState cornerState = level.getBlockState(cornerPos);
                    if (cornerState.getBlock() instanceof BaseRailBlock cornerRail) {
                        RailShape cornerShape = cornerRail.getRailDirection(cornerState, level, cornerPos, cart);
                        CavernsAndChasmsCompat.emitSharpTurnSparks(
                                level, exitFrame, cornerShape, cursor.speed, true
                        );
                    }
                }
                state.ignoreBlock(cornerPos, MinecartMomentumPhysics.DERAIL_COOLDOWN_TICKS);
                state.ignoreBlock(arrivalPos, MinecartMomentumPhysics.DERAIL_COOLDOWN_TICKS);
                Vec3 derailVel = exitDir.scale(exitSpeedMag * retention)
                        .add(0.0D, MinecartMomentumPhysics.DERAIL_LIP_HOP_Y, 0.0D);
                Vec3 derailPos = computeClearExitPosition(
                        level, cart,
                        exitFrame.position().add(0.0D, MinecartMomentumPhysics.DERAIL_LIP_HOP_Y, 0.0D),
                        exitFrame.up()
                );
                enterAirborneFromTrackExit(
                        level, cart, state, arrivalPos, derailPos, exitFrame.position(),
                        exitDir, derailVel, exitFrame.up(), overflow * retention, clientSide
                );
                cursor.exitedTrack = true;
                return;
            }

            // Seamless seam traversal into the next connected rail/anchor/spline.
            if (nextResult != null && nextResult.segment() != null) {
                recordTrackImpactSpans(
                        cursor.seg, segStartDist, exitDist, cursor.moveSign, exitSpeedMag, impactSpans
                );
                TrackSegment nextSeg = nextResult.segment();

                // In spline-only fallback mode, hand control cleanly back to vanilla when leaving splines.
                if (!momentumEnabled && !nextSeg.isSplineType()) {
                    double retention = flushTrackExitFrontImpacts(
                            level, cart, impactSpans, impactCandidates, struckEntityIds
                    );
                    Vec3 exitVel = exitDir.scale(exitSpeedMag * retention);
                    Vec3 clearSeamPos = computeClearExitPosition(level, cart, exitFrame.position(), exitFrame.up());
                    ResolvedTrackExit resolved = resolveCollisionFreeExit(
                            level, cart, arrivalPos, clearSeamPos, exitFrame.position(),
                            exitDir, exitFrame.up(), exitDir.scale(overflow * retention)
                    );
                    applyExitOriginAndSweep(cart, resolved, exitFrame.position(), exitFrame.up(), exitVel);
                    state.ignoreBlock(arrivalPos, 5);
                    state.resetToVanilla();
                    if (!clientSide) {
                        sendVanillaReset(cart, state);
                    }
                    cursor.exitedTrack = true;
                    return;
                }

                if (clientSide && hops > 0
                        && cursor.seg.kind() == TrackSegment.Kind.VANILLA_RAIL
                        && MinecartMomentumPhysics.isCurvedVanillaRail(cursor.seg.vanillaShape())) {
                    SplineCurve.Frame midCurved = cursor.seg.evaluateAtDistance(cursor.arcLength * 0.5D);
                    CavernsAndChasmsCompat.emitSharpTurnSparks(
                            level, midCurved, cursor.seg.vanillaShape(), cursor.speed, false
                    );
                }

                double prevArcLen = cursor.arcLength;
                boolean visualMatchesTravel = (exitedForward != state.isVisualForwardFlipped());
                boolean forwardAlongNext = resolveEntryForward(nextSeg, exitFrame.position(), exitDir);
                boolean nextFlip = (forwardAlongNext != visualMatchesTravel);
                cursor.seg = nextSeg;
                cursor.arcLength = nextSeg.arcLength();
                cursor.speed = forwardAlongNext ? exitSpeedMag : -exitSpeedMag;
                cursor.moveSign = forwardAlongNext ? 1.0D : -1.0D;
                segStartDist = forwardAlongNext ? 0.0D : cursor.arcLength;
                nextDistance = forwardAlongNext ? overflow : (cursor.arcLength - overflow);
                double clampedNext = Mth.clamp(nextDistance, 0.0D, cursor.arcLength);

                if (clientSide) {
                    state.switchPredictedSegment(cursor.seg, nextFlip, prevArcLen, exitedForward, forwardAlongNext);
                } else {
                    state.switchServerSegment(cursor.seg, nextFlip);
                    cursor.segmentChanged = true;
                }

                // Trigger pass-through effects on newly crossed segments during high-speed multi-hop ticks.
                double prePassSpeed = cursor.speed;
                if (!clientSide) {
                    cursor.speed = applyPassThroughEffects(
                            level, cursor.seg, clampedNext, cursor.speed, cart, state, riderPushing, triggeredBlocks
                    );
                    cursor.speed = Mth.clamp(cursor.speed, -maxSpeedFor(cart), maxSpeedFor(cart));
                } else {
                    cursor.speed = applyClientPassThroughBraking(
                            level, cursor.seg, cursor.speed, cart, state, riderPushing
                    );
                }
                if (Math.abs(prePassSpeed) - Math.abs(cursor.speed) >= MinecartMomentumPhysics.BRAKE_SPARK_MIN_DECEL) {
                    cursor.railBraked = true;
                }

                cursor.crossedSeam = true;
                continue;
            }

            // If the seam borders an unloaded chunk, hold at the loaded endpoint rather than derailing.
            BlockPos probeAhead = BlockPos.containing(exitFrame.position().add(exitDir.scale(0.6D)));
            if ((arrivalPos != null && !level.isLoaded(arrivalPos)) || !level.isLoaded(probeAhead)) {
                nextDistance = exitDist;
                recordTrackImpactSpans(
                        cursor.seg, segStartDist, nextDistance, cursor.moveSign, exitSpeedMag, impactSpans
                );
                break;
            }

            // No connected next segment: check solid bumper block directly ahead of flat or descending upright rail.
            if (isBlockedByBumper(level, cart, arrivalPos, exitFrame, exitDir)) {
                nextDistance = computeSegmentBumperStopDistance(
                        cart, cursor.seg, exitedForward, arrivalPos, exitFrame, exitDir
                );
                recordTrackImpactSpans(
                        cursor.seg, segStartDist, nextDistance, cursor.moveSign, exitSpeedMag, impactSpans
                );
                cursor.speed = 0.0D;
                cursor.hitBumper = true;
                break;
            }

            // End-of-track exit into AIRBORNE or GROUND.
            recordTrackImpactSpans(
                    cursor.seg, segStartDist, exitDist, cursor.moveSign, exitSpeedMag, impactSpans
            );
            double retention = flushTrackExitFrontImpacts(
                    level, cart, impactSpans, impactCandidates, struckEntityIds
            );
            Vec3 exitVel = exitDir.scale(exitSpeedMag * retention);
            Vec3 clearExitPos = computeClearExitPosition(level, cart, exitFrame.position(), exitFrame.up());

            if (!momentumEnabled) {
                ResolvedTrackExit resolved = resolveCollisionFreeExit(
                        level, cart, arrivalPos, clearExitPos, exitFrame.position(),
                        exitDir, exitFrame.up(), exitDir.scale(overflow * retention)
                );
                applyExitOriginAndSweep(cart, resolved, exitFrame.position(), exitFrame.up(), exitVel);
                state.ignoreBlock(arrivalPos, 5);
                state.resetToVanilla();
                if (!clientSide) {
                    sendVanillaReset(cart, state);
                }
                cursor.exitedTrack = true;
                return;
            }

            boolean flatSlowGroundExit = exitFrame.up().y > 0.85D
                    && Math.abs(exitDir.y) < 0.15D
                    && exitSpeedMag * retention < 0.15D
                    && hasSolidGroundDirectlyBelow(level, cart, clearExitPos);

            int exitCooldown = cursor.seg.isSplineType() ? 5 : MinecartMomentumPhysics.RAMP_LAUNCH_COOLDOWN_TICKS;
            if (flatSlowGroundExit) {
                ResolvedTrackExit resolved = resolveCollisionFreeExit(
                        level, cart, arrivalPos, clearExitPos, exitFrame.position(),
                        exitDir, exitFrame.up(), exitDir.scale(overflow * retention)
                );
                if (cursor.seg.isSplineType()) {
                    state.ignoreBlock(arrivalPos, 5);
                }
                state.transitionToGround(exitVel, true);
                MinecartEngineState.lockRendererYaw(cart);
                applyExitOriginAndSweep(cart, resolved, exitFrame.position(), exitFrame.up(), exitVel);
                if (!clientSide) {
                    syncToTracking(cart, state, false, null);
                }
                cursor.exitedTrack = true;
                return;
            }

            state.ignoreBlock(arrivalPos, exitCooldown);
            enterAirborneFromTrackExit(
                    level, cart, state, arrivalPos, clearExitPos, exitFrame.position(),
                    exitDir, exitVel, exitFrame.up(), overflow * retention, clientSide
            );
            cursor.exitedTrack = true;
            return;
        }

        cursor.dist = Mth.clamp(nextDistance, 0.0D, cursor.arcLength);
    }

    private static void enterAirborneFromTrackExit(
            Level level,
            AbstractMinecart cart,
            MinecartEngineState state,
            @Nullable BlockPos arrivalPos,
            Vec3 clearExitPos,
            Vec3 rawTrackPos,
            Vec3 exitDir,
            Vec3 exitVel,
            Vec3 exitUp,
            double overflowDist,
            boolean clientSide
    ) {
        enterAirborneFromTrackExit(
                level, cart, state, arrivalPos, clearExitPos, rawTrackPos,
                exitDir, exitVel, exitUp, overflowDist, clientSide, true
        );
    }

    private static void enterAirborneFromTrackExit(
            Level level,
            AbstractMinecart cart,
            MinecartEngineState state,
            @Nullable BlockPos arrivalPos,
            Vec3 clearExitPos,
            Vec3 rawTrackPos,
            Vec3 exitDir,
            Vec3 exitVel,
            Vec3 exitUp,
            double overflowDist,
            boolean clientSide,
            boolean syncAfterExit
    ) {
        double speedMag = exitVel.length();
        Vec3 overflowDisp = Vec3.ZERO;
        if (overflowDist > 1.0E-4D && speedMag > 1.0E-5D) {
            double cappedOverflow = Math.min(overflowDist, maxSpeedFor(cart));
            overflowDisp = exitVel.scale(cappedOverflow / speedMag);
        }

        ResolvedTrackExit resolved = resolveCollisionFreeExit(
                level, cart, arrivalPos, clearExitPos, rawTrackPos, exitDir, exitUp, overflowDisp
        );

        state.transitionToAirborne(exitVel, exitUp);
        MinecartEngineState.lockRendererYaw(cart);
        Vec3 postVel = applyExitOriginAndSweep(cart, resolved, rawTrackPos, exitUp, exitVel);

        // If a downward plunge impacted solid ground during the exit sweep, settle immediately onto GROUND.
        if (cart.onGround() && postVel.y <= 0.01D) {
            Vec3 landVel = new Vec3(postVel.x, 0.0D, postVel.z);
            state.transitionToGround(landVel, true);
            cart.setDeltaMovement(landVel);
            if (!clientSide && syncAfterExit) {
                syncToTracking(cart, state, true, null);
            }
            return;
        }

        if (!clientSide && syncAfterExit) {
            syncToTracking(cart, state, false, exitUp);
        }
    }

    private static void stepAirborne(AbstractMinecart cart, MinecartEngineState state, boolean clientSide) {
        Level level = cart.level();
        MinecartEngineState.lockRendererYaw(cart);

        Vec3 vel = cart.getDeltaMovement();
        if (!cart.isNoGravity()) {
            vel = vel.add(0.0D, -cart.getGravity(), 0.0D);
        }

        double safeMax = maxSpeedFor(cart);
        double speedMag = vel.length();
        if (speedMag > safeMax) {
            vel = vel.scale(safeMax / speedMag);
            speedMag = safeMax;
        }

        Vec3 posCorr = clientSide ? state.consumeClientPosCorrection(speedMag) : Vec3.ZERO;
        Vec3 totalDisp = vel.add(posCorr);
        double dispLen = totalDisp.length();
        List<AbstractMinecart> nearbyCarts = level.getEntitiesOfClass(
                AbstractMinecart.class,
                cart.getBoundingBox().inflate(dispLen + 1.5D),
                other -> other != cart && other.isAlive() && !cart.isPassengerOfSameVehicle(other)
        );
        List<LivingEntity> impactCandidates = (!clientSide && speedMag > MinecartMomentumPhysics.IMPACT_MIN_SPEED)
                ? queryFrontImpactCandidates(level, cart, dispLen)
                : List.of();
        Set<Integer> struckEntityIds = impactCandidates.isEmpty() ? null : new HashSet<>(4);
        int substeps = Mth.clamp(
                (int) Math.ceil(dispLen / MinecartMomentumPhysics.SUBSTEP_MAX_DIST),
                1,
                MinecartMomentumPhysics.MAX_AIR_SUBSTEPS
        );
        Vec3 stepDisp = totalDisp.scale(1.0D / substeps);
        double vx = vel.x;
        double vy = vel.y;
        double vz = vel.z;
        boolean collidedWithCart = false;
        boolean impactedEntity = false;

        for (int s = 0; s < substeps; s++) {
            Vec3 before = cart.position();
            Vec3 stepVel = new Vec3(vx, vy, vz);
            cart.move(MoverType.SELF, stepDisp);
            Vec3 after = cart.position();
            Vec3 actual = after.subtract(before);

            Vec3 clampedVel = MinecartMomentumPhysics.clampBlockedVelocityAxes(
                    stepDisp, actual, stepVel
            );
            vx = clampedVel.x;
            vy = clampedVel.y;
            vz = clampedVel.z;
            stepDisp = MinecartMomentumPhysics.clampBlockedVelocityAxes(stepDisp, actual, stepDisp);

            if (!impactCandidates.isEmpty()) {
                double stepSpeed = stepVel.length();
                if (stepSpeed > MinecartMomentumPhysics.IMPACT_MIN_SPEED) {
                    Vec3 prevCenter = cartBodyCenter(before, Vec3.ZERO, false);
                    Vec3 currCenter = cartBodyCenter(after, Vec3.ZERO, false);
                    int hits = applyFrontImpactSpan(
                            level, cart, prevCenter, currCenter, stepVel.scale(1.0D / stepSpeed), stepSpeed,
                            impactCandidates, struckEntityIds
                    );
                    if (hits > 0) {
                        double retention = MinecartMomentumPhysics.frontImpactSpeedRetention(
                                hits, MinecartMomentumPhysics.isActivelyFueledFurnace(cart)
                        );
                        vx *= retention;
                        vy *= retention;
                        vz *= retention;
                        stepDisp = stepDisp.scale(retention);
                        impactedEntity = true;
                    }
                }
            }

            Vec3 curVel = new Vec3(vx, vy, vz);
            if (!nearbyCarts.isEmpty()) {
                Vec3 postCartVel = resolveFreeStepCartCollision(cart, nearbyCarts, curVel, safeMax, clientSide);
                if (postCartVel != null) {
                    vx = postCartVel.x;
                    vy = postCartVel.y;
                    vz = postCartVel.z;
                    curVel = postCartVel;
                    stepDisp = curVel.scale(1.0D / substeps);
                    collidedWithCart = true;
                }
            }
            if (tryCaptureTrack(cart, state, curVel, true, clientSide)) {
                return;
            }

            if (cart.onGround()) {
                Vec3 landVel = new Vec3(vx, 0.0D, vz);
                state.transitionToGround(landVel, true);
                cart.setDeltaMovement(landVel);
                MinecartEngineState.lockRendererYaw(cart);
                if (!clientSide) {
                    syncToTracking(cart, state, true, null);
                }
                return;
            }
        }

        double airDrag = cart.isInWater()
                ? MinecartMomentumPhysics.WATER_AIR_DRAG
                : MinecartMomentumPhysics.AIR_DRAG;
        Vec3 nextVel = new Vec3(vx * airDrag, vy * airDrag, vz * airDrag);
        cart.setDeltaMovement(nextVel);
        state.updateFreeOrientation(nextVel, true);

        if (!clientSide) {
            handleFreeEntityCollisions(level, cart, struckEntityIds);
            if (collidedWithCart || impactedEntity || state.shouldSyncThisTick()) {
                syncToTracking(cart, state, false, null);
            }
        }
    }

    private static void stepGround(AbstractMinecart cart, MinecartEngineState state, boolean clientSide) {
        Level level = cart.level();
        MinecartEngineState.lockRendererYaw(cart);

        Vec3 vel = cart.getDeltaMovement();
        if (tryCaptureTrack(cart, state, vel, false, clientSide)) {
            return;
        }

        // Allow seated player to gently nudge a grounded cart or fueled furnace cart to creep onto rails.
        if (cart.getFirstPassenger() instanceof LivingEntity rider && Math.abs(rider.zza) > 0.01F) {
            Vec3 look = rider.getLookAngle();
            double hSq = look.x * look.x + look.z * look.z;
            if (hSq > 1.0E-4D) {
                double inv = 1.0D / Math.sqrt(hSq);
                double dx = look.x * inv * Math.signum(rider.zza);
                double dz = look.z * inv * Math.signum(rider.zza);
                double maxPush = MinecartMomentumPhysics.playerPushMaxSpeed(cart.isInWater());
                double proj = vel.x * dx + vel.z * dz;
                if (proj < maxPush) {
                    double add = Math.min(MinecartMomentumPhysics.RIDER_PUSH_ACCEL, maxPush - proj);
                    vel = vel.add(dx * add, 0.0D, dz * add);
                }
            }
        }

        if (!cart.isNoGravity()) {
            vel = vel.add(0.0D, -cart.getGravity(), 0.0D);
        }

        double safeMax = maxSpeedFor(cart);
        double speedMag = vel.length();
        if (speedMag > safeMax) {
            vel = vel.scale(safeMax / speedMag);
            speedMag = safeMax;
        }

        boolean wasMoving = vel.horizontalDistanceSqr() > 1.0E-6D || Math.abs(vel.y) > 0.05D;
        Vec3 posCorr = clientSide ? state.consumeClientPosCorrection(speedMag) : Vec3.ZERO;
        Vec3 totalDisp = vel.add(posCorr);
        double dispLen = totalDisp.length();
        boolean needNearbyCarts = dispLen > 1.0E-4D
                || (!clientSide && ((cart.tickCount + cart.getId()) & 3) == 0);
        List<AbstractMinecart> nearbyCarts = needNearbyCarts
                ? level.getEntitiesOfClass(
                        AbstractMinecart.class,
                        cart.getBoundingBox().inflate(dispLen + 1.5D),
                        other -> other != cart && other.isAlive() && !cart.isPassengerOfSameVehicle(other)
                )
                : List.of();
        List<LivingEntity> impactCandidates = (!clientSide && speedMag > MinecartMomentumPhysics.IMPACT_MIN_SPEED)
                ? queryFrontImpactCandidates(level, cart, dispLen)
                : List.of();
        Set<Integer> struckEntityIds = impactCandidates.isEmpty() ? null : new HashSet<>(4);
        boolean collidedWithCart = false;
        boolean impactedEntity = false;

        if (dispLen > 1.0E-4D) {
            int substeps = Mth.clamp(
                    (int) Math.ceil(dispLen / MinecartMomentumPhysics.SUBSTEP_MAX_DIST),
                    1,
                    MinecartMomentumPhysics.MAX_AIR_SUBSTEPS
            );
            Vec3 stepDisp = totalDisp.scale(1.0D / substeps);
            for (int s = 0; s < substeps; s++) {
                Vec3 before = cart.position();
                Vec3 stepVel = vel;
                cart.move(MoverType.SELF, stepDisp);
                Vec3 after = cart.position();
                Vec3 actual = after.subtract(before);
                vel = MinecartMomentumPhysics.clampBlockedVelocityAxes(stepDisp, actual, vel);
                stepDisp = MinecartMomentumPhysics.clampBlockedVelocityAxes(stepDisp, actual, stepDisp);
                if (!impactCandidates.isEmpty()) {
                    double stepSpeed = stepVel.length();
                    if (stepSpeed > MinecartMomentumPhysics.IMPACT_MIN_SPEED) {
                        Vec3 prevCenter = cartBodyCenter(before, Vec3.ZERO, false);
                        Vec3 currCenter = cartBodyCenter(after, Vec3.ZERO, false);
                        int hits = applyFrontImpactSpan(
                                level, cart, prevCenter, currCenter, stepVel.scale(1.0D / stepSpeed), stepSpeed,
                                impactCandidates, struckEntityIds
                        );
                        if (hits > 0) {
                            double retention = MinecartMomentumPhysics.frontImpactSpeedRetention(
                                    hits, MinecartMomentumPhysics.isActivelyFueledFurnace(cart)
                            );
                            vel = vel.scale(retention);
                            stepDisp = stepDisp.scale(retention);
                            impactedEntity = true;
                        }
                    }
                }
                if (!nearbyCarts.isEmpty()) {
                    Vec3 postCartVel = resolveFreeStepCartCollision(cart, nearbyCarts, vel, safeMax, clientSide);
                    if (postCartVel != null) {
                        vel = postCartVel;
                        stepDisp = vel.scale(1.0D / substeps);
                        collidedWithCart = true;
                    }
                }
                if (tryCaptureTrack(cart, state, vel, false, clientSide)) {
                    return;
                }
            }
        } else if (!nearbyCarts.isEmpty()) {
            Vec3 postCartVel = resolveFreeStepCartCollision(cart, nearbyCarts, vel, safeMax, clientSide);
            if (postCartVel != null) {
                vel = postCartVel;
                collidedWithCart = true;
            }
        }

        if (!cart.onGround() && !hasSolidGroundDirectlyBelow(level, cart, cart.position())) {
            state.transitionToAirborne(vel, null);
            cart.setDeltaMovement(vel);
            if (!clientSide) {
                syncToTracking(cart, state, false, null);
            }
            return;
        }

        double skidDrag = MinecartMomentumPhysics.computeGroundSkidDrag(level, cart, state.containerFillRatio());
        double nx = vel.x * skidDrag;
        double nz = vel.z * skidDrag;
        if (nx * nx + nz * nz < 1.0E-8D) {
            nx = 0.0D;
            nz = 0.0D;
        }
        Vec3 nextVel = new Vec3(nx, cart.onGround() ? 0.0D : vel.y, nz);
        cart.setDeltaMovement(nextVel);
        state.updateFreeOrientation(nextVel, false);

        if (!clientSide) {
            handleFreeEntityCollisions(level, cart, struckEntityIds);
            boolean isMovingNow = nextVel.horizontalDistanceSqr() > 1.0E-8D;
            if (collidedWithCart
                    || impactedEntity
                    || (isMovingNow && state.shouldSyncThisTick())
                    || (wasMoving && !isMovingNow)) {
                syncToTracking(cart, state, false, null);
            }
        }
    }

    /**
     * Attempts to crisply capture a vanilla rail, spline anchor, or mid-span spline curve from
     * {@code AIRBORNE} or {@code GROUND}, projecting full 3D velocity onto the track tangent.
     */
    private static boolean tryCaptureTrack(
            AbstractMinecart cart,
            MinecartEngineState state,
            Vec3 currentVel,
            boolean airborne,
            boolean clientSide
    ) {
        Level level = cart.level();
        Vec3 pos = cart.position();

        // 1. Height-gated vanilla rail capture.
        BlockPos railPos = MinecartMomentumPhysics.findVanillaRail(level, pos, airborne);
        if (railPos != null && !state.isBlockIgnored(railPos)) {
            TrackSegment seg = TrackSegment.resolve(level, TrackSegment.Kind.VANILLA_RAIL, railPos, railPos, cart);
            if (seg != null) {
                // Reject catching a flat rail when actively rising upward fast above it.
                if (!airborne || currentVel.y <= 0.15D || seg.vanillaShape().isAscending()) {
                    captureSegmentCrisply(cart, state, seg, pos, currentVel, airborne, clientSide);
                    return true;
                }
            }
        }

        // 2. Surface-normal-gated spline anchor capture.
        if (EncantationConfig.isSplineRailsEnabled(clientSide)) {
            BlockPos anchorPos = MinecartMomentumPhysics.findAnchor(level, pos, airborne ? currentVel : null);
            if (anchorPos != null && !state.isBlockIgnored(anchorPos)) {
                TrackSegment seg = TrackSegment.resolve(
                        level, TrackSegment.Kind.SINGLE_ANCHOR, anchorPos, anchorPos, cart
                );
                if (seg != null) {
                    captureSegmentCrisply(cart, state, seg, pos, currentVel, airborne, clientSide);
                    return true;
                }
            }

            // 3. Mid-span 3D spline curve capture via per-level spatial chunk index.
            if (airborne) {
                return tryCaptureMidSpanSpline(cart, state, pos, currentVel, clientSide);
            }
        }

        return false;
    }

    private static boolean tryCaptureMidSpanSpline(
            AbstractMinecart cart,
            MinecartEngineState state,
            Vec3 pos,
            Vec3 currentVel,
            boolean clientSide
    ) {
        Level level = cart.level();
        int chunkX = ((int) Math.floor(pos.x)) >> 4;
        int chunkZ = ((int) Math.floor(pos.z)) >> 4;
        double catchRadiusSq = MinecartMomentumPhysics.MID_SPAN_CATCH_RADIUS * MinecartMomentumPhysics.MID_SPAN_CATCH_RADIUS;

        double bestDistSq = catchRadiusSq;
        BlockPos bestStart = null;
        BlockPos bestEnd = null;
        SplineConnection bestConn = null;
        MinecartMomentumPhysics.CurveProjection bestProj = null;

        for (SplineRailAnchorBlockEntity anchorBe : SplineRailAnchorBlockEntity.getPrimaryAnchorsInChunk(level, chunkX, chunkZ)) {
            BlockPos startPos = anchorBe.getBlockPos();
            if (state.isBlockIgnored(startPos)) {
                continue;
            }
            for (SplineConnection conn : anchorBe.getConnections().values()) {
                if (!conn.isPrimary() || state.isBlockIgnored(conn.endPos())) {
                    continue;
                }
                if (!conn.boundingBox().inflate(MinecartMomentumPhysics.MID_SPAN_CATCH_RADIUS).contains(pos)) {
                    continue;
                }
                MinecartMomentumPhysics.CurveProjection proj =
                        MinecartMomentumPhysics.findClosestPointOnCurve(conn.curve(), pos);
                if (proj.distSq() >= bestDistSq) {
                    continue;
                }
                // Reject catching a curve we are actively flying away from along its surface normal.
                if (currentVel.dot(proj.frame().up()) > 0.20D) {
                    continue;
                }
                bestDistSq = proj.distSq();
                bestStart = startPos;
                bestEnd = conn.endPos();
                bestConn = conn;
                bestProj = proj;
            }
        }

        if (bestConn == null || bestProj == null || bestStart == null || bestEnd == null) {
            return false;
        }
        TrackSegment seg = TrackSegment.splineCurve(bestStart, bestEnd, bestConn.curve(), bestConn.isEdgeAnchored());
        double maxSpeed = maxSpeedFor(cart);
        double signedSpeed = Mth.clamp(currentVel.dot(bestProj.frame().forward()), -maxSpeed, maxSpeed);
        state.enterTrack(seg, bestProj.distance(), signedSpeed, bestProj.frame(), true);
        applyTrackCartPose(cart, bestProj.frame(), signedSpeed);
        if (clientSide) {
            if (state.tryMarkClientLandingSparks(level.getGameTime())) {
                CavernsAndChasmsCompat.emitLandingSparks(level, bestProj.frame(), currentVel, signedSpeed);
            }
        } else {
            syncToTracking(cart, state, true, null);
        }
        return true;
    }

    private static void captureSegmentCrisply(
            AbstractMinecart cart,
            MinecartEngineState state,
            TrackSegment seg,
            Vec3 pos,
            Vec3 currentVel,
            boolean airborne,
            boolean clientSide
    ) {
        double dist = seg.projectPositionToDistance(pos);
        SplineCurve.Frame frame = seg.evaluateAtDistance(dist);
        double maxSpeed = maxSpeedFor(cart);
        double signedSpeed = Mth.clamp(currentVel.dot(frame.forward()), -maxSpeed, maxSpeed);
        state.enterTrack(seg, dist, signedSpeed, frame, true);
        applyTrackCartPose(cart, frame, signedSpeed);
        if (clientSide) {
            if (airborne && state.tryMarkClientLandingSparks(cart.level().getGameTime())) {
                CavernsAndChasmsCompat.emitLandingSparks(cart.level(), frame, currentVel, signedSpeed);
            }
        } else {
            syncToTracking(cart, state, true, null);
        }
    }

    private record ResolvedTrackExit(Vec3 safeOrigin, Vec3 sweepDisp) {
    }

    private static AABB cartBoxAt(AbstractMinecart cart, Vec3 pos) {
        return cart.getBoundingBox().move(pos.x - cart.getX(), pos.y - cart.getY(), pos.z - cart.getZ());
    }

    /**
     * Converts a track-contact exit point into a collision-free upright entity origin, clearing
     * ceiling blocks ({@code -0.70} Y) and nudging gently away from tight overhangs/walls if needed.
     */
    public static Vec3 computeClearExitPosition(Level level, AbstractMinecart cart, Vec3 rawExitPos, Vec3 exitUp) {
        Vec3 candidate = MinecartMomentumPhysics.computeClearExitPositionMath(rawExitPos, exitUp);
        if (level.noCollision(cart, cartBoxAt(cart, candidate))) {
            return candidate;
        }
        Vec3 normUp = exitUp.lengthSqr() > 1.0E-6D ? exitUp.normalize() : new Vec3(0.0D, 1.0D, 0.0D);
        for (int step = 1; step <= 6; step++) {
            double nudge = step * 0.045D;
            Vec3 alongUp = candidate.add(normUp.scale(nudge));
            if (level.noCollision(cart, cartBoxAt(cart, alongUp))) {
                return alongUp;
            }
            Vec3 down = candidate.add(0.0D, -nudge, 0.0D);
            if (level.noCollision(cart, cartBoxAt(cart, down))) {
                return down;
            }
        }
        return candidate;
    }

    /**
     * Ensures a track exit never teleports {@code cart} directly into an adjacent solid block
     * (which would cause Minecraft's {@code VoxelShape} collision to ignore already-penetrated
     * voxels and let high-speed carts pass straight through blocks in front of the rail).
     * <ol>
     *   <li>If {@code idealExitPos} is already collision-free, sweeps only {@code overflowDisp}.</li>
     *   <li>Otherwise backs off along {@code -exitDir} (with binary refinement) to find the closest
     *       collision-free pre-impact origin and sweeps the backed-off vector plus {@code overflowDisp}.</li>
     *   <li>Falls back to the guaranteed collision-free {@code 1x1x1} interior of {@code arrivalPos}
     *       (or start-of-tick {@code cart.position()}) if surrounding step/side blocks pinch {@code -exitDir}.</li>
     * </ol>
     */
    private static ResolvedTrackExit resolveCollisionFreeExit(
            Level level,
            AbstractMinecart cart,
            @Nullable BlockPos arrivalPos,
            Vec3 idealExitPos,
            Vec3 rawTrackPos,
            Vec3 exitDir,
            Vec3 exitUp,
            Vec3 overflowDisp
    ) {
        if (level.noCollision(cart, cartBoxAt(cart, idealExitPos))) {
            return new ResolvedTrackExit(idealExitPos, overflowDisp);
        }

        if (exitDir.lengthSqr() > 1.0E-6D) {
            Vec3 normDir = exitDir.normalize();
            double stepSize = 0.08D;
            for (int i = 1; i <= 14; i++) {
                double hiDist = i * stepSize;
                Vec3 hiPos = computeClearExitPosition(level, cart, rawTrackPos.subtract(normDir.scale(hiDist)), exitUp);
                if (level.noCollision(cart, cartBoxAt(cart, hiPos))) {
                    double lo = (i - 1) * stepSize;
                    double hi = hiDist;
                    Vec3 bestPos = hiPos;
                    for (int b = 0; b < 4; b++) {
                        double mid = 0.5D * (lo + hi);
                        Vec3 midPos = computeClearExitPosition(
                                level, cart, rawTrackPos.subtract(normDir.scale(mid)), exitUp
                        );
                        if (level.noCollision(cart, cartBoxAt(cart, midPos))) {
                            hi = mid;
                            bestPos = midPos;
                        } else {
                            lo = mid;
                        }
                    }
                    return new ResolvedTrackExit(bestPos, idealExitPos.subtract(bestPos).add(overflowDisp));
                }
            }
        }

        if (arrivalPos != null && level.isLoaded(arrivalPos)) {
            Vec3 cellSafe = MinecartMomentumPhysics.computeSafeCellInteriorOrigin(
                    arrivalPos, exitUp, cart.getBbHeight()
            );
            if (level.noCollision(cart, cartBoxAt(cart, cellSafe))) {
                return new ResolvedTrackExit(cellSafe, idealExitPos.subtract(cellSafe).add(overflowDisp));
            }
        }

        if (level.noCollision(cart, cart.getBoundingBox())) {
            Vec3 startPos = cart.position();
            return new ResolvedTrackExit(startPos, idealExitPos.subtract(startPos).add(overflowDisp));
        }

        return new ResolvedTrackExit(idealExitPos, overflowDisp);
    }

    /**
     * Places {@code cart} at {@code resolved.safeOrigin()} while preserving seamless wheel-to-center
     * partial-tick interpolation ({@code xo/yo/zo}), then sub-steps {@code resolved.sweepDisp()} via
     * {@link AbstractMinecart#move} and zeroes any velocity axis blocked by solid geometry.
     */
    private static Vec3 applyExitOriginAndSweep(
            AbstractMinecart cart,
            ResolvedTrackExit resolved,
            Vec3 rawTrackPos,
            Vec3 exitUp,
            Vec3 initialVel
    ) {
        resetFallDistance(cart);
        Vec3 pivotShift = MinecartMomentumPhysics.computeClearExitPositionMath(rawTrackPos, exitUp)
                .subtract(rawTrackPos);
        cart.xo += pivotShift.x;
        cart.yo += pivotShift.y;
        cart.zo += pivotShift.z;
        cart.xOld += pivotShift.x;
        cart.yOld += pivotShift.y;
        cart.zOld += pivotShift.z;

        Vec3 safeOrigin = resolved.safeOrigin();
        cart.setPos(safeOrigin.x, safeOrigin.y, safeOrigin.z);

        Vec3 sweepDisp = resolved.sweepDisp();
        Vec3 curVel = initialVel;
        double dispLen = sweepDisp.length();
        if (dispLen > 1.0E-4D) {
            Level level = cart.level();
            List<LivingEntity> impactCandidates = (!level.isClientSide && curVel.length() > MinecartMomentumPhysics.IMPACT_MIN_SPEED)
                    ? queryFrontImpactCandidates(level, cart, dispLen)
                    : List.of();
            Set<Integer> struckEntityIds = impactCandidates.isEmpty() ? null : new HashSet<>(4);
            int substeps = Mth.clamp(
                    (int) Math.ceil(dispLen / MinecartMomentumPhysics.SUBSTEP_MAX_DIST),
                    1,
                    MinecartMomentumPhysics.MAX_AIR_SUBSTEPS * 2
            );
            Vec3 stepDisp = sweepDisp.scale(1.0D / substeps);
            for (int s = 0; s < substeps; s++) {
                if (stepDisp.lengthSqr() <= 1.0E-8D) {
                    break;
                }
                Vec3 before = cart.position();
                Vec3 stepVel = curVel;
                cart.move(MoverType.SELF, stepDisp);
                Vec3 after = cart.position();
                Vec3 actual = after.subtract(before);
                curVel = MinecartMomentumPhysics.clampBlockedVelocityAxes(stepDisp, actual, curVel);
                stepDisp = MinecartMomentumPhysics.clampBlockedVelocityAxes(stepDisp, actual, stepDisp);
                if (!impactCandidates.isEmpty()) {
                    double stepSpeed = stepVel.length();
                    if (stepSpeed > MinecartMomentumPhysics.IMPACT_MIN_SPEED) {
                        Vec3 prevCenter = cartBodyCenter(before, Vec3.ZERO, false);
                        Vec3 currCenter = cartBodyCenter(after, Vec3.ZERO, false);
                        int hits = applyFrontImpactSpan(
                                level, cart, prevCenter, currCenter, stepVel.scale(1.0D / stepSpeed), stepSpeed,
                                impactCandidates, struckEntityIds
                        );
                        if (hits > 0) {
                            double retention = MinecartMomentumPhysics.frontImpactSpeedRetention(
                                    hits, MinecartMomentumPhysics.isActivelyFueledFurnace(cart)
                            );
                            curVel = curVel.scale(retention);
                            stepDisp = stepDisp.scale(retention);
                        }
                    }
                }
            }
        }
        cart.setDeltaMovement(curVel);
        return curVel;
    }

    static boolean resolveEntryForward(TrackSegment nextSeg, Vec3 exitPos, Vec3 exitDir) {
        SplineCurve.Frame startFrame = nextSeg.evaluateAtDistance(0.0D);
        SplineCurve.Frame endFrame = nextSeg.evaluateAtDistance(nextSeg.arcLength());
        double d0Sq = startFrame.position().distanceToSqr(exitPos);
        double d1Sq = endFrame.position().distanceToSqr(exitPos);
        boolean startAligned = startFrame.forward().dot(exitDir) > 0.0D;
        boolean endAligned = endFrame.forward().scale(-1.0D).dot(exitDir) > 0.0D;
        if (startAligned && !endAligned) {
            return true;
        }
        if (endAligned && !startAligned) {
            return false;
        }
        if (Math.abs(d0Sq - d1Sq) > 1.0E-3D) {
            return d0Sq <= d1Sq;
        }
        return exitDir.dot(startFrame.forward()) >= 0.0D;
    }

    /**
     * Checks whether a solid block stands directly in front of the exit boundary of a flat or
     * descending upright rail (evaluated at {@code exitFrame.position()} rather than the cart's
     * start-of-tick position so high-speed multi-block ticks never miss the bumper).
     */
    private static boolean isBlockedByBumper(
            Level level,
            AbstractMinecart cart,
            @Nullable BlockPos arrivalPos,
            SplineCurve.Frame exitFrame,
            Vec3 exitDir
    ) {
        if (exitFrame.up().y < 0.68D || exitDir.y > 0.25D || exitDir.horizontalDistanceSqr() < 1.0E-4D) {
            return false;
        }
        BlockPos probeAhead = BlockPos.containing(exitFrame.position().add(exitDir.scale(0.6D)));
        if ((arrivalPos != null && !level.isLoaded(arrivalPos)) || !level.isLoaded(probeAhead)) {
            return false;
        }
        Vec3 horizDir = new Vec3(exitDir.x, 0.0D, exitDir.z).normalize();
        Vec3 rawPos = exitFrame.position();
        double rawProj = arrivalPos != null
                ? Mth.clamp(
                        (rawPos.x - (arrivalPos.getX() + 0.5D)) * horizDir.x
                                + (rawPos.z - (arrivalPos.getZ() + 0.5D)) * horizDir.z,
                        0.0D, 0.5D)
                : 0.5D;
        Vec3 boundaryFacePos = rawPos.add(horizDir.scale(0.5D - rawProj));
        double probeY = Math.floor(rawPos.y) + RailPose.SURFACE_OFFSET + 0.02D;
        Vec3 probePos = new Vec3(
                boundaryFacePos.x - horizDir.x * 0.10D,
                probeY,
                boundaryFacePos.z - horizDir.z * 0.10D
        );
        AABB probeBox = cartBoxAt(cart, probePos).deflate(0.02D, 0.0D, 0.02D);
        return !level.noCollision(cart, probeBox);
    }

    private static double computeSegmentBumperStopDistance(
            AbstractMinecart cart,
            TrackSegment seg,
            boolean forwardExit,
            @Nullable BlockPos arrivalPos,
            SplineCurve.Frame exitFrame,
            Vec3 exitDir
    ) {
        Vec3 horizDir = exitDir.horizontalDistanceSqr() > 1.0E-6D
                ? new Vec3(exitDir.x, 0.0D, exitDir.z).normalize()
                : new Vec3(1.0D, 0.0D, 0.0D);
        Vec3 rawPos = exitFrame.position();
        double rawProj = arrivalPos != null
                ? (rawPos.x - (arrivalPos.getX() + 0.5D)) * horizDir.x
                        + (rawPos.z - (arrivalPos.getZ() + 0.5D)) * horizDir.z
                : 0.5D;
        return MinecartMomentumPhysics.computeBumperStopDistance(
                seg.arcLength(),
                forwardExit,
                rawProj,
                cart.getBbWidth() * 0.5D,
                exitDir.horizontalDistance()
        );
    }

    private static double tryClampPreBoundaryBumper(
            Level level,
            AbstractMinecart cart,
            MinecartEngineState state,
            TrackStepCursor cursor,
            double nextDistance,
            double signedDelta
    ) {
        if (Math.abs(signedDelta) <= 1.0E-6D) {
            return nextDistance;
        }
        boolean movingForward = signedDelta > 0.0D;
        double endClearance = movingForward ? (cursor.arcLength - nextDistance) : nextDistance;
        if (endClearance >= cart.getBbWidth() * 0.75D) {
            return nextDistance;
        }
        SplineCurve.Frame endFrame = cursor.seg.evaluateAtDistance(movingForward ? cursor.arcLength : 0.0D);
        Vec3 endDir = movingForward ? endFrame.forward() : endFrame.forward().scale(-1.0D);
        BlockPos endArrival = movingForward ? cursor.seg.endPos() : cursor.seg.startPos();
        if (!isBlockedByBumper(level, cart, endArrival, endFrame, endDir)) {
            return nextDistance;
        }
        double stopDist = computeSegmentBumperStopDistance(
                cart, cursor.seg, movingForward, endArrival, endFrame, endDir
        );
        if (movingForward ? (nextDistance <= stopDist) : (nextDistance >= stopDist)) {
            return nextDistance;
        }
        TrackSegment.NextSegment next = TrackSegment.findNext(
                level, cursor.seg, movingForward, endFrame.position(), endDir, endFrame.up(),
                Math.abs(cursor.speed), getRiderSteerDirection(cart), cart, state
        );
        if (next != null && (next.segment() != null || next.derailedCorner())) {
            return nextDistance;
        }
        cursor.speed = 0.0D;
        cursor.hitBumper = true;
        return stopDist;
    }

    private static boolean hasSolidGroundDirectlyBelow(Level level, AbstractMinecart cart, Vec3 pos) {
        return !level.noCollision(cart, cartBoxAt(cart, pos.add(0.0D, -0.10D, 0.0D)));
    }

    private static double applySegmentRailEffects(
            Level level,
            TrackSegment seg,
            double distance,
            double speed,
            AbstractMinecart cart,
            MinecartEngineState state,
            boolean riderPushing,
            boolean clientSide,
            @Nullable Set<BlockPos> triggeredBlocks
    ) {
        if (seg.kind() == TrackSegment.Kind.VANILLA_RAIL) {
            return applyVanillaRailBlockEffect(level, seg, speed, cart, state, riderPushing, clientSide, triggeredBlocks);
        }
        if (seg.kind() == TrackSegment.Kind.SINGLE_ANCHOR) {
            return applySingleAnchorEffect(level, seg.startPos(), seg, speed, cart, state, riderPushing, clientSide, triggeredBlocks);
        }
        if (seg.kind() == TrackSegment.Kind.STRAIGHT_LINK) {
            BlockPos activePos = distance < seg.arcLength() * 0.5D ? seg.startPos() : seg.endPos();
            return applySingleAnchorEffect(level, activePos, seg, speed, cart, state, riderPushing, clientSide, triggeredBlocks);
        }
        // Edge-anchored spline curves run anchor effects exclusively inside their 1-block single-anchor segments.
        if (seg.isEdgeAnchored()) {
            return speed;
        }
        if (distance <= ANCHOR_EFFECT_MARGIN) {
            speed = applySingleAnchorEffect(level, seg.startPos(), seg, speed, cart, state, riderPushing, clientSide, triggeredBlocks);
        }
        if (seg.arcLength() - distance <= ANCHOR_EFFECT_MARGIN) {
            speed = applySingleAnchorEffect(level, seg.endPos(), seg, speed, cart, state, riderPushing, clientSide, triggeredBlocks);
        }
        return speed;
    }

    private static double applyPassThroughEffects(
            Level level,
            TrackSegment seg,
            double distance,
            double speed,
            AbstractMinecart cart,
            MinecartEngineState state,
            boolean riderPushing,
            @Nullable Set<BlockPos> triggeredBlocks
    ) {
        if (seg.kind() == TrackSegment.Kind.VANILLA_RAIL) {
            return applyVanillaRailBlockEffect(level, seg, speed, cart, state, riderPushing, false, triggeredBlocks);
        }
        if (seg.kind() == TrackSegment.Kind.SINGLE_ANCHOR) {
            return applySingleAnchorEffect(level, seg.startPos(), seg, speed, cart, state, riderPushing, false, triggeredBlocks);
        }
        return speed;
    }

    private static double applyClientPassThroughBraking(
            Level level,
            TrackSegment seg,
            double speed,
            AbstractMinecart cart,
            MinecartEngineState state,
            boolean riderPushing
    ) {
        if (seg.kind() == TrackSegment.Kind.VANILLA_RAIL) {
            return applyVanillaRailBlockEffect(level, seg, speed, cart, state, riderPushing, true, null);
        }
        if (seg.kind() == TrackSegment.Kind.SINGLE_ANCHOR) {
            return applySingleAnchorEffect(level, seg.startPos(), seg, speed, cart, state, riderPushing, true, null);
        }
        return speed;
    }

    private static double applyVanillaRailBlockEffect(
            Level level,
            TrackSegment seg,
            double speed,
            AbstractMinecart cart,
            MinecartEngineState state,
            boolean riderPushing,
            boolean clientSide,
            @Nullable Set<BlockPos> triggeredBlocks
    ) {
        BlockPos pos = seg.startPos();
        if (!level.isLoaded(pos)) {
            return speed;
        }
        BlockState blockState = level.getBlockState(pos);
        if (!(blockState.getBlock() instanceof BaseRailBlock railBlock)) {
            return speed;
        }
        boolean firstVisit = triggeredBlocks == null || triggeredBlocks.add(pos);
        if (!clientSide && firstVisit) {
            railBlock.onMinecartPass(blockState, level, pos, cart);
        }

        if (blockState.is(Blocks.POWERED_RAIL)) {
            boolean powered = blockState.getValue(PoweredRailBlock.POWERED);
            if (powered) {
                if (Math.abs(speed) < 0.01D) {
                    speed = applyWallStartBoost(level, pos, seg, speed, cart, clientSide);
                } else if (isFullEngineEnabled(clientSide)) {
                    double boostCap = MinecartMomentumPhysics.poweredRailMaxSpeed(cart.isInWater());
                    speed = MinecartMomentumPhysics.applyPoweredRailBoost(speed, boostCap);
                } else {
                    double maxSpeed = maxSpeedFor(cart);
                    speed = Mth.clamp(
                            speed + Math.signum(speed) * MinecartMomentumPhysics.POWERED_BOOST_ACCEL,
                            -maxSpeed, maxSpeed
                    );
                }
            } else if (!riderPushing) {
                double brakeFactor = MinecartMomentumPhysics.scaleDragByFillRatio(
                        MinecartMomentumPhysics.UNPOWERED_BRAKE_FACTOR, state.containerFillRatio()
                );
                speed = Math.abs(speed) < MinecartMomentumPhysics.UNPOWERED_STOP_THRESHOLD
                        ? 0.0D
                        : speed * brakeFactor;
            }
        } else if (CavernsAndChasmsCompat.isHaltRail(blockState)) {
            speed = CavernsAndChasmsCompat.applyHaltRailEffect(
                    level, pos, blockState, seg, speed, firstVisit, clientSide
            );
        } else if (!clientSide && firstVisit && blockState.is(Blocks.ACTIVATOR_RAIL)) {
            cart.activateMinecart(
                    pos.getX(), pos.getY(), pos.getZ(), blockState.getValue(PoweredRailBlock.POWERED)
            );
        }
        return speed;
    }

    /**
     * Vanilla redstone-conductor wall-start behavior: when stationary on a powered rail next to a
     * solid block on one side, launches the cart away from the wall.
     */
    private static double applyWallStartBoost(
            Level level, BlockPos pos, TrackSegment seg, double speed, AbstractMinecart cart, boolean clientSide
    ) {
        SplineCurve.Frame mid = seg.evaluateAtDistance(seg.arcLength() * 0.5D);
        Vec3 fwd = mid.forward();
        if (fwd.horizontalDistanceSqr() < 1.0E-4D) {
            return speed;
        }
        Direction posDir = Direction.getNearest(fwd.x, 0.0D, fwd.z);
        Direction negDir = posDir.getOpposite();
        boolean wallPos = level.getBlockState(pos.relative(posDir)).isRedstoneConductor(level, pos.relative(posDir));
        boolean wallNeg = level.getBlockState(pos.relative(negDir)).isRedstoneConductor(level, pos.relative(negDir));
        double launchDir = 0.0D;
        if (wallNeg && !wallPos) {
            launchDir = 1.0D;
        } else if (wallPos && !wallNeg) {
            launchDir = -1.0D;
        }
        if (launchDir == 0.0D) {
            return speed;
        }
        double boostCap = isFullEngineEnabled(clientSide)
                ? MinecartMomentumPhysics.poweredRailMaxSpeed(cart.isInWater())
                : maxSpeedFor(cart);
        return MinecartMomentumPhysics.applyCappedBoost(
                speed, MinecartMomentumPhysics.POWERED_BOOST_ACCEL, boostCap, launchDir
        );
    }

    private static double applySingleAnchorEffect(
            Level level,
            BlockPos anchorPos,
            TrackSegment seg,
            double speed,
            AbstractMinecart cart,
            MinecartEngineState state,
            boolean riderPushing,
            boolean clientSide,
            @Nullable Set<BlockPos> triggeredBlocks
    ) {
        if (!level.isLoaded(anchorPos)) {
            return speed;
        }
        BlockState blockState = level.getBlockState(anchorPos);
        if (!(blockState.getBlock() instanceof SplineRailAnchorBlock)) {
            return speed;
        }
        boolean firstVisit = triggeredBlocks == null || triggeredBlocks.add(anchorPos);
        RailKind kind = blockState.getValue(SplineRailAnchorBlock.RAIL_KIND);
        boolean powered = blockState.getValue(SplineRailAnchorBlock.POWERED);

        if (kind == RailKind.POWERED) {
            if (powered) {
                if (Math.abs(speed) < 0.01D && seg.kind() == TrackSegment.Kind.SINGLE_ANCHOR) {
                    double wallLaunch = applyWallStartBoost(level, anchorPos, seg, speed, cart, clientSide);
                    if (wallLaunch != speed) {
                        return wallLaunch;
                    }
                }
                if (isFullEngineEnabled(clientSide)) {
                    double boostCap = MinecartMomentumPhysics.poweredRailMaxSpeed(cart.isInWater());
                    speed = MinecartMomentumPhysics.applyPoweredRailBoost(speed, boostCap);
                } else {
                    double maxSpeed = maxSpeedFor(cart);
                    double dir = Math.abs(speed) >= 0.01D ? Math.signum(speed) : 1.0D;
                    speed = Mth.clamp(speed + dir * MinecartMomentumPhysics.POWERED_BOOST_ACCEL, -maxSpeed, maxSpeed);
                }
            } else if (!riderPushing) {
                double brakeFactor = MinecartMomentumPhysics.scaleDragByFillRatio(
                        MinecartMomentumPhysics.UNPOWERED_BRAKE_FACTOR, state.containerFillRatio()
                );
                speed = Math.abs(speed) < MinecartMomentumPhysics.UNPOWERED_STOP_THRESHOLD
                        ? 0.0D
                        : speed * brakeFactor;
            }
        } else if (!clientSide && firstVisit && kind == RailKind.DETECTOR
                && level.getBlockEntity(anchorPos) instanceof SplineRailAnchorBlockEntity be) {
            int signal = cart instanceof Container c ? AbstractContainerMenu.getRedstoneSignalFromContainer(c) : 15;
            be.triggerDetector(level, signal);
        } else if (!clientSide && firstVisit && kind == RailKind.ACTIVATOR) {
            cart.activateMinecart(anchorPos.getX(), anchorPos.getY(), anchorPos.getZ(), powered);
        }
        return speed;
    }

    private static RiderControlResult applyRiderControl(AbstractMinecart cart, Vec3 trackFwd, double speed) {
        Entity passenger = cart.getFirstPassenger();
        if (passenger instanceof LivingEntity rider && Math.abs(rider.zza) > 0.01F) {
            double align = rider.getLookAngle().dot(trackFwd) >= 0.0D ? 1.0D : -1.0D;
            double pushDir = Math.signum(rider.zza) * align;
            boolean momentum = isFullEngineEnabled(cart.level().isClientSide);

            // Holding reverse (S) against current motion acts as an active manual handbrake.
            if (momentum && Math.abs(speed) > MinecartMomentumPhysics.RIDER_BRAKE_STOP_THRESHOLD
                    && pushDir * speed < 0.0D) {
                double braked = MinecartMomentumPhysics.applyRiderHandbrake(speed, pushDir);
                return new RiderControlResult(braked, false, true);
            }

            if (momentum) {
                double pushed = MinecartMomentumPhysics.applyPlayerPushCap(
                        speed, pushDir, MinecartMomentumPhysics.RIDER_PUSH_ACCEL,
                        MinecartMomentumPhysics.playerPushMaxSpeed(cart.isInWater())
                );
                return new RiderControlResult(pushed, pushed != speed, false);
            }
            if (pushDir * speed < RIDER_PUSH_MAX_SPEED_VANILLA) {
                return new RiderControlResult(speed + pushDir * RIDER_PUSH_ACCEL_VANILLA, true, false);
            }
        }
        return new RiderControlResult(speed, false, false);
    }

    private static double applyFurnacePropulsion(AbstractMinecart cart, Vec3 trackFwd, double speed) {
        if (!isFullEngineEnabled(cart.level().isClientSide)) {
            return speed;
        }
        if (!(cart instanceof FurnaceCartAccess furnace) || !furnace.encantation$hasFuel()) {
            return speed;
        }
        double fuelMax = furnace.encantation$getFuelMaxSpeed(cart.isInWater());
        if (fuelMax <= 0.0D) {
            return speed;
        }
        double pushDir;
        if (Math.abs(speed) > 0.005D) {
            pushDir = Math.signum(speed);
        } else {
            double px = furnace.encantation$getPushX();
            double py = furnace.encantation$getPushY();
            double pz = furnace.encantation$getPushZ();
            double dot = px * trackFwd.x + py * trackFwd.y + pz * trackFwd.z;
            if (Math.abs(dot) < 1.0E-5D && (px * px + py * py + pz * pz) < 1.0E-6D) {
                return speed;
            }
            pushDir = dot >= 0.0D ? 1.0D : -1.0D;
        }
        return MinecartMomentumPhysics.applyFurnaceAccel(speed, pushDir, fuelMax);
    }

    private static double applyDragAndClamp(AbstractMinecart cart, MinecartEngineState state, double speed) {
        double fillRatio = state.containerFillRatio();
        if (isFullEngineEnabled(cart.level().isClientSide)) {
            speed *= MinecartMomentumPhysics.railDragFor(
                    cart.isVehicle(),
                    MinecartMomentumPhysics.isActivelyFueledFurnace(cart),
                    cart.isInWater(),
                    fillRatio
            );
        } else {
            speed *= cart.isVehicle()
                    ? MinecartMomentumPhysics.OCCUPIED_DRAG
                    : MinecartMomentumPhysics.scaleDragByFillRatio(MinecartMomentumPhysics.EMPTY_DRAG, fillRatio);
            if (cart.isInWater()) {
                speed *= MinecartMomentumPhysics.WATER_DRAG;
            }
        }
        double maxSpeed = maxSpeedFor(cart);
        return Mth.clamp(speed, -maxSpeed, maxSpeed);
    }

    private static void applyTrackCartPose(AbstractMinecart cart, SplineCurve.Frame frame, double speed) {
        resetFallDistance(cart);
        cart.setPos(frame.position().x, frame.position().y, frame.position().z);
        cart.setDeltaMovement(frame.forward().scale(speed));
        MinecartEngineState.lockRendererYaw(cart);
    }

    private static void resetFallDistance(AbstractMinecart cart) {
        cart.fallDistance = 0.0F;
        for (Entity passenger : cart.getPassengers()) {
            passenger.fallDistance = 0.0F;
        }
    }

    @Nullable
    private static Vec3 getRiderSteerDirection(AbstractMinecart cart) {
        if (cart.getFirstPassenger() instanceof Player player && Math.abs(player.xxa) > 0.1F) {
            Vec3 look = player.getLookAngle();
            Vec3 left = new Vec3(-look.z, 0.0D, look.x);
            if (left.lengthSqr() > 1.0E-4D) {
                return left.normalize().scale(Math.signum(player.xxa));
            }
        }
        return null;
    }

    private static Vec3 cartBodyCenter(Vec3 pos, Vec3 up, boolean onTrack) {
        if (!onTrack) {
            return pos.add(0.0D, MinecartMomentumPhysics.CART_HALF_HEIGHT, 0.0D);
        }
        Vec3 normUp = up.lengthSqr() > 1.0E-6D ? up.normalize() : new Vec3(0.0D, 1.0D, 0.0D);
        return pos.add(normUp.scale(MinecartMomentumPhysics.CART_HALF_HEIGHT));
    }

    private static Vec3 cartBodyCenter(AbstractMinecart cart, MinecartEngineState state) {
        return cartBodyCenter(cart.position(), state.lastTrackUp(), state.isOnTrack());
    }

    @Nullable
    private static AbstractMinecart findBlockingCart(
            Level level,
            AbstractMinecart cart,
            Vec3 curCenter,
            Vec3 candCenter,
            Vec3 candTravelDir,
            List<AbstractMinecart> nearbyCarts,
            boolean clientSide,
            int cascadeDepth
    ) {
        long now = level.getGameTime();
        AbstractMinecart best = null;
        double bestAlong = Double.MAX_VALUE;

        for (AbstractMinecart other : nearbyCarts) {
            if (!other.isAlive()) {
                continue;
            }
            MinecartEngineState otherState = ((SplineCartAccess) other).encantation$getEngineState();
            Vec3 otherVel = otherState.isOnTrack()
                    ? otherState.lastWorldTangent().scale(otherState.trackSpeed())
                    : other.getDeltaMovement();
            double otherVelAlong = otherVel.dot(candTravelDir);
            Vec3 otherCenter = cartBodyCenter(other, otherState);

            // On the client, project an un-ticked leading cart forward instead of ticking it out of
            // order so vanilla entity interpolation (xo/yo/zo) stays completely smooth.
            if (clientSide && !otherState.hasTickedAt(now) && otherVelAlong > 0.02D) {
                otherCenter = otherCenter.add(otherVel);
            }

            if (!MinecartMomentumPhysics.isCartContactBlocking(curCenter, candCenter, candTravelDir, otherCenter)) {
                continue;
            }

            // On the server, cascade-tick a leading moving cart first so coupled trains never suffer
            // tick-order inversion stutter or momentary overlap.
            if (!clientSide && cascadeDepth < MAX_CASCADE_DEPTH
                    && !otherState.hasTickedAt(now)
                    && !otherState.isTickInProgress()
                    && isEngineManagingCart(other, otherState)
                    && otherVelAlong > 0.02D) {
                tickServerInternal(other, otherState, cascadeDepth + 1);
                if (!other.isAlive()) {
                    continue;
                }
                otherCenter = cartBodyCenter(other, otherState);
                if (!MinecartMomentumPhysics.isCartContactBlocking(curCenter, candCenter, candTravelDir, otherCenter)) {
                    continue;
                }
            }

            double along = otherCenter.subtract(candCenter).dot(candTravelDir);
            if (along < bestAlong) {
                bestAlong = along;
                best = other;
            }
        }
        return best;
    }

    private static double resolveOnTrackCartImpact(
            AbstractMinecart cart,
            MinecartEngineState state,
            SplineCurve.Frame curFrame,
            double moveSign,
            double speed,
            AbstractMinecart hitCart,
            double maxSpeed,
            boolean clientSide
    ) {
        double v1 = Math.max(0.0D, speed * moveSign);
        Vec3 travelDir = curFrame.forward().scale(moveSign);
        boolean pusherIsFueled = cart instanceof FurnaceCartAccess furnace && furnace.encantation$hasFuel();
        double pusherFuelCap = pusherIsFueled
                ? ((FurnaceCartAccess) cart).encantation$getFuelMaxSpeed(cart.isInWater())
                : 0.0D;

        MinecartEngineState hitState = ((SplineCartAccess) hitCart).encantation$getEngineState();
        boolean targetIsFueled = hitCart instanceof FurnaceCartAccess furnace && furnace.encantation$hasFuel();
        double targetMax = maxSpeedFor(hitCart);

        if (hitState.isOnTrack()) {
            Vec3 hitTangent = hitState.lastWorldTangent();
            double align = travelDir.dot(hitTangent);
            if (Math.abs(align) > 0.25D) {
                double otherSign = align >= 0.0D ? 1.0D : -1.0D;
                double v2 = hitState.trackSpeed() * otherSign;
                MinecartMomentumPhysics.CartCollisionResult res = MinecartMomentumPhysics.resolveCartCollision(
                        v1, v2, pusherIsFueled, targetIsFueled, pusherFuelCap, maxSpeed, targetMax
                );
                double nextOtherSpeed = otherSign * res.targetSpeed();
                hitState.setTrackSpeed(nextOtherSpeed);
                hitCart.setDeltaMovement(hitTangent.scale(nextOtherSpeed));
                if (!clientSide) {
                    syncToTracking(hitCart, hitState, false, null);
                }
                return moveSign * res.pusherSpeed();
            }
            // Perpendicular crossing track: bounce cleanly instead of passing through the crossing cart.
            return -moveSign * Math.min(maxSpeed, v1 * 0.55D);
        }

        Vec3 otherVel = hitCart.getDeltaMovement();
        double v2 = otherVel.dot(travelDir);
        MinecartMomentumPhysics.CartCollisionResult res = MinecartMomentumPhysics.resolveCartCollision(
                v1, v2, pusherIsFueled, targetIsFueled, pusherFuelCap, maxSpeed, targetMax
        );
        Vec3 nextOtherVel = otherVel.add(travelDir.scale(res.targetSpeed() - v2));
        double len = nextOtherVel.length();
        if (len > targetMax && len > 1.0E-6D) {
            nextOtherVel = nextOtherVel.scale(targetMax / len);
        }
        hitCart.setDeltaMovement(nextOtherVel);
        if (!clientSide && isEngineManagingCart(hitCart, hitState)) {
            syncToTracking(hitCart, hitState, false, null);
        }
        return moveSign * res.pusherSpeed();
    }

    private static double separateOverlappingStationaryTrackCarts(
            AbstractMinecart cart,
            MinecartEngineState state,
            SplineCurve.Frame frame,
            double speed,
            List<AbstractMinecart> nearbyCarts,
            double maxSpeed
    ) {
        Vec3 center = cartBodyCenter(frame.position(), frame.up(), true);
        Vec3 fwd = frame.forward();

        for (AbstractMinecart other : nearbyCarts) {
            if (!other.isAlive()) {
                continue;
            }
            MinecartEngineState otherState = ((SplineCartAccess) other).encantation$getEngineState();
            if (!otherState.isOnTrack() || Math.abs(otherState.trackSpeed()) > 0.05D) {
                continue;
            }
            Vec3 otherCenter = cartBodyCenter(other, otherState);
            Vec3 delta = otherCenter.subtract(center);
            double along = delta.dot(fwd);
            double perpSq = delta.lengthSqr() - along * along;
            if (perpSq >= 0.75D * 0.75D || Math.abs(along) >= 0.90D) {
                continue;
            }

            double pushSign = Math.abs(along) > 1.0E-4D
                    ? -Math.signum(along)
                    : (cart.getId() < other.getId() ? -1.0D : 1.0D);
            double sep = Math.min(maxSpeed, 0.06D);

            Vec3 otherTangent = otherState.lastWorldTangent();
            double align = fwd.dot(otherTangent);
            if (Math.abs(align) > 0.25D) {
                double otherDir = -pushSign * Math.signum(align);
                double otherSep = Math.min(maxSpeedFor(other), 0.06D) * otherDir;
                otherState.setTrackSpeed(otherSep);
                other.setDeltaMovement(otherTangent.scale(otherSep));
                syncToTracking(other, otherState, false, null);
            }
            return pushSign * sep;
        }
        return speed;
    }

    @Nullable
    private static Vec3 resolveFreeStepCartCollision(
            AbstractMinecart cart,
            List<AbstractMinecart> nearbyCarts,
            Vec3 curVel,
            double safeMax,
            boolean clientSide
    ) {
        Vec3 vel = curVel;
        boolean collided = false;
        double minDistSq = MinecartMomentumPhysics.CART_CONTACT_SPACING * MinecartMomentumPhysics.CART_CONTACT_SPACING;
        boolean pusherIsFueled = cart instanceof FurnaceCartAccess furnace && furnace.encantation$hasFuel();
        double pusherFuelCap = pusherIsFueled
                ? ((FurnaceCartAccess) cart).encantation$getFuelMaxSpeed(cart.isInWater())
                : 0.0D;

        for (AbstractMinecart other : nearbyCarts) {
            if (!other.isAlive()) {
                continue;
            }
            MinecartEngineState otherState = ((SplineCartAccess) other).encantation$getEngineState();
            Vec3 myCenter = cartBodyCenter(cart.position(), Vec3.ZERO, false);
            Vec3 otherCenter = cartBodyCenter(other, otherState);
            Vec3 delta = otherCenter.subtract(myCenter);
            if (Math.abs(delta.y) >= 0.72D) {
                continue;
            }
            double distSq = delta.lengthSqr();
            if (distSq >= minDistSq) {
                continue;
            }

            double dist;
            Vec3 normal;
            if (distSq > 1.0E-8D) {
                dist = Math.sqrt(distSq);
                normal = delta.scale(1.0D / dist);
            } else {
                dist = 0.0D;
                double hSq = vel.x * vel.x + vel.z * vel.z;
                if (hSq > 1.0E-6D) {
                    normal = new Vec3(vel.x, 0.0D, vel.z).normalize();
                } else {
                    normal = cart.getId() < other.getId()
                            ? new Vec3(1.0D, 0.0D, 0.0D)
                            : new Vec3(-1.0D, 0.0D, 0.0D);
                }
            }

            double overlap = MinecartMomentumPhysics.CART_CONTACT_SPACING - dist;
            if (overlap > 1.0E-4D) {
                cart.move(MoverType.SELF, normal.scale(-overlap));
            }

            Vec3 otherVel = otherState.isOnTrack()
                    ? otherState.lastWorldTangent().scale(otherState.trackSpeed())
                    : other.getDeltaMovement();
            double v1 = vel.dot(normal);
            double v2 = otherVel.dot(normal);
            boolean targetIsFueled = other instanceof FurnaceCartAccess furnace && furnace.encantation$hasFuel();
            double targetMax = maxSpeedFor(other);
            boolean coupledFurnace = pusherIsFueled && !targetIsFueled && v2 >= -0.05D
                    && (v1 - v2) < MinecartMomentumPhysics.FURNACE_COUPLED_CLOSING_THRESHOLD
                    && v1 > 0.01D;

            if (v1 > v2 + 1.0E-5D || coupledFurnace) {
                MinecartMomentumPhysics.CartCollisionResult res = MinecartMomentumPhysics.resolveCartCollision(
                        v1, v2, pusherIsFueled, targetIsFueled, pusherFuelCap, safeMax, targetMax
                );
                vel = vel.add(normal.scale(res.pusherSpeed() - v1));
                double vLen = vel.length();
                if (vLen > safeMax && vLen > 1.0E-6D) {
                    vel = vel.scale(safeMax / vLen);
                }

                if (otherState.isOnTrack()) {
                    Vec3 otherTangent = otherState.lastWorldTangent();
                    double align = normal.dot(otherTangent);
                    if (Math.abs(align) > 0.25D) {
                        double dvAlongTrack = (res.targetSpeed() - v2) * align;
                        double nextOtherSpeed = Mth.clamp(otherState.trackSpeed() + dvAlongTrack, -targetMax, targetMax);
                        otherState.setTrackSpeed(nextOtherSpeed);
                        other.setDeltaMovement(otherTangent.scale(nextOtherSpeed));
                        if (!clientSide) {
                            syncToTracking(other, otherState, false, null);
                        }
                    }
                } else {
                    Vec3 nextOtherVel = otherVel.add(normal.scale(res.targetSpeed() - v2));
                    double otherLen = nextOtherVel.length();
                    if (otherLen > targetMax && otherLen > 1.0E-6D) {
                        nextOtherVel = nextOtherVel.scale(targetMax / otherLen);
                    }
                    other.setDeltaMovement(nextOtherVel);
                    if (!clientSide && isEngineManagingCart(other, otherState)) {
                        syncToTracking(other, otherState, false, null);
                    }
                }
            }
            collided = true;
        }
        return collided ? vel : null;
    }

    private static List<LivingEntity> queryFrontImpactCandidates(
            Level level, AbstractMinecart cart, double sweepRange
    ) {
        if (level.isClientSide || !EncantationConfig.getLocalMinecartFrontImpactDamageEnabled()) {
            return List.of();
        }
        AABB broadphase = cart.getBoundingBox().inflate(sweepRange + 2.0D);
        return level.getEntitiesOfClass(
                LivingEntity.class,
                broadphase,
                living -> isFrontImpactTargetEligible(cart, living)
        );
    }

    private static boolean isFrontImpactTargetEligible(AbstractMinecart cart, LivingEntity target) {
        return target.isAlive()
                && !target.isSpectator()
                && !(target instanceof ArmorStand)
                && !cart.hasPassenger(target)
                && !cart.isPassengerOfSameVehicle(target);
    }

    private static DamageSource createFrontImpactDamageSource(Level level, AbstractMinecart cart) {
        LivingEntity rider = cart.getFirstPassenger() instanceof LivingEntity living ? living : null;
        return level.registryAccess()
                .registry(Registries.DAMAGE_TYPE)
                .flatMap(reg -> reg.getHolder(MINECART_IMPACT_DAMAGE_TYPE))
                .<DamageSource>map(holder -> new DamageSource(holder, cart, rider))
                .orElseGet(() -> level.damageSources().flyIntoWall());
    }

    private static void recordTrackImpactSpans(
            TrackSegment seg,
            double fromDist,
            double toDist,
            double moveSign,
            double speedMag,
            @Nullable List<ImpactSweepSpan> impactSpans
    ) {
        if (impactSpans == null || speedMag <= MinecartMomentumPhysics.IMPACT_MIN_SPEED) {
            return;
        }
        double clampedFrom = Mth.clamp(fromDist, 0.0D, seg.arcLength());
        double clampedTo = Mth.clamp(toDist, 0.0D, seg.arcLength());
        double delta = clampedTo - clampedFrom;
        if (Math.abs(delta) < 1.0E-6D) {
            return;
        }
        boolean curved = seg.isSplineType()
                || (seg.kind() == TrackSegment.Kind.VANILLA_RAIL
                && MinecartMomentumPhysics.isCurvedVanillaRail(seg.vanillaShape()));
        int steps = curved
                ? Math.max(1, (int) Math.ceil(Math.abs(delta) / TRACK_IMPACT_CURVE_SUBSTEP))
                : 1;
        SplineCurve.Frame prevFrame = seg.evaluateAtDistance(clampedFrom);
        Vec3 prevCenter = cartBodyCenter(prevFrame.position(), prevFrame.up(), true);
        for (int i = 1; i <= steps; i++) {
            double d = clampedFrom + delta * ((double) i / (double) steps);
            SplineCurve.Frame nextFrame = seg.evaluateAtDistance(d);
            Vec3 nextCenter = cartBodyCenter(nextFrame.position(), nextFrame.up(), true);
            Vec3 chord = nextCenter.subtract(prevCenter);
            Vec3 travelDir = chord.lengthSqr() > 1.0E-8D
                    ? chord.normalize()
                    : nextFrame.forward().scale(moveSign);
            impactSpans.add(new ImpactSweepSpan(prevCenter, nextCenter, travelDir, speedMag));
            prevCenter = nextCenter;
        }
    }

    private static double flushTrackExitFrontImpacts(
            Level level,
            AbstractMinecart cart,
            @Nullable List<ImpactSweepSpan> impactSpans,
            List<LivingEntity> impactCandidates,
            @Nullable Set<Integer> struckEntityIds
    ) {
        if (level.isClientSide || impactSpans == null || impactSpans.isEmpty()) {
            return 1.0D;
        }
        int hits = applyFrontImpactSpans(level, cart, impactSpans, impactCandidates, struckEntityIds);
        impactSpans.clear();
        return MinecartMomentumPhysics.frontImpactSpeedRetention(
                hits, MinecartMomentumPhysics.isActivelyFueledFurnace(cart)
        );
    }

    private static int applyFrontImpactSpans(
            Level level,
            AbstractMinecart cart,
            List<ImpactSweepSpan> spans,
            List<LivingEntity> candidates,
            @Nullable Set<Integer> struckEntityIds
    ) {
        if (candidates.isEmpty() || spans.isEmpty() || struckEntityIds == null) {
            return 0;
        }
        int totalHits = 0;
        for (ImpactSweepSpan span : spans) {
            totalHits += applyFrontImpactSpan(
                    level, cart, span.prevCenter(), span.currCenter(), span.travelDir(), span.speedBpt(),
                    candidates, struckEntityIds
            );
        }
        return totalHits;
    }

    private static int applyFrontImpactSpan(
            Level level,
            AbstractMinecart cart,
            Vec3 prevCenter,
            Vec3 currCenter,
            Vec3 travelDir,
            double speedBpt,
            List<LivingEntity> candidates,
            @Nullable Set<Integer> struckEntityIds
    ) {
        if (candidates.isEmpty() || struckEntityIds == null) {
            return 0;
        }
        float damage = MinecartMomentumPhysics.computeFrontImpactDamage(speedBpt);
        if (damage <= 0.0F) {
            return 0;
        }
        double halfW = cart.getBbWidth() * 0.5D;
        double halfH = cart.getBbHeight() * 0.5D;
        DamageSource damageSource = null;
        int hitCount = 0;

        for (LivingEntity target : candidates) {
            if (struckEntityIds.contains(target.getId()) || !isFrontImpactTargetEligible(cart, target)) {
                continue;
            }
            Vec3 hitCenter = MinecartMomentumPhysics.findFrontSideSweepHitCenter(
                    prevCenter, currCenter, travelDir, halfW, halfH, target.getBoundingBox()
            );
            if (hitCenter == null) {
                continue;
            }
            if (damageSource == null) {
                damageSource = createFrontImpactDamageSource(level, cart);
            }
            // Mark struck even if invulnerable/shield-blocked so fast carts do not scoop the mob inside.
            struckEntityIds.add(target.getId());
            if (target.hurt(damageSource, damage)) {
                double kbResist = target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
                Vec3 kb = MinecartMomentumPhysics.computeFrontImpactKnockback(
                        travelDir, hitCenter, target.getBoundingBox().getCenter(), speedBpt, kbResist
                );
                if (kb.lengthSqr() > 1.0E-6D) {
                    target.setDeltaMovement(target.getDeltaMovement().add(kb));
                    target.hurtMarked = true;
                }
                hitCount++;
            }
        }
        return hitCount;
    }

    private static void handleOnTrackEntityCollisions(
            Level level,
            AbstractMinecart cart,
            Vec3 trackForward,
            double speed,
            @Nullable Set<Integer> struckEntityIds
    ) {
        double absSpeed = Math.abs(speed);
        AABB touchBox = cart.getBoundingBox().inflate(0.2D, 0.0D, 0.2D);
        List<Entity> nearby = level.getEntities(cart, touchBox, EntitySelector.pushableBy(cart));
        if (nearby.isEmpty()) {
            return;
        }

        if (cart.canBeRidden() && !cart.isVehicle() && absSpeed > 0.1D) {
            for (Entity other : nearby) {
                if (struckEntityIds != null && struckEntityIds.contains(other.getId())) {
                    continue;
                }
                if (!cart.hasPassenger(other) && !(other instanceof Player)
                        && !(other instanceof IronGolem) && !(other instanceof AbstractMinecart)
                        && other.getVehicle() == null && other.startRiding(cart)) {
                    break;
                }
            }
        }

        // Handle player body-pushing a stationary or slow cart on rails.
        for (Entity other : nearby) {
            if (cart.hasPassenger(other) || other instanceof AbstractMinecart
                    || (struckEntityIds != null && struckEntityIds.contains(other.getId()))) {
                continue;
            }
            if (other instanceof Player player && isFullEngineEnabled(false)) {
                applyPlayerBodyPush(cart, player);
            } else {
                other.push(cart);
            }
        }
    }

    private static void handleFreeEntityCollisions(
            Level level, AbstractMinecart cart, @Nullable Set<Integer> struckEntityIds
    ) {
        AABB box = cart.getBoundingBox().inflate(0.2D, 0.0D, 0.2D);
        List<Entity> nearby = level.getEntities(cart, box, EntitySelector.pushableBy(cart));
        for (Entity other : nearby) {
            if (!cart.hasPassenger(other) && !(other instanceof AbstractMinecart)
                    && (struckEntityIds == null || !struckEntityIds.contains(other.getId()))) {
                other.push(cart);
            }
        }
    }

    /**
     * Applies a capped player body-push (max 1 b/s on land) whether the cart is currently
     * {@code ON_TRACK} (accelerates {@code trackSpeed} along the rail tangent) or off-track.
     */
    public static void applyPlayerBodyPush(AbstractMinecart cart, Player player) {
        MinecartEngineState state = ((SplineCartAccess) cart).encantation$getEngineState();
        if (state.isOnTrack()) {
            Vec3 fwd = state.lastWorldTangent();
            double dx = cart.getX() - player.getX();
            double dz = cart.getZ() - player.getZ();
            double distSq = dx * dx + dz * dz;
            if (distSq < 1.0E-4D) {
                return;
            }
            double dist = Math.sqrt(distSq);
            double nx = dx / dist;
            double nz = dz / dist;
            double align = nx * fwd.x + nz * fwd.z;
            if (Math.abs(align) > 0.15D) {
                double prevSpeed = state.trackSpeed();
                double nextSpeed = MinecartMomentumPhysics.applyPlayerPushCap(
                        prevSpeed,
                        Math.signum(align),
                        0.04D,
                        MinecartMomentumPhysics.playerPushMaxSpeed(cart.isInWater())
                );
                if (nextSpeed != prevSpeed) {
                    state.setTrackSpeed(nextSpeed);
                    cart.setDeltaMovement(fwd.scale(nextSpeed));
                    syncToTracking(cart, state, false, null);
                }
            }
            double pushStrength = Math.min(1.0D, 1.0D / dist) * 0.05D;
            player.push(-nx * pushStrength * 0.25D, 0.0D, -nz * pushStrength * 0.25D);
            return;
        }
        MinecartMomentumPhysics.applyPlayerBodyPush(cart, player);
    }

    public static void syncToTracking(
            AbstractMinecart cart, MinecartEngineState state, boolean snap, @Nullable Vec3 exitUp
    ) {
        if (!cart.level().isClientSide) {
            EncantationNetwork.sendToTrackingEntity(cart, SyncMinecartStatePayload.of(cart, state, snap, exitUp));
        }
    }

    private static void sendVanillaReset(AbstractMinecart cart, MinecartEngineState state) {
        if (!cart.level().isClientSide) {
            EncantationNetwork.sendToTrackingEntity(cart, SyncMinecartStatePayload.vanillaReset(cart, state));
        }
    }
}
