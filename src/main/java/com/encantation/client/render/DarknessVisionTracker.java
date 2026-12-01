package com.encantation.client.render;

import com.encantation.bloodmoon.BloodMoonManager;
import com.encantation.config.EncantationConfig;
import com.encantation.lighting.DarknessVisionMath;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/**
 * Tracks client-side human eye adaptation and computes scotopic darkness color suppression
 * strength ({@code [0.0, 1.0]}) once per rendered world frame.
 *
 * <p>Meters effective scene luminance entirely on CPU (zero GPU readback stalls) using an
 * allocation-free {@code 2x2x2} trilinear camera light probe combined with an occlusion-checked
 * forward look sample, dimension ambient lighting, moon phase, lightning/End flashes,
 * Night Vision / Conduit Power, and Warden Darkness.</p>
 */
public final class DarknessVisionTracker {
    private static final float FORWARD_SAMPLE_WEIGHT = 0.25F;
    private static final double FORWARD_MID_DISTANCE = 1.25D;
    private static final double FORWARD_FAR_DISTANCE = 2.50D;
    private static final double PROBE_POS_EPSILON_SQ = 0.15D * 0.15D;
    private static final float PROBE_LOOK_DOT_THRESHOLD = 0.998F;

    private static volatile boolean enabled = EncantationConfig.getLocalDarknessColorSuppressionEnabled();
    private static volatile boolean pendingReset;

    private static final DarknessVisionMath.AdaptationState ADAPTATION_STATE =
            new DarknessVisionMath.AdaptationState();
    private static final BlockPos.MutableBlockPos SAMPLE_POS = new BlockPos.MutableBlockPos();
    private static final float[] LOCAL_LIGHT_OUT = new float[2];

    @Nullable
    private static ClientLevel lastTrackedLevel;
    @Nullable
    private static ResourceKey<Level> lastTrackedDimension;
    private static long lastFrameNanos;
    private static float uploadedCaveShadowHeadroom;

    private static boolean hasCachedLightProbe;
    private static long lastProbeGameTime;
    private static double lastProbeCamX;
    private static double lastProbeCamY;
    private static double lastProbeCamZ;
    private static float lastProbeLookX;
    private static float lastProbeLookY;
    private static float lastProbeLookZ;
    private static float cachedSkyLight;
    private static float cachedBlockLight;

    private DarknessVisionTracker() {
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static void setUploadedCaveShadowHeadroom(float headroom) {
        uploadedCaveShadowHeadroom = Float.isFinite(headroom)
                ? Math.max(0.0F, Math.min(1.0F, headroom))
                : 0.0F;
    }

    public static float getUploadedCaveShadowHeadroom() {
        return enabled ? uploadedCaveShadowHeadroom : 0.0F;
    }

    public static void reloadConfig() {
        boolean next = EncantationConfig.getLocalDarknessColorSuppressionEnabled();
        enabled = next;
        if (!next) {
            pendingReset = true;
        }
    }

    public static void reset() {
        pendingReset = true;
    }

    /**
     * Advances eye adaptation for the current rendered frame and returns the scotopic suppression
     * factor in {@code [0.0, 1.0]}. Always returns {@code 0.0} when disabled or outside world rendering.
     */
    public static float updateAndGetSuppression(
            @Nullable Minecraft minecraft,
            boolean renderLevel,
            float partialTick
    ) {
        if (pendingReset) {
            pendingReset = false;
            resetRenderThreadState();
        }

        if (!enabled || minecraft == null || !renderLevel || minecraft.level == null) {
            resetRenderThreadState();
            return 0.0F;
        }

        ClientLevel level = minecraft.level;
        ResourceKey<Level> dimension = level.dimension();
        if (level != lastTrackedLevel || dimension != lastTrackedDimension) {
            resetRenderThreadState();
            lastTrackedLevel = level;
            lastTrackedDimension = dimension;
        }

        long nowNanos = System.nanoTime();
        if (minecraft.isPaused()) {
            lastFrameNanos = nowNanos;
            return ADAPTATION_STATE.getRodEngagement();
        }

        float deltaSeconds = lastFrameNanos == 0L
                ? (1.0F / 60.0F)
                : (float) ((nowNanos - lastFrameNanos) * 1.0E-9D);
        lastFrameNanos = nowNanos;

        Camera camera = minecraft.gameRenderer.getMainCamera();
        if (camera == null) {
            return ADAPTATION_STATE.getRodEngagement();
        }

        float clampedPartial = Mth.clamp(partialTick, 0.0F, 1.0F);
        float sceneLuminance = meterSceneLuminance(minecraft, level, camera, clampedPartial);
        return DarknessVisionMath.stepAdaptation(ADAPTATION_STATE, sceneLuminance, deltaSeconds);
    }

    private static float meterSceneLuminance(
            Minecraft minecraft,
            ClientLevel level,
            Camera camera,
            float partialTick
    ) {
        boolean hasSkyLight = level.dimensionType().hasSkyLight();
        Vec3 camPos = camera.getPosition();
        Vector3f look = camera.getLookVector();
        long gameTime = level.getGameTime();

        boolean needsProbe = !hasCachedLightProbe || gameTime != lastProbeGameTime;
        if (!needsProbe) {
            double dx = camPos.x - lastProbeCamX;
            double dy = camPos.y - lastProbeCamY;
            double dz = camPos.z - lastProbeCamZ;
            float lookDot = look.x * lastProbeLookX + look.y * lastProbeLookY + look.z * lastProbeLookZ;
            needsProbe = (dx * dx + dy * dy + dz * dz) > PROBE_POS_EPSILON_SQ
                    || lookDot < PROBE_LOOK_DOT_THRESHOLD;
        }

        float skyLight;
        float blockLight;
        if (needsProbe) {
            sampleTrilinearLight(level, camPos, hasSkyLight, LOCAL_LIGHT_OUT);
            skyLight = LOCAL_LIGHT_OUT[0];
            blockLight = LOCAL_LIGHT_OUT[1];

            // Blend a forward look sample (~2.5 blocks ahead) when unoccluded so gazing toward a nearby
            // torch or sunlit cave opening nudges light adaptation naturally without peeking through walls.
            int maxLight = level.getMaxLightLevel();
            int midX = Mth.floor(camPos.x + look.x * FORWARD_MID_DISTANCE);
            int midY = Mth.floor(camPos.y + look.y * FORWARD_MID_DISTANCE);
            int midZ = Mth.floor(camPos.z + look.z * FORWARD_MID_DISTANCE);
            SAMPLE_POS.set(midX, midY, midZ);
            if (level.getBlockState(SAMPLE_POS).getLightBlock(level, SAMPLE_POS) < maxLight) {
                int farX = Mth.floor(camPos.x + look.x * FORWARD_FAR_DISTANCE);
                int farY = Mth.floor(camPos.y + look.y * FORWARD_FAR_DISTANCE);
                int farZ = Mth.floor(camPos.z + look.z * FORWARD_FAR_DISTANCE);
                SAMPLE_POS.set(farX, farY, farZ);
                if (level.getBlockState(SAMPLE_POS).getLightBlock(level, SAMPLE_POS) < maxLight) {
                    if (hasSkyLight) {
                        float farSky = level.getBrightness(LightLayer.SKY, SAMPLE_POS);
                        skyLight = skyLight + (farSky - skyLight) * FORWARD_SAMPLE_WEIGHT;
                    }
                    float farBlock = level.getBrightness(LightLayer.BLOCK, SAMPLE_POS);
                    blockLight = blockLight + (farBlock - blockLight) * FORWARD_SAMPLE_WEIGHT;
                }
            }

            cachedSkyLight = skyLight;
            cachedBlockLight = blockLight;
            lastProbeGameTime = gameTime;
            lastProbeCamX = camPos.x;
            lastProbeCamY = camPos.y;
            lastProbeCamZ = camPos.z;
            lastProbeLookX = look.x;
            lastProbeLookY = look.y;
            lastProbeLookZ = look.z;
            hasCachedLightProbe = true;
        } else {
            skyLight = cachedSkyLight;
            blockLight = cachedBlockLight;
        }

        float skyBrightness = 0.0F;
        if (hasSkyLight) {
            if (level.getSkyFlashTime() > 0) {
                skyBrightness = 1.0F;
            } else {
                float bloodMoonIntensity = BloodMoonManager.getClientIntensity(level, partialTick);
                float nightScale = MoonPhaseLightHelper.getClientNightScale(level, partialTick, bloodMoonIntensity);
                skyBrightness = level.getSkyDarken(partialTick) * nightScale;
            }
        }

        ResourceKey<Level> dimension = level.dimension();
        boolean isOverworld = dimension == Level.OVERWORLD;
        boolean isNether = dimension == Level.NETHER;
        boolean isEnd = dimension == Level.END;

        float dimensionAmbientLuma = DarknessVisionMath.resolveDimensionAmbientLuma(
                isOverworld,
                isNether,
                isEnd,
                DimensionLightingConfig.isPitchBlackCavesEnabled(),
                DimensionLightingConfig.isDarkMaroonNetherEnabled(),
                DimensionLightingConfig.isPitchBlackEndEnabled(),
                level.dimensionType().ambientLight()
        );

        float endFlashWorldIntensity = isEnd
                ? EndFlashManager.getClientWorldLightIntensity(level, partialTick)
                : 0.0F;

        float nightVisionScale = 0.0F;
        LocalPlayer player = minecraft.player;
        if (player != null) {
            if (player.hasEffect(MobEffects.NIGHT_VISION)) {
                nightVisionScale = GameRenderer.getNightVisionScale(player, partialTick);
            } else {
                float waterVision = player.getWaterVision();
                if (waterVision > 0.0F && player.hasEffect(MobEffects.CONDUIT_POWER)) {
                    nightVisionScale = waterVision;
                }
            }
        }

        float darkenWorldAmount = minecraft.gameRenderer.getDarkenWorldAmount(partialTick);

        return DarknessVisionMath.computeSceneLuminance(
                skyLight,
                skyBrightness,
                hasSkyLight,
                blockLight,
                dimensionAmbientLuma,
                endFlashWorldIntensity,
                nightVisionScale,
                darkenWorldAmount
        );
    }

    private static void sampleTrilinearLight(
            ClientLevel level,
            Vec3 camPos,
            boolean hasSkyLight,
            float[] outSkyBlock
    ) {
        double sx = camPos.x - 0.5D;
        double sy = camPos.y - 0.5D;
        double sz = camPos.z - 0.5D;

        int x0 = Mth.floor(sx);
        int y0 = Mth.floor(sy);
        int z0 = Mth.floor(sz);

        double fx = sx - x0;
        double fy = sy - y0;
        double fz = sz - z0;

        int maxLight = level.getMaxLightLevel();
        double skySum = 0.0D;
        double blockSum = 0.0D;
        double weightSum = 0.0D;

        for (int dx = 0; dx <= 1; dx++) {
            double wx = dx == 0 ? (1.0D - fx) : fx;
            int px = x0 + dx;
            for (int dy = 0; dy <= 1; dy++) {
                double wxy = wx * (dy == 0 ? (1.0D - fy) : fy);
                int py = y0 + dy;
                for (int dz = 0; dz <= 1; dz++) {
                    double w = wxy * (dz == 0 ? (1.0D - fz) : fz);
                    if (w <= 0.0D) {
                        continue;
                    }
                    SAMPLE_POS.set(px, py, z0 + dz);
                    BlockState state = level.getBlockState(SAMPLE_POS);
                    if (state.getLightBlock(level, SAMPLE_POS) >= maxLight) {
                        continue;
                    }
                    if (hasSkyLight) {
                        skySum += w * level.getBrightness(LightLayer.SKY, SAMPLE_POS);
                    }
                    blockSum += w * level.getBrightness(LightLayer.BLOCK, SAMPLE_POS);
                    weightSum += w;
                }
            }
        }

        if (weightSum > 1.0E-6D) {
            outSkyBlock[0] = hasSkyLight ? (float) (skySum / weightSum) : 0.0F;
            outSkyBlock[1] = (float) (blockSum / weightSum);
        } else {
            SAMPLE_POS.set(Mth.floor(camPos.x), Mth.floor(camPos.y), Mth.floor(camPos.z));
            outSkyBlock[0] = hasSkyLight ? level.getBrightness(LightLayer.SKY, SAMPLE_POS) : 0.0F;
            outSkyBlock[1] = level.getBrightness(LightLayer.BLOCK, SAMPLE_POS);
        }
    }

    private static void resetRenderThreadState() {
        lastTrackedLevel = null;
        lastTrackedDimension = null;
        lastFrameNanos = 0L;
        uploadedCaveShadowHeadroom = 0.0F;
        hasCachedLightProbe = false;
        cachedSkyLight = 0.0F;
        cachedBlockLight = 0.0F;
        ADAPTATION_STATE.reset();
    }
}
