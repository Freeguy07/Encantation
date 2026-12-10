package com.encantation.client.render;

import com.encantation.config.EncantationConfig;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.joml.Vector3f;

import javax.annotation.Nullable;

/**
 * Lightweight, crevasse-safe Overworld underground sky occlusion tracker.
 *
 * <p>Updated every 2 client ticks (with immediate resampling on teleports/fast movement) and
 * smoothly interpolated once per render frame using asymmetric exponential smoothing. Exposes
 * {@link #getSkyVisibility()} and {@link #getCaveEnclosure()} so sky, cloud, and future cave-fog
 * passes share a single consistent enclosure signal without duplicating raycasts.</p>
 */
public final class CaveSkyOcclusionTracker {
    private static final int SAMPLE_INTERVAL_TICKS = 2;
    private static final double TELEPORT_RESAMPLE_DIST_SQR = 16.0D;
    private static final float MAX_SMOOTH_DT_SECONDS = 0.10F;
    private static final double LOADED_STEP_BLOCKS = 4.0D;

    private static final float[] PROBE_DIRS_SCRATCH = new float[CaveSkyOcclusionMath.PROBE_RAY_COUNT * 3];
    private static final BlockPos.MutableBlockPos SAMPLE_POS = new BlockPos.MutableBlockPos();

    @Nullable
    private static ClientLevel lastTrackedLevel;
    @Nullable
    private static ResourceKey<Level> lastTrackedDimension;
    private static boolean hasSample;
    private static int tickCounter;
    private static double lastSampleCamX;
    private static double lastSampleCamY;
    private static double lastSampleCamZ;

    private static float targetSkyVisibility = 1.0F;
    private static float smoothedSkyVisibility = 1.0F;
    private static long lastFrameNanos;

    private static boolean hasFrameCache;
    @Nullable
    private static ClientLevel cachedFrameLevel;
    private static long cachedFrameGameTime = Long.MIN_VALUE;
    private static int cachedFramePartialBits;

    private CaveSkyOcclusionTracker() {
    }

    public static void reset() {
        lastTrackedLevel = null;
        lastTrackedDimension = null;
        hasSample = false;
        tickCounter = 0;
        lastSampleCamX = 0.0D;
        lastSampleCamY = 0.0D;
        lastSampleCamZ = 0.0D;
        targetSkyVisibility = 1.0F;
        smoothedSkyVisibility = 1.0F;
        lastFrameNanos = 0L;
        invalidateFrameCache();
    }

    private static void invalidateFrameCache() {
        hasFrameCache = false;
        cachedFrameLevel = null;
        cachedFrameGameTime = Long.MIN_VALUE;
        cachedFramePartialBits = 0;
    }

    /**
     * Read-only getter returning the latest smoothed sky visibility in {@code [0.0F, 1.0F]}
     * ({@code 1.0F} = open sky, {@code 0.0F} = enclosed underground).
     */
    public static float getSkyVisibility() {
        if (!EncantationConfig.getLocalHideSkyInCavesEnabled()) {
            return 1.0F;
        }
        return smoothedSkyVisibility;
    }

    /**
     * Read-only getter returning the latest smoothed cave enclosure in {@code [0.0F, 1.0F]}
     * ({@code 0.0F} = open sky, {@code 1.0F} = enclosed underground) for future cave fog passes.
     */
    public static float getCaveEnclosure() {
        return CaveSkyOcclusionMath.caveEnclosure(getSkyVisibility());
    }

    public static boolean isEligibleOverworld(@Nullable ClientLevel level) {
        return level != null
                && level.dimension() == Level.OVERWORLD
                && level.effects().skyType() == DimensionSpecialEffects.SkyType.NORMAL;
    }

    public static void onClientTick(
            @Nullable ClientLevel level,
            @Nullable Camera camera,
            float renderDistanceBlocks
    ) {
        invalidateFrameCache();
        if (!EncantationConfig.getLocalHideSkyInCavesEnabled()
                || camera == null
                || !isEligibleOverworld(level)) {
            reset();
            return;
        }
        resetIfDimensionChanged(level);

        Vec3 camPos = camera.getPosition();
        boolean movedFar = !hasSample
                || distanceSquared(camPos, lastSampleCamX, lastSampleCamY, lastSampleCamZ) > TELEPORT_RESAMPLE_DIST_SQR;
        if (!movedFar && (tickCounter++ % SAMPLE_INTERVAL_TICKS) != 0) {
            return;
        }

        sampleEnclosure(level, camera, renderDistanceBlocks, !hasSample);
    }

    /**
     * Returns the frame-latched, asymmetrically smoothed Overworld sky visibility in {@code [0.0F, 1.0F]}.
     * Advances smoothing at most once per unique {@code (level, gameTime, partialTick)} render frame so
     * sky, twilight dome, stars, and clouds stay in exact lockstep.
     */
    public static float sampleSkyVisibility(@Nullable ClientLevel level, float partialTick) {
        if (!EncantationConfig.getLocalHideSkyInCavesEnabled() || !isEligibleOverworld(level)) {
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
            return smoothedSkyVisibility;
        }

        Minecraft minecraft = Minecraft.getInstance();
        if (!hasSample) {
            Camera camera = minecraft.gameRenderer.getMainCamera();
            if (camera != null) {
                sampleEnclosure(level, camera, minecraft.gameRenderer.getRenderDistance(), true);
            }
        }

        long nowNanos = System.nanoTime();
        float dtSeconds = 0.0F;
        if (lastFrameNanos != 0L && !minecraft.isPaused()) {
            long elapsed = nowNanos - lastFrameNanos;
            if (elapsed > 0L) {
                dtSeconds = Math.min(elapsed * 1.0E-9F, MAX_SMOOTH_DT_SECONDS);
            }
        }
        lastFrameNanos = nowNanos;

        if (dtSeconds > 0.0F) {
            smoothedSkyVisibility = CaveSkyOcclusionMath.smoothSkyVisibility(
                    smoothedSkyVisibility,
                    targetSkyVisibility,
                    dtSeconds
            );
        }

        hasFrameCache = true;
        cachedFrameLevel = level;
        cachedFrameGameTime = gameTime;
        cachedFramePartialBits = partialBits;
        return smoothedSkyVisibility;
    }

    private static void sampleEnclosure(
            ClientLevel level,
            Camera camera,
            float renderDistanceBlocks,
            boolean immediateSeed
    ) {
        Vec3 camPos = camera.getPosition();
        int camBlockX = Mth.floor(camPos.x);
        int camBlockY = Mth.floor(camPos.y);
        int camBlockZ = Mth.floor(camPos.z);
        int camChunkX = SectionPos.blockToSectionCoord(camBlockX);
        int camChunkZ = SectionPos.blockToSectionCoord(camBlockZ);

        // If the camera's own chunk is not yet loaded, keep sky visible to avoid false blanking on join/teleport.
        if (!level.hasChunk(camChunkX, camChunkZ)) {
            commitSample(1.0F, camPos, immediateSeed);
            return;
        }

        // Surface fast path (zero raycasts): high local sky light, direct sky view, or at/near MOTION_BLOCKING_NO_LEAVES
        // heightmap (protects dense Dark Oak, Jungle, and modded forest canopies).
        SAMPLE_POS.set(camBlockX, camBlockY, camBlockZ);
        int camSkyLight = level.getBrightness(LightLayer.SKY, SAMPLE_POS);
        boolean camCanSeeSky = level.canSeeSky(SAMPLE_POS);

        SAMPLE_POS.set(camBlockX, camBlockY + 1, camBlockZ);
        int aboveSkyLight = level.getBrightness(LightLayer.SKY, SAMPLE_POS);
        boolean aboveCanSeeSky = level.canSeeSky(SAMPLE_POS);

        int camSurfaceY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, camBlockX, camBlockZ);
        if (CaveSkyOcclusionMath.isSurfaceFastPathOpen(
                camPos.y,
                camSurfaceY,
                camSkyLight,
                aboveSkyLight,
                camCanSeeSky,
                aboveCanSeeSky
        )) {
            commitSample(1.0F, camPos, immediateSeed);
            return;
        }

        // Low local sky light below surface: probe 9 crevasse/cave-mouth rays using ClipContext.Block.VISUAL
        // (passes through glass blocks/panes while still hitting visually culled solid cave roofs).
        Vector3f look = camera.getLookVector();
        CaveSkyOcclusionMath.buildProbeDirections(look.x, look.y, look.z, PROBE_DIRS_SCRATCH);

        double rayDist = CaveSkyOcclusionMath.resolveProbeDistance(renderDistanceBlocks);
        int maxBuildHeight = level.getMaxBuildHeight();
        int openUpwardRays = 0;
        int openLookRays = 0;

        for (int i = 0; i < CaveSkyOcclusionMath.PROBE_RAY_COUNT; i++) {
            int base = i * 3;
            double dx = PROBE_DIRS_SCRATCH[base];
            double dy = PROBE_DIRS_SCRATCH[base + 1];
            double dz = PROBE_DIRS_SCRATCH[base + 2];

            if (probeRayOpenToSky(level, camPos, dx, dy, dz, rayDist, maxBuildHeight)) {
                if (i < CaveSkyOcclusionMath.UPWARD_PROBE_COUNT) {
                    openUpwardRays++;
                } else {
                    openLookRays++;
                }
                // Any single open ray yields target = 1.0F; stop early to save CPU.
                break;
            }
        }

        float rawTarget = CaveSkyOcclusionMath.computeTargetSkyVisibility(openUpwardRays, openLookRays);
        commitSample(rawTarget, camPos, immediateSeed);
    }

    private static boolean probeRayOpenToSky(
            ClientLevel level,
            Vec3 start,
            double dx,
            double dy,
            double dz,
            double rayDist,
            int maxBuildHeight
    ) {
        Vec3 end = start.add(dx * rayDist, dy * rayDist, dz * rayDist);
        BlockHitResult hit = level.clip(new ClipContext(
                start,
                end,
                ClipContext.Block.VISUAL,
                ClipContext.Fluid.NONE,
                CollisionContext.empty()
        ));
        boolean hitBlock = hit.getType() == HitResult.Type.BLOCK;
        double tEnd = hitBlock ? start.distanceTo(hit.getLocation()) : rayDist;

        // Clamp strictly within loaded chunks so EmptyLevelChunk's minBuildHeight (-64) never causes false escapes.
        double tLoaded = findLastLoadedDistance(level, start, dx, dy, dz, tEnd);
        double lastX = start.x + dx * tLoaded;
        double lastY = start.y + dy * tLoaded;
        double lastZ = start.z + dz * tLoaded;
        int lastBlockX = Mth.floor(lastX);
        int lastBlockZ = Mth.floor(lastZ);
        int surfaceHeightAtLastLoaded = level.hasChunk(
                SectionPos.blockToSectionCoord(lastBlockX),
                SectionPos.blockToSectionCoord(lastBlockZ)
        )
                ? level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, lastBlockX, lastBlockZ)
                : maxBuildHeight;

        // Sample 4 points along the unobstructed loaded segment (0.25, 0.50, 0.75, and tLoaded - 0.5)
        // so narrow ravine/crevasse slits and sunlit air right outside glass windows are never missed.
        int maxSkyLight = 0;
        boolean canSeeSky = false;
        double nearEndT = Math.max(0.0D, tLoaded - 0.5D);

        for (int s = 0; s < 4; s++) {
            double tSample;
            if (s == 0) {
                tSample = nearEndT;
            } else if (s == 1) {
                tSample = tLoaded * 0.50D;
            } else if (s == 2) {
                tSample = tLoaded * 0.75D;
            } else {
                tSample = tLoaded * 0.25D;
            }
            int bx = Mth.floor(start.x + dx * tSample);
            int by = Mth.floor(start.y + dy * tSample);
            int bz = Mth.floor(start.z + dz * tSample);
            if (!level.hasChunk(SectionPos.blockToSectionCoord(bx), SectionPos.blockToSectionCoord(bz))) {
                continue;
            }
            SAMPLE_POS.set(bx, by, bz);
            if (level.canSeeSky(SAMPLE_POS)) {
                canSeeSky = true;
                maxSkyLight = 15;
                break;
            }
            int skyLight = level.getBrightness(LightLayer.SKY, SAMPLE_POS);
            if (skyLight > maxSkyLight) {
                maxSkyLight = skyLight;
                if (maxSkyLight >= CaveSkyOcclusionMath.RAY_SAMPLE_SKY_LIGHT_THRESHOLD) {
                    break;
                }
            }
        }

        return CaveSkyOcclusionMath.isRayOpenToSky(
                hitBlock,
                lastY,
                surfaceHeightAtLastLoaded,
                maxBuildHeight,
                maxSkyLight,
                canSeeSky
        );
    }

    /**
     * Finds the furthest distance {@code tLoaded in [0, tEnd]} along the ray whose column is loaded.
     * Fast-paths immediately when the endpoint chunk is already loaded (the common case for normal
     * render distances and all block hits).
     */
    private static double findLastLoadedDistance(
            ClientLevel level,
            Vec3 start,
            double dx,
            double dy,
            double dz,
            double tEnd
    ) {
        if (tEnd <= 0.0D) {
            return 0.0D;
        }
        int endBlockX = Mth.floor(start.x + dx * tEnd);
        int endBlockZ = Mth.floor(start.z + dz * tEnd);
        if (level.hasChunk(SectionPos.blockToSectionCoord(endBlockX), SectionPos.blockToSectionCoord(endBlockZ))) {
            return tEnd;
        }

        double lastLoaded = 0.0D;
        double t = LOADED_STEP_BLOCKS;
        while (t < tEnd) {
            int bx = Mth.floor(start.x + dx * t);
            int bz = Mth.floor(start.z + dz * t);
            if (!level.hasChunk(SectionPos.blockToSectionCoord(bx), SectionPos.blockToSectionCoord(bz))) {
                // Binary-refine within the final 4-block interval for an accurate loaded boundary.
                double lo = lastLoaded;
                double hi = t;
                for (int iter = 0; iter < 3; iter++) {
                    double mid = (lo + hi) * 0.5D;
                    int mbx = Mth.floor(start.x + dx * mid);
                    int mbz = Mth.floor(start.z + dz * mid);
                    if (level.hasChunk(SectionPos.blockToSectionCoord(mbx), SectionPos.blockToSectionCoord(mbz))) {
                        lo = mid;
                    } else {
                        hi = mid;
                    }
                }
                return lo;
            }
            lastLoaded = t;
            t += LOADED_STEP_BLOCKS;
        }
        return lastLoaded;
    }

    private static void commitSample(float rawTarget, Vec3 camPos, boolean immediateSeed) {
        targetSkyVisibility = rawTarget;
        if (immediateSeed) {
            smoothedSkyVisibility = rawTarget;
            lastFrameNanos = System.nanoTime();
        }
        hasSample = true;
        lastSampleCamX = camPos.x;
        lastSampleCamY = camPos.y;
        lastSampleCamZ = camPos.z;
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
