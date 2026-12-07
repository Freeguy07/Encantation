package com.encantation.rail;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3d;

/**
 * Immutable 3D Cubic Hermite spline with a precomputed arc-length LUT and gimbal-lock-free
 * parallel-transport (Bishop) orientation frame aligned smoothly to both endpoint surface normals.
 */
public final class SplineCurve {
    public static final boolean DEFAULT_ENABLED = true;
    public static final int DEFAULT_MAX_LENGTH = 32;
    public static final int MIN_MAX_LENGTH = 8;
    public static final int MAX_MAX_LENGTH = 128;
    public static final boolean DEFAULT_ROTATE_CAMERA = true;

    public static final int DEFAULT_RENDER_SUBDIVISIONS_PER_BLOCK = 4;
    public static final int MIN_RENDER_SUBDIVISIONS_PER_BLOCK = 1;
    public static final int MAX_RENDER_SUBDIVISIONS_PER_BLOCK = 12;

    public static final int DEFAULT_RENDER_MAX_SEGMENTS = 256;
    public static final int MIN_RENDER_MAX_SEGMENTS = 32;
    public static final int MAX_RENDER_MAX_SEGMENTS = 512;

    public static final double DEFAULT_HANDLE_FACTOR = 1.0D;
    public static final double SMOOTH_CURVE_MULTIPLIER = 1.22D;
    public static final double MIN_CURVATURE_RADIUS = 0.75D;

    private static final double EPS = 1.0E-7D;

    private final RailPose start;
    private final RailPose end;
    private final double startHandle;
    private final double endHandle;

    private final int sampleCount;
    private final double[] cumulativeLengths;
    private final Vec3[] samplePositions;
    private final Vec3[] sampleForwards;
    private final Vec3[] sampleUps;
    private final double totalArcLength;
    private final double minCurvatureRadius;
    private final AABB boundingBox;

    public record Frame(Vec3 position, Vec3 forward, Vec3 up, Vec3 right, Quaternionf orientation) {
    }

    public enum ValidationResult {
        VALID,
        SAME_POSITION,
        TOO_FAR,
        TOO_SHARP,
        DEGENERATE
    }

    public SplineCurve(RailPose start, RailPose end, double startHandle, double endHandle) {
        this.start = start;
        this.end = end;
        this.startHandle = Math.max(0.25D, startHandle);
        this.endHandle = Math.max(0.25D, endHandle);

        double chord = start.position().distanceTo(end.position());
        double estLen = Math.max(chord, 0.5D * (chord + this.startHandle + this.endHandle));
        this.sampleCount = Math.max(24, Math.min(256, (int) Math.ceil(Math.max(1.0D, estLen) * 4.0D)));

        this.cumulativeLengths = new double[this.sampleCount + 1];
        this.samplePositions = new Vec3[this.sampleCount + 1];
        this.sampleForwards = new Vec3[this.sampleCount + 1];
        this.sampleUps = new Vec3[this.sampleCount + 1];

        // Pass 1: Sample positions, tangents, arc-length, bounding box, curvature, and parallel-transported up vectors.
        double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY, minZ = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;

        double arcLen = 0.0D;
        double minRadius = Double.POSITIVE_INFINITY;

        Vector3d transportedUp = new Vector3d(start.up().x, start.up().y, start.up().z).normalize();
        Vector3d prevTangent = new Vector3d(start.forward().x, start.forward().y, start.forward().z).normalize();
        Quaterniond stepRot = new Quaterniond();
        Vector3d currTangent = new Vector3d();
        Vector3d[] rawUps = new Vector3d[this.sampleCount + 1];

        for (int i = 0; i <= this.sampleCount; i++) {
            double t = (double) i / this.sampleCount;
            Vec3 pos = evaluatePosition(t);
            Vec3 deriv = evaluateDerivative(t);
            double speed = deriv.length();
            Vec3 fwd = speed > EPS ? deriv.scale(1.0D / speed) : (i == 0 ? start.forward() : this.sampleForwards[i - 1]);

            this.samplePositions[i] = pos;
            this.sampleForwards[i] = fwd;

            double segLen = 0.0D;
            if (i > 0) {
                segLen = pos.distanceTo(this.samplePositions[i - 1]);
                arcLen += segLen;
                double turnDot = Math.max(-1.0D, Math.min(1.0D, this.sampleForwards[i - 1].dot(fwd)));
                if (turnDot <= 0.0D) {
                    // Tangent reversed >= 90 deg in a single step (cusp / collinear 180-deg fold-back).
                    minRadius = 0.0D;
                } else if (turnDot < 0.9999D) {
                    double discreteRadius = segLen / Math.acos(turnDot);
                    if (discreteRadius < minRadius) {
                        minRadius = discreteRadius;
                    }
                }
            }
            this.cumulativeLengths[i] = arcLen;

            minX = Math.min(minX, pos.x);
            minY = Math.min(minY, pos.y);
            minZ = Math.min(minZ, pos.z);
            maxX = Math.max(maxX, pos.x);
            maxY = Math.max(maxY, pos.y);
            maxZ = Math.max(maxZ, pos.z);

            // Compute local curvature radius R = |P'|^3 / |P' x P''|
            Vec3 secondDeriv = evaluateSecondDerivative(t);
            double crossLen = deriv.cross(secondDeriv).length();
            if (speed < 0.05D) {
                minRadius = 0.0D;
            } else if (crossLen > EPS) {
                double radius = (speed * speed * speed) / crossLen;
                if (radius < minRadius) {
                    minRadius = radius;
                }
            }

            // Minimal-rotation parallel transport of the up vector from prevTangent -> currTangent
            currTangent.set(fwd.x, fwd.y, fwd.z);
            if (i > 0) {
                stepRot.rotationTo(prevTangent, currTangent);
                stepRot.transform(transportedUp);
                // Re-orthogonalize against currTangent to prevent drift
                double dot = transportedUp.dot(currTangent);
                transportedUp.fma(-dot, currTangent);
                if (transportedUp.lengthSquared() > EPS * EPS) {
                    transportedUp.normalize();
                } else {
                    Vec3 fallback = RailPose.of(pos, fwd, start.up()).up();
                    transportedUp.set(fallback.x, fallback.y, fallback.z);
                }
            }
            rawUps[i] = new Vector3d(transportedUp);
            prevTangent.set(currTangent);
        }

        this.totalArcLength = arcLen;
        this.minCurvatureRadius = minRadius;
        this.boundingBox = new AABB(minX, minY, minZ, maxX, maxY, maxZ).inflate(0.75D);

        // Pass 2: Measure signed roll discrepancy at t = 1 and distribute smoothly along arc length.
        Vector3d endTransportUp = rawUps[this.sampleCount];
        Vector3d endTargetUp = new Vector3d(end.up().x, end.up().y, end.up().z);
        Vector3d endFwd = new Vector3d(this.sampleForwards[this.sampleCount].x, this.sampleForwards[this.sampleCount].y, this.sampleForwards[this.sampleCount].z);
        // Project endTargetUp orthogonal to endFwd
        endTargetUp.fma(-endTargetUp.dot(endFwd), endFwd);
        if (endTargetUp.lengthSquared() > EPS * EPS) {
            endTargetUp.normalize();
        } else {
            endTargetUp.set(endTransportUp);
        }

        double cosRoll = Math.max(-1.0D, Math.min(1.0D, endTransportUp.dot(endTargetUp)));
        Vector3d rollCross = new Vector3d(endTransportUp).cross(endTargetUp);
        double sinRoll = rollCross.dot(endFwd);
        double totalRollDelta = Math.atan2(sinRoll, cosRoll);

        Quaterniond rollRot = new Quaterniond();
        Vector3d adjustedUp = new Vector3d();
        for (int i = 0; i <= this.sampleCount; i++) {
            double sFrac = this.totalArcLength > EPS ? (this.cumulativeLengths[i] / this.totalArcLength) : ((double) i / this.sampleCount);
            // Smoothstep keeps roll transitions silky at both anchors
            double smoothFrac = sFrac * sFrac * (3.0D - 2.0D * sFrac);
            double angle = totalRollDelta * smoothFrac;

            Vec3 fwd = this.sampleForwards[i];
            rollRot.fromAxisAngleRad(fwd.x, fwd.y, fwd.z, angle);
            adjustedUp.set(rawUps[i]);
            rollRot.transform(adjustedUp);
            if (adjustedUp.lengthSquared() > EPS * EPS) {
                adjustedUp.normalize();
            }
            this.sampleUps[i] = new Vec3(adjustedUp.x, adjustedUp.y, adjustedUp.z);
        }
    }

    /**
     * Builds a rounder circular-arc 3D Cubic Hermite spline between {@code start} and {@code end}.
     * Uses the exact circular-arc Hermite handle factor {@code 2 / (1 + cos(theta / 2))} so 90°
     * turns and 180° vertical half-loops form true circular arcs instead of flattened diamonds,
     * with asymmetric leg weighting on non-square corners to prevent overshoot.
     */
    public static SplineCurve create(RailPose start, RailPose end, boolean smoothCurve) {
        Vec3 chord = end.position().subtract(start.position());
        double dist = chord.length();
        if (dist < EPS) {
            return new SplineCurve(start, end, 0.5D, 0.5D);
        }

        Vec3 t0 = start.forward();
        Vec3 t1 = end.forward();
        double cosTheta = Math.max(-1.0D, Math.min(1.0D, t0.dot(t1)));
        double theta = Math.acos(cosTheta);
        double cosHalf = Math.max(0.0D, Math.cos(theta * 0.5D));
        // Exact circular-arc Hermite ratio h/d = 2 / (1 + cos(theta/2)):
        // 0° -> 1.000, 45° -> 1.040, 90° -> 1.1716, 135° -> 1.446, 180° -> 2.000.
        double arcFactor = Math.max(1.0D, Math.min(2.0D, 2.0D / (1.0D + cosHalf)));

        double w0 = 1.0D;
        double w1 = 1.0D;
        if (theta > 0.25D && cosTheta > -0.95D) {
            double p0 = chord.dot(t0);
            double p1 = chord.dot(t1);
            if (p0 > 0.1D * dist && p1 > 0.1D * dist) {
                double avg = 0.5D * (p0 + p1);
                w0 = Math.max(0.60D, Math.min(1.40D, p0 / avg));
                w1 = Math.max(0.60D, Math.min(1.40D, p1 / avg));
            }
        }

        double smoothMult = smoothCurve ? SMOOTH_CURVE_MULTIPLIER : 1.0D;
        double startHandle = Math.max(0.25D, dist * arcFactor * w0 * smoothMult);
        double endHandle = Math.max(0.25D, dist * arcFactor * w1 * smoothMult);
        return new SplineCurve(start, end, startHandle, endHandle);
    }

    /**
     * Builds a short straight curve (used for traversing 1-block anchors and adjacent straight
     * wall/ceiling strips with uniform arc-length parameterization).
     */
    public static SplineCurve createStraight(RailPose start, RailPose end) {
        double dist = Math.max(0.25D, start.position().distanceTo(end.position()));
        return new SplineCurve(start, end, dist, dist);
    }

    public RailPose start() {
        return this.start;
    }

    public RailPose end() {
        return this.end;
    }

    public double startHandle() {
        return this.startHandle;
    }

    public double endHandle() {
        return this.endHandle;
    }

    public double arcLength() {
        return this.totalArcLength;
    }

    public double minCurvatureRadius() {
        return this.minCurvatureRadius;
    }

    public AABB boundingBox() {
        return this.boundingBox;
    }

    /**
     * Consumes 1 rail per 1 block of covered bendy track length (minimum 1 rail).
     */
    public int railCost() {
        return Math.max(1, (int) Math.round(this.totalArcLength));
    }

    public ValidationResult validate(int maxLengthBlocks) {
        double chord = this.start.position().distanceTo(this.end.position());
        if (chord < 0.5D) {
            return ValidationResult.SAME_POSITION;
        }
        if (!Double.isFinite(this.totalArcLength) || this.totalArcLength < 0.5D) {
            return ValidationResult.DEGENERATE;
        }
        if (this.totalArcLength > maxLengthBlocks + 0.5D || chord > maxLengthBlocks) {
            return ValidationResult.TOO_FAR;
        }
        if (this.minCurvatureRadius < MIN_CURVATURE_RADIUS) {
            return ValidationResult.TOO_SHARP;
        }
        return ValidationResult.VALID;
    }

    public Vec3 evaluatePosition(double t) {
        double u = Math.max(0.0D, Math.min(1.0D, t));
        double u2 = u * u;
        double u3 = u2 * u;

        double h00 = 2.0D * u3 - 3.0D * u2 + 1.0D;
        double h10 = (u3 - 2.0D * u2 + u) * this.startHandle;
        double h01 = -2.0D * u3 + 3.0D * u2;
        double h11 = (u3 - u2) * this.endHandle;

        Vec3 p0 = this.start.position();
        Vec3 t0 = this.start.forward();
        Vec3 p1 = this.end.position();
        Vec3 t1 = this.end.forward();

        return new Vec3(
                h00 * p0.x + h10 * t0.x + h01 * p1.x + h11 * t1.x,
                h00 * p0.y + h10 * t0.y + h01 * p1.y + h11 * t1.y,
                h00 * p0.z + h10 * t0.z + h01 * p1.z + h11 * t1.z
        );
    }

    public Vec3 evaluateDerivative(double t) {
        double u = Math.max(0.0D, Math.min(1.0D, t));
        double u2 = u * u;

        double dh00 = 6.0D * u2 - 6.0D * u;
        double dh10 = (3.0D * u2 - 4.0D * u + 1.0D) * this.startHandle;
        double dh01 = -6.0D * u2 + 6.0D * u;
        double dh11 = (3.0D * u2 - 2.0D * u) * this.endHandle;

        Vec3 p0 = this.start.position();
        Vec3 t0 = this.start.forward();
        Vec3 p1 = this.end.position();
        Vec3 t1 = this.end.forward();

        return new Vec3(
                dh00 * p0.x + dh10 * t0.x + dh01 * p1.x + dh11 * t1.x,
                dh00 * p0.y + dh10 * t0.y + dh01 * p1.y + dh11 * t1.y,
                dh00 * p0.z + dh10 * t0.z + dh01 * p1.z + dh11 * t1.z
        );
    }

    public Vec3 evaluateSecondDerivative(double t) {
        double u = Math.max(0.0D, Math.min(1.0D, t));

        double d2h00 = 12.0D * u - 6.0D;
        double d2h10 = (6.0D * u - 4.0D) * this.startHandle;
        double d2h01 = -12.0D * u + 6.0D;
        double d2h11 = (6.0D * u - 2.0D) * this.endHandle;

        Vec3 p0 = this.start.position();
        Vec3 t0 = this.start.forward();
        Vec3 p1 = this.end.position();
        Vec3 t1 = this.end.forward();

        return new Vec3(
                d2h00 * p0.x + d2h10 * t0.x + d2h01 * p1.x + d2h11 * t1.x,
                d2h00 * p0.y + d2h10 * t0.y + d2h01 * p1.y + d2h11 * t1.y,
                d2h00 * p0.z + d2h10 * t0.z + d2h01 * p1.z + d2h11 * t1.z
        );
    }

    /**
     * Converts an arc-length distance {@code s} in {@code [0, arcLength()]} to parameter {@code t} in {@code [0, 1]}.
     */
    public double tAtDistance(double distance) {
        if (this.totalArcLength <= EPS || distance <= 0.0D) {
            return 0.0D;
        }
        if (distance >= this.totalArcLength) {
            return 1.0D;
        }
        int lo = 0;
        int hi = this.sampleCount;
        while (lo + 1 < hi) {
            int mid = (lo + hi) >>> 1;
            if (this.cumulativeLengths[mid] <= distance) {
                lo = mid;
            } else {
                hi = mid;
            }
        }
        double segStart = this.cumulativeLengths[lo];
        double segEnd = this.cumulativeLengths[hi];
        double segLen = segEnd - segStart;
        double frac = segLen > EPS ? (distance - segStart) / segLen : 0.0D;
        return (lo + frac) / this.sampleCount;
    }

    /**
     * Evaluates only the 3D position at arc-length distance {@code s} in {@code [0, arcLength()]}
     * without constructing Bishop frames or orientation quaternions.
     */
    public Vec3 evaluatePositionAtDistance(double distance) {
        return evaluatePosition(tAtDistance(distance));
    }

    /**
     * Allocation-free squared Euclidean distance from {@code target} to the curve point at
     * arc-length {@code distance} in {@code [0, arcLength()]}.
     */
    public double distanceToSqrAtDistance(double distance, Vec3 target) {
        double u = Math.max(0.0D, Math.min(1.0D, tAtDistance(distance)));
        double u2 = u * u;
        double u3 = u2 * u;

        double h00 = 2.0D * u3 - 3.0D * u2 + 1.0D;
        double h10 = (u3 - 2.0D * u2 + u) * this.startHandle;
        double h01 = -2.0D * u3 + 3.0D * u2;
        double h11 = (u3 - u2) * this.endHandle;

        Vec3 p0 = this.start.position();
        Vec3 t0 = this.start.forward();
        Vec3 p1 = this.end.position();
        Vec3 t1 = this.end.forward();

        double dx = (h00 * p0.x + h10 * t0.x + h01 * p1.x + h11 * t1.x) - target.x;
        double dy = (h00 * p0.y + h10 * t0.y + h01 * p1.y + h11 * t1.y) - target.y;
        double dz = (h00 * p0.z + h10 * t0.z + h01 * p1.z + h11 * t1.z) - target.z;
        return dx * dx + dy * dy + dz * dz;
    }

    /**
     * Evaluates position, orthonormal frame {@code (forward, up, right)}, and world orientation
     * quaternion at arc-length distance {@code s} in {@code [0, arcLength()]}.
     */
    public Frame evaluateAtDistance(double distance) {
        return evaluateAtParameter(tAtDistance(distance));
    }

    /**
     * Evaluates position, orthonormal frame, and orientation quaternion at parameter {@code t} in {@code [0, 1]}.
     */
    public Frame evaluateAtParameter(double t) {
        double clamped = Math.max(0.0D, Math.min(1.0D, t));
        double scaled = clamped * this.sampleCount;
        int idx0 = Math.min(this.sampleCount - 1, (int) Math.floor(scaled));
        int idx1 = idx0 + 1;
        double frac = scaled - idx0;

        Vec3 pos = evaluatePosition(clamped);
        Vec3 deriv = evaluateDerivative(clamped);
        Vec3 fwd = deriv.lengthSqr() > EPS * EPS
                ? deriv.normalize()
                : lerpNormalized(this.sampleForwards[idx0], this.sampleForwards[idx1], frac, this.start.forward());

        Vec3 rawUp = lerpNormalized(this.sampleUps[idx0], this.sampleUps[idx1], frac, this.start.up());
        Vec3 orthoUp = rawUp.subtract(fwd.scale(rawUp.dot(fwd)));
        Vec3 up = orthoUp.lengthSqr() > EPS * EPS ? orthoUp.normalize() : RailPose.of(pos, fwd, this.start.up()).up();
        Vec3 right = up.cross(fwd).normalize();

        Matrix3d basis = new Matrix3d(
                right.x, right.y, right.z,
                up.x, up.y, up.z,
                fwd.x, fwd.y, fwd.z
        );
        Quaternionf quat = basis.getNormalizedRotation(new Quaternionf());
        return new Frame(pos, fwd, up, right, quat);
    }

    /**
     * Computes how many mesh segments to use when rendering this curve based on user quality settings.
     */
    public int renderSegmentCount(int subdivisionsPerBlock, int maxSegments) {
        int clampedSub = Math.max(MIN_RENDER_SUBDIVISIONS_PER_BLOCK, Math.min(MAX_RENDER_SUBDIVISIONS_PER_BLOCK, subdivisionsPerBlock));
        int clampedMax = Math.max(MIN_RENDER_MAX_SEGMENTS, Math.min(MAX_RENDER_MAX_SEGMENTS, maxSegments));
        int desired = (int) Math.ceil(Math.max(1.0D, this.totalArcLength) * clampedSub);
        return Math.max(4, Math.min(clampedMax, desired));
    }

    public static int sanitizeMaxLength(int maxLength) {
        return Math.max(MIN_MAX_LENGTH, Math.min(MAX_MAX_LENGTH, maxLength));
    }

    public static int sanitizeSubdivisionsPerBlock(int subdivisions) {
        return Math.max(MIN_RENDER_SUBDIVISIONS_PER_BLOCK, Math.min(MAX_RENDER_SUBDIVISIONS_PER_BLOCK, subdivisions));
    }

    public static int sanitizeMaxRenderSegments(int maxSegments) {
        return Math.max(MIN_RENDER_MAX_SEGMENTS, Math.min(MAX_RENDER_MAX_SEGMENTS, maxSegments));
    }

    private static Vec3 lerpNormalized(Vec3 a, Vec3 b, double frac, Vec3 fallback) {
        Vec3 lerped = a.scale(1.0D - frac).add(b.scale(frac));
        double lenSq = lerped.lengthSqr();
        return lenSq > EPS * EPS ? lerped.scale(1.0D / Math.sqrt(lenSq)) : fallback;
    }
}
