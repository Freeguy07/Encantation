package com.encantation.client.render;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import javax.annotation.Nullable;

/**
 * Lightweight, smoothed CPU sun-disk occlusion tracker for Overworld sunrise, sunset, and twilight glare.
 *
 * <p>Casts a 5-ray sun-disk cone (center plus 4 ~2 deg edge offsets) every 2 client ticks when Overworld
 * twilight is active and the sun is near or above the horizon, then smoothly interpolates visibility on the
 * render thread with a frame-rate-independent exponential filter (~0.14s time constant) latched once per
 * render frame so {@code twilight_horizon.fsh}, {@code horizon_depth_fog.fsh}, and {@code gradient_clouds.fsh}
 * always consume the exact same {@code SunVisibility} value within a frame.</p>
 */
public final class SunVisibilityTracker {
    private static final int SAMPLE_INTERVAL_TICKS = 2;
    private static final double TELEPORT_RESAMPLE_DIST_SQR = 16.0D;
    private static final float MAX_SMOOTH_DT_SECONDS = 0.10F;
    private static final double MIN_RAY_DISTANCE = 16.0D;

    private static final float[] SAMPLE_DIRS_SCRATCH =
            new float[TwilightHorizonMath.SUN_DISK_SAMPLE_COUNT * 3];

    @Nullable
    private static ClientLevel lastTrackedLevel;
    @Nullable
    private static ResourceKey<Level> lastTrackedDimension;
    private static boolean hasSample;
    private static int tickCounter;
    private static double lastSampleCamX;
    private static double lastSampleCamY;
    private static double lastSampleCamZ;

    private static float targetVisibility = 1.0F;
    private static float smoothedVisibility = 1.0F;
    private static long lastFrameNanos;

    private static boolean hasFrameCache;
    @Nullable
    private static ClientLevel cachedFrameLevel;
    private static long cachedFrameGameTime = Long.MIN_VALUE;
    private static int cachedFramePartialBits;

    private SunVisibilityTracker() {
    }

    public static void reset() {
        lastTrackedLevel = null;
        lastTrackedDimension = null;
        hasSample = false;
        tickCounter = 0;
        lastSampleCamX = 0.0D;
        lastSampleCamY = 0.0D;
        lastSampleCamZ = 0.0D;
        targetVisibility = 1.0F;
        smoothedVisibility = 1.0F;
        lastFrameNanos = 0L;
        invalidateFrameCache();
    }

    private static void invalidateFrameCache() {
        hasFrameCache = false;
        cachedFrameLevel = null;
        cachedFrameGameTime = Long.MIN_VALUE;
        cachedFramePartialBits = 0;
    }

    public static void onClientTick(
            @Nullable ClientLevel level,
            @Nullable Camera camera,
            float renderDistanceBlocks
    ) {
        invalidateFrameCache();
        if (level == null
                || camera == null
                || !TwilightHorizonRenderer.isEnabled()
                || !TwilightHorizonRenderer.isEligibleOverworld(level)) {
            reset();
            return;
        }
        resetIfDimensionChanged(level);

        float timeOfDay = level.getTimeOfDay(1.0F);
        float sunDirX = TwilightHorizonMath.sunDirX(timeOfDay);
        float sunDirY = TwilightHorizonMath.sunDirY(timeOfDay);

        if (sunDirY < TwilightHorizonMath.SUN_OCCLUSION_MIN_SUN_Y) {
            targetVisibility = 0.0F;
            if (!hasSample) {
                smoothedVisibility = 0.0F;
                hasSample = true;
            }
            return;
        }

        if (TwilightHorizonMath.twilightEnvelope(sunDirY) <= TwilightHorizonMath.ENVELOPE_ACTIVE_EPSILON) {
            // Outside the twilight window (midday): skip raycasts and keep default unobstructed state ready
            targetVisibility = 1.0F;
            smoothedVisibility = 1.0F;
            hasSample = false;
            tickCounter = 0;
            return;
        }

        Vec3 camPos = camera.getPosition();
        boolean movedFar = !hasSample || distanceSquared(camPos, lastSampleCamX, lastSampleCamY, lastSampleCamZ) > TELEPORT_RESAMPLE_DIST_SQR;
        if (!movedFar && (tickCounter++ % SAMPLE_INTERVAL_TICKS) != 0) {
            return;
        }

        sampleOcclusionRaycasts(level, camPos, sunDirX, sunDirY, renderDistanceBlocks, !hasSample);
    }

    /**
     * Returns the frame-latched, exponentially smoothed sun-disk visibility in {@code [0, 1]}.
     * Advances smoothing at most once per unique {@code (level, gameTime, partialTick)} frame so
     * all sky, depth-fog, and cloud passes in the same frame observe the exact same value.
     */
    public static float sampleSmoothedVisibility(@Nullable ClientLevel level, float partialTick) {
        if (level == null
                || !TwilightHorizonRenderer.isEnabled()
                || !TwilightHorizonRenderer.isEligibleOverworld(level)) {
            return 1.0F;
        }
        resetIfDimensionChanged(level);

        float clampedPartial = Mth.clamp(partialTick, 0.0F, 1.0F);
        long gameTime = level.getGameTime();
        int partialBits = Float.floatToRawIntBits(clampedPartial);
        if (hasFrameCache
                && cachedFrameLevel == level
                && cachedFrameGameTime == gameTime
                && cachedFramePartialBits == partialBits) {
            return smoothedVisibility;
        }

        float timeOfDay = level.getTimeOfDay(clampedPartial);
        float sunDirX = TwilightHorizonMath.sunDirX(timeOfDay);
        float sunDirY = TwilightHorizonMath.sunDirY(timeOfDay);

        if (sunDirY < TwilightHorizonMath.SUN_OCCLUSION_MIN_SUN_Y) {
            targetVisibility = 0.0F;
            if (!hasSample) {
                smoothedVisibility = 0.0F;
                hasSample = true;
            }
        } else if (!hasSample) {
            Minecraft minecraft = Minecraft.getInstance();
            Camera camera = minecraft.gameRenderer.getMainCamera();
            if (camera != null) {
                sampleOcclusionRaycasts(
                        level,
                        camera.getPosition(),
                        sunDirX,
                        sunDirY,
                        minecraft.gameRenderer.getRenderDistance(),
                        true
                );
            }
        }

        long nowNanos = System.nanoTime();
        float dtSeconds = 0.0F;
        Minecraft minecraft = Minecraft.getInstance();
        if (lastFrameNanos != 0L && !minecraft.isPaused()) {
            long elapsed = nowNanos - lastFrameNanos;
            if (elapsed > 0L) {
                dtSeconds = Math.min(elapsed * 1.0E-9F, MAX_SMOOTH_DT_SECONDS);
            }
        }
        lastFrameNanos = nowNanos;

        if (dtSeconds > 0.0F) {
            smoothedVisibility = TwilightHorizonMath.smoothSunVisibility(
                    smoothedVisibility,
                    targetVisibility,
                    dtSeconds,
                    TwilightHorizonMath.SUN_VISIBILITY_TIME_CONSTANT_SECONDS
            );
        }

        hasFrameCache = true;
        cachedFrameLevel = level;
        cachedFrameGameTime = gameTime;
        cachedFramePartialBits = partialBits;
        return smoothedVisibility;
    }

    private static void sampleOcclusionRaycasts(
            ClientLevel level,
            Vec3 start,
            float sunDirX,
            float sunDirY,
            float renderDistanceBlocks,
            boolean immediateSeed
    ) {
        double safeDist = Float.isFinite(renderDistanceBlocks) ? renderDistanceBlocks : 128.0D;
        double rayDist = Math.min(Math.max(safeDist, MIN_RAY_DISTANCE), TwilightHorizonMath.SUN_OCCLUSION_MAX_RAY_DISTANCE);

        TwilightHorizonMath.computeSunDiskSampleDirections(
                sunDirX,
                sunDirY,
                0.0F,
                TwilightHorizonMath.SUN_DISK_HALF_ANGLE_RAD,
                SAMPLE_DIRS_SCRATCH
        );

        int missCount = 0;
        for (int i = 0; i < TwilightHorizonMath.SUN_DISK_SAMPLE_COUNT; i++) {
            int base = i * 3;
            double dx = SAMPLE_DIRS_SCRATCH[base];
            double dy = SAMPLE_DIRS_SCRATCH[base + 1];
            double dz = SAMPLE_DIRS_SCRATCH[base + 2];
            Vec3 end = start.add(dx * rayDist, dy * rayDist, dz * rayDist);
            BlockHitResult hit = level.clip(new ClipContext(
                    start,
                    end,
                    ClipContext.Block.VISUAL,
                    ClipContext.Fluid.NONE,
                    CollisionContext.empty()
            ));
            if (hit.getType() == HitResult.Type.MISS) {
                missCount++;
            }
        }

        float rawTarget = missCount / (float) TwilightHorizonMath.SUN_DISK_SAMPLE_COUNT;
        targetVisibility = rawTarget;
        if (immediateSeed) {
            smoothedVisibility = rawTarget;
            lastFrameNanos = System.nanoTime();
        }
        hasSample = true;
        lastSampleCamX = start.x;
        lastSampleCamY = start.y;
        lastSampleCamZ = start.z;
    }

    private static void resetIfDimensionChanged(ClientLevel level) {
        ResourceKey<Level> dimension = level.dimension();
        if (level != lastTrackedLevel || dimension != lastTrackedDimension) {
            reset();
            lastTrackedLevel = level;
            lastTrackedDimension = dimension;
        }
    }

    private static double distanceSquared(Vec3 pos, double x, double y, double z) {
        double dx = pos.x - x;
        double dy = pos.y - y;
        double dz = pos.z - z;
        return dx * dx + dy * dy + dz * dz;
    }
}
