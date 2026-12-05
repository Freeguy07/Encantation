package com.encantation.rail;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;

import javax.annotation.Nullable;

/**
 * Zero-compile-dependency integration with Team Abnormals' <em>Caverns &amp; Chasms</em>
 * ({@code caverns_and_chasms}), emitting {@code caverns_and_chasms:tin_spark} wheel sparks when
 * minecarts brake rapidly, land on rails from mid-air, or round sharp vanilla 90-degree rail turns,
 * and supporting {@code caverns_and_chasms:halt_rail} braking inside {@link MinecartEngine}.
 */
public final class CavernsAndChasmsCompat {
    public static final String MOD_ID = "caverns_and_chasms";
    private static final ResourceLocation TIN_SPARK_ID =
            ResourceLocation.fromNamespaceAndPath(MOD_ID, "tin_spark");
    private static final ResourceLocation HALT_RAIL_ID =
            ResourceLocation.fromNamespaceAndPath(MOD_ID, "halt_rail");
    private static final ResourceLocation HALT_RAIL_SOUND_ID =
            ResourceLocation.fromNamespaceAndPath(MOD_ID, "block.halt_rail.halt");

    private static final double WHEEL_HALF_GAUGE = 0.36D;
    private static final double WHEEL_AXLE_HALF_SPAN = 0.28D;
    private static final double WHEEL_CONTACT_LIFT = 0.04D;

    private static volatile boolean resolved;
    private static boolean modLoaded;
    @Nullable
    private static ParticleOptions tinSparkParticle;
    @Nullable
    private static Block haltRailBlock;
    @Nullable
    private static SoundEvent haltRailSound;

    private CavernsAndChasmsCompat() {
    }

    private static void ensureResolved() {
        if (resolved) {
            return;
        }
        ModList modList = ModList.get();
        if (modList == null) {
            return;
        }
        boolean loaded = modList.isLoaded(MOD_ID);
        ParticleOptions spark = null;
        Block haltRail = null;
        SoundEvent haltSound = null;
        if (loaded) {
            ParticleType<?> pt = BuiltInRegistries.PARTICLE_TYPE.getOptional(TIN_SPARK_ID).orElse(null);
            if (pt instanceof ParticleOptions options) {
                spark = options;
            }
            haltRail = BuiltInRegistries.BLOCK.getOptional(HALT_RAIL_ID).orElse(null);
            haltSound = BuiltInRegistries.SOUND_EVENT.getOptional(HALT_RAIL_SOUND_ID).orElse(null);
        }
        modLoaded = loaded;
        tinSparkParticle = spark;
        haltRailBlock = haltRail;
        haltRailSound = haltSound;
        resolved = true;
    }

    public static boolean isLoaded() {
        ensureResolved();
        return modLoaded;
    }

    @Nullable
    public static ParticleOptions getTinSparkParticle() {
        ensureResolved();
        return tinSparkParticle;
    }

    public static boolean isHaltRail(BlockState state) {
        ensureResolved();
        return haltRailBlock != null && state.is(haltRailBlock);
    }

    /**
     * Applies Caverns &amp; Chasms {@code halt_rail} directional braking when present.
     */
    public static double applyHaltRailEffect(
            Level level,
            BlockPos pos,
            BlockState state,
            TrackSegment seg,
            double speed,
            boolean firstVisit,
            boolean clientSide
    ) {
        if (!isHaltRail(state) || Math.abs(speed) <= 1.0E-6D) {
            return speed;
        }
        boolean topPowered = getBooleanProperty(state, "top_powered");
        boolean bottomPowered = getBooleanProperty(state, "bottom_powered");
        if (!topPowered && !bottomPowered) {
            return speed;
        }

        RailShape shape = seg.vanillaShape();
        Direction topDir = switch (shape) {
            case EAST_WEST, ASCENDING_WEST, ASCENDING_EAST -> Direction.WEST;
            default -> Direction.SOUTH;
        };
        SplineCurve.Frame mid = seg.evaluateAtDistance(seg.arcLength() * 0.5D);
        Vec3 travel = mid.forward().scale(Math.signum(speed));
        if (travel.horizontalDistanceSqr() <= 1.0E-6D) {
            return speed;
        }
        Direction motionDir = Direction.getNearest(travel.x, 0.0D, travel.z);
        boolean shouldHalt = (topPowered && motionDir == topDir)
                || (bottomPowered && motionDir == topDir.getOpposite());
        if (!shouldHalt) {
            return speed;
        }
        if (!clientSide && firstVisit && haltRailSound != null && Math.abs(speed) > 0.02D) {
            level.playSound(null, pos, haltRailSound, SoundSource.BLOCKS, 1.0F, 1.0F);
        }
        return 0.0D;
    }

    private static boolean getBooleanProperty(BlockState state, String propertyName) {
        for (Property<?> prop : state.getProperties()) {
            if (propertyName.equals(prop.getName()) && prop.getValueClass() == Boolean.class) {
                Object val = state.getValue(prop);
                return Boolean.TRUE.equals(val);
            }
        }
        return false;
    }

    /**
     * Emits {@code tin_spark} wheel friction streaks when a minecart is rapidly braking
     * (unpowered powered rail, unpowered powered spline anchor, C&amp;C halt rail, or manual {@code S} handbrake).
     */
    public static void emitBrakingSparks(
            Level level,
            SplineCurve.Frame frame,
            double preBrakeSignedSpeed,
            double postBrakeSignedSpeed,
            boolean activeHandbrakeFlag
    ) {
        if (!level.isClientSide) {
            return;
        }
        ParticleOptions spark = getTinSparkParticle();
        if (spark == null) {
            return;
        }
        double preAbs = Math.abs(preBrakeSignedSpeed);
        double postAbs = Math.abs(postBrakeSignedSpeed);
        double decel = preAbs - postAbs;
        if (preAbs < MinecartMomentumPhysics.BRAKE_SPARK_MIN_SPEED) {
            return;
        }
        if (decel < MinecartMomentumPhysics.BRAKE_SPARK_MIN_DECEL && !activeHandbrakeFlag) {
            return;
        }

        Vec3 up = safeUp(frame.up());
        double sign = Math.abs(preBrakeSignedSpeed) > 1.0E-5D
                ? Math.signum(preBrakeSignedSpeed)
                : (postBrakeSignedSpeed < 0.0D ? -1.0D : 1.0D);
        Vec3 travelDir = safeForward(frame.forward()).scale(sign);
        Vec3 right = safeRight(up, travelDir);

        double intensity = Mth.clamp((decel + preAbs * 0.25D) / 0.35D, 0.35D, 1.0D);
        RandomSource random = level.random;
        int count = Mth.clamp((int) Math.round(2.0D + intensity * 3.0D), 2, 5);

        for (int i = 0; i < count; i++) {
            double sideSign = (i & 1) == 0 ? 1.0D : -1.0D;
            double axleJitter = (random.nextDouble() - 0.5D) * 2.0D * WHEEL_AXLE_HALF_SPAN;
            Vec3 origin = frame.position()
                    .add(right.scale(sideSign * WHEEL_HALF_GAUGE))
                    .add(travelDir.scale(axleJitter))
                    .add(up.scale(WHEEL_CONTACT_LIFT));

            double backSpeed = (0.12D + 0.22D * intensity) * (0.75D + random.nextDouble() * 0.5D);
            double sideSpeed = sideSign * (0.03D + random.nextDouble() * 0.09D);
            double upSpeed = 0.07D + random.nextDouble() * (0.10D + 0.08D * intensity);
            Vec3 vel = travelDir.scale(-backSpeed)
                    .add(right.scale(sideSpeed))
                    .add(up.scale(upSpeed))
                    .add(
                            random.nextGaussian() * 0.02D,
                            random.nextGaussian() * 0.015D,
                            random.nextGaussian() * 0.02D
                    );
            level.addParticle(spark, origin.x, origin.y, origin.z, vel.x, vel.y, vel.z);
        }
    }

    /**
     * Emits a burst of {@code tin_spark} particles from all four wheel contact points when an
     * airborne minecart lands onto a vanilla rail or 3D spline rail.
     */
    public static void emitLandingSparks(
            Level level,
            SplineCurve.Frame frame,
            Vec3 preLandingAirVel,
            double landedSignedSpeed
    ) {
        if (!level.isClientSide) {
            return;
        }
        ParticleOptions spark = getTinSparkParticle();
        if (spark == null) {
            return;
        }
        Vec3 up = safeUp(frame.up());
        double normalImpact = Math.abs(preLandingAirVel.dot(up));
        double totalAirSpeed = preLandingAirVel.length();
        if (normalImpact < MinecartMomentumPhysics.LANDING_SPARK_MIN_NORMAL_SPEED
                && totalAirSpeed < MinecartMomentumPhysics.LANDING_SPARK_MIN_TOTAL_SPEED) {
            return;
        }

        double sign = Math.abs(landedSignedSpeed) > 1.0E-4D ? Math.signum(landedSignedSpeed) : 1.0D;
        Vec3 travelDir = safeForward(frame.forward()).scale(sign);
        Vec3 right = safeRight(up, travelDir);

        double intensity = Mth.clamp((normalImpact * 1.6D + totalAirSpeed * 0.5D) / 0.75D, 0.35D, 1.0D);
        RandomSource random = level.random;
        int count = Mth.clamp((int) Math.round(6.0D + intensity * 8.0D), 6, 14);

        for (int i = 0; i < count; i++) {
            double sideSign = (i & 1) == 0 ? 1.0D : -1.0D;
            double axleSign = (i & 2) == 0 ? 1.0D : -1.0D;
            Vec3 origin = frame.position()
                    .add(right.scale(sideSign * WHEEL_HALF_GAUGE))
                    .add(travelDir.scale(axleSign * WHEEL_AXLE_HALF_SPAN * (0.6D + random.nextDouble() * 0.5D)))
                    .add(up.scale(WHEEL_CONTACT_LIFT));

            double lateralSpeed = sideSign * (0.10D + (0.16D * intensity) * random.nextDouble());
            double alongSpeed = (Math.min(0.45D, Math.abs(landedSignedSpeed) * 0.45D)
                    + (random.nextDouble() - 0.35D) * 0.16D);
            double upSpeed = 0.10D + (0.14D + 0.14D * intensity) * random.nextDouble();
            Vec3 vel = right.scale(lateralSpeed)
                    .add(travelDir.scale(alongSpeed))
                    .add(up.scale(upSpeed))
                    .add(
                            random.nextGaussian() * 0.025D,
                            random.nextGaussian() * 0.02D,
                            random.nextGaussian() * 0.025D
                    );
            level.addParticle(spark, origin.x, origin.y, origin.z, vel.x, vel.y, vel.z);
        }
    }

    /**
     * Emits centrifugal outer-wheel {@code tin_spark} streaks when rounding a sharp 90-degree
     * vanilla curved rail at speed (or derailing off a sharp corner).
     */
    public static void emitSharpTurnSparks(
            Level level,
            SplineCurve.Frame frame,
            @Nullable RailShape curvedShape,
            double signedSpeed,
            boolean derailing
    ) {
        if (!level.isClientSide || curvedShape == null
                || !MinecartMomentumPhysics.isCurvedVanillaRail(curvedShape)) {
            return;
        }
        ParticleOptions spark = getTinSparkParticle();
        if (spark == null) {
            return;
        }
        double absSpeed = Math.abs(signedSpeed);
        if (!derailing && absSpeed < MinecartMomentumPhysics.TURN_SPARK_MIN_SPEED) {
            return;
        }

        Vec3 up = safeUp(frame.up());
        double sign = signedSpeed >= 0.0D ? 1.0D : -1.0D;
        Vec3 travelDir = safeForward(frame.forward()).scale(sign);
        Vec3 right = safeRight(up, travelDir);
        Vec3 outward = computeCurvedRailOutwardNormal(curvedShape);

        double intensity = derailing
                ? 1.0D
                : Mth.clamp(
                        (absSpeed - MinecartMomentumPhysics.TURN_SPARK_MIN_SPEED)
                                / (MinecartMomentumPhysics.VANILLA_CORNER_DERAIL_SPEED
                                        - MinecartMomentumPhysics.TURN_SPARK_MIN_SPEED + 0.05D),
                        0.25D,
                        1.0D
                );
        RandomSource random = level.random;
        int count = derailing ? 10 : Mth.clamp((int) Math.round(1.5D + intensity * 3.5D), 2, 5);
        double outerSideSign = right.dot(outward) >= 0.0D ? 1.0D : -1.0D;

        for (int i = 0; i < count; i++) {
            // Bias ~80% of sparks to the grinding outer rail wheel, ~20% to the inner flange.
            double sideSign = (i % 5 == 4) ? -outerSideSign : outerSideSign;
            double axleJitter = (random.nextDouble() - 0.5D) * 2.0D * WHEEL_AXLE_HALF_SPAN;
            Vec3 origin = frame.position()
                    .add(right.scale(sideSign * WHEEL_HALF_GAUGE))
                    .add(travelDir.scale(axleJitter))
                    .add(up.scale(WHEEL_CONTACT_LIFT));

            double outSpeed = (0.12D + 0.22D * intensity) * (0.7D + random.nextDouble() * 0.6D);
            double tangSpeed = (-0.06D - 0.14D * intensity) * (0.6D + random.nextDouble() * 0.6D);
            double upSpeed = 0.08D + random.nextDouble() * (0.10D + 0.10D * intensity);
            Vec3 vel = outward.scale(outSpeed)
                    .add(travelDir.scale(tangSpeed))
                    .add(up.scale(upSpeed))
                    .add(
                            random.nextGaussian() * 0.025D,
                            random.nextGaussian() * 0.015D,
                            random.nextGaussian() * 0.025D
                    );
            level.addParticle(spark, origin.x, origin.y, origin.z, vel.x, vel.y, vel.z);
        }
    }

    /**
     * Outward centrifugal unit vector away from the inside corner of a 90-degree curved vanilla rail.
     */
    public static Vec3 computeCurvedRailOutwardNormal(RailShape shape) {
        double invSqrt2 = 1.0D / Math.sqrt(2.0D);
        return switch (shape) {
            case SOUTH_EAST -> new Vec3(-invSqrt2, 0.0D, -invSqrt2);
            case SOUTH_WEST -> new Vec3(invSqrt2, 0.0D, -invSqrt2);
            case NORTH_WEST -> new Vec3(invSqrt2, 0.0D, invSqrt2);
            case NORTH_EAST -> new Vec3(-invSqrt2, 0.0D, invSqrt2);
            default -> new Vec3(1.0D, 0.0D, 0.0D);
        };
    }

    private static Vec3 safeUp(Vec3 up) {
        return up.lengthSqr() > 1.0E-6D ? up.normalize() : new Vec3(0.0D, 1.0D, 0.0D);
    }

    private static Vec3 safeForward(Vec3 forward) {
        return forward.lengthSqr() > 1.0E-6D ? forward.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
    }

    private static Vec3 safeRight(Vec3 up, Vec3 forward) {
        Vec3 cross = up.cross(forward);
        if (cross.lengthSqr() > 1.0E-6D) {
            return cross.normalize();
        }
        return Math.abs(up.x) < 0.9D
                ? new Vec3(1.0D, 0.0D, 0.0D)
                : new Vec3(0.0D, 0.0D, 1.0D);
    }
}
