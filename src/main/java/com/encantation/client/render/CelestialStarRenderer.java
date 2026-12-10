package com.encantation.client.render;

import com.encantation.Encantation;
import com.encantation.config.EncantationConfig;
import com.encantation.lighting.EndFlashState;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.Mth;
import net.minecraft.util.profiling.ProfilerFiller;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.List;

/**
 * Renders the real-world celestial sphere from the Yale Bright Star Catalog (BSC5)
 * as individual tangent-aligned square quads, oriented by configurable observer
 * latitude and longitude, with GPU-driven twinkling and intermittent fading.
 *
 * <p>Reused for both:</p>
 * <ul>
 *     <li><b>Overworld night sky</b>: physical blackbody spectral tints, horizon fade,
 *         normal observer coordinates and sidereal rotation.</li>
 *     <li><b>The End skybox replacement</b>: full 360° sphere in purple, pink, and rare blue
 *         shades at antipodal coordinates ({@code -latitude}, {@code longitude + 180°}) rotating
 *         in reverse, with per-star suppression/reappearance and exploding supernova End Flashes.</li>
 * </ul>
 *
 * <p>Stars are partitioned into 6 cube-face static VBOs (~1,500 quads each so Minecraft's global
 * sequential quad index buffer stays in 16-bit {@code SHORT} mode) and 96 Morton-ordered sky
 * patches culled on the CPU each frame against the horizon plane (Overworld) and 4 frustum side planes.</p>
 */
public final class CelestialStarRenderer extends SimplePreparableReloadListener<List<CelestialStarCatalog.StarEntry>> {
    public static final CelestialStarRenderer INSTANCE = new CelestialStarRenderer();
    public static final ResourceLocation SHADER_LOCATION =
            ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "celestial_stars");

    private static final float MAX_DT_SECONDS = 0.05F;
    // Matches celestial_stars.vsh below-horizon cutoff (-0.02 * STAR_SPHERE_RADIUS = -2.0) with margin.
    private static final float HORIZON_CULL_PLANE = -2.1F;
    // Conservative multiplier > sqrt(2) to enclose all 4 corners of every star quad in bounding spheres.
    private static final float QUAD_CORNER_PADDING = 1.45F;
    private static final int MAX_SPANS_PER_FACE = CelestialSphereMath.PATCHES_PER_FACE / 2;

    // Candidate selection constraints for exploding End Flash stars
    private static final float FLASH_CANDIDATE_MAX_MAG = 5.2F;
    private static final float FLASH_ISOLATION_COS = 0.9999756F; // cos(0.40 deg)
    private static final float FLASH_MIN_ALT_SIN = 0.25881904F;  // sin(15 deg)
    private static final float FLASH_MAX_ALT_SIN = 0.9659258F;   // sin(75 deg)
    private static final float FLASH_SEPARATION_COS = 0.9396926F; // cos(20 deg)

    @Nullable
    private static ShaderInstance shaderInstance;
    @Nullable
    private static ShaderUniforms shaderUniforms;

    private static volatile boolean configLoaded;
    private static volatile boolean cachedStarsEnabled = true;
    private static volatile boolean cachedEndSkyEnabled = true;
    private static volatile double cachedObserverLatitude = CelestialSphereMath.DEFAULT_LATITUDE;
    private static volatile double cachedObserverLongitude = CelestialSphereMath.DEFAULT_LONGITUDE;

    private volatile boolean meshDirty = true;
    private volatile boolean loadFailed;
    @Nullable
    private volatile List<CelestialStarCatalog.StarEntry> cachedCatalog;
    private volatile boolean hasStars;
    private volatile int catalogVersion;

    // 6 cube-face VBOs (~1.5k quads each) keep sharedSequentialQuad within 16-bit SHORT indices.
    // Built lazily per dimension on first render so Overworld-only or End-only sessions use half the VRAM.
    private final VertexBuffer[] faceBuffers = new VertexBuffer[CelestialSphereMath.CUBE_FACE_COUNT];
    private final VertexBuffer[] endFaceBuffers = new VertexBuffer[CelestialSphereMath.CUBE_FACE_COUNT];
    @Nullable
    private VertexBuffer moonOccluderBuffer;
    private boolean overworldBuffersUploaded;
    private boolean endBuffersUploaded;
    private final int[] faceStarts = new int[CelestialSphereMath.CUBE_FACE_COUNT];
    private final int[] faceEnds = new int[CelestialSphereMath.CUBE_FACE_COUNT];
    private final int[] faceIndexCounts = new int[CelestialSphereMath.CUBE_FACE_COUNT];
    private final float[] faceCenterX = new float[CelestialSphereMath.CUBE_FACE_COUNT];
    private final float[] faceCenterY = new float[CelestialSphereMath.CUBE_FACE_COUNT];
    private final float[] faceCenterZ = new float[CelestialSphereMath.CUBE_FACE_COUNT];
    private final float[] faceRadius = new float[CelestialSphereMath.CUBE_FACE_COUNT];

    // 96 Morton-ordered sky patches (16 per cube face) for fine CPU horizon + frustum culling.
    private final int[] patchIndexStart = new int[CelestialSphereMath.TOTAL_PATCH_COUNT];
    private final int[] patchIndexCount = new int[CelestialSphereMath.TOTAL_PATCH_COUNT];
    private final float[] patchCenterX = new float[CelestialSphereMath.TOTAL_PATCH_COUNT];
    private final float[] patchCenterY = new float[CelestialSphereMath.TOTAL_PATCH_COUNT];
    private final float[] patchCenterZ = new float[CelestialSphereMath.TOTAL_PATCH_COUNT];
    private final float[] patchRadius = new float[CelestialSphereMath.TOTAL_PATCH_COUNT];

    // Compact CPU catalog metadata for lazy mesh builds & deterministic End Flash star binding
    @Nullable
    private int[] sortedStarIndices;
    @Nullable
    private float[] starUnitCoords;
    @Nullable
    private float[] starHalfSizes;
    @Nullable
    private float[] starRolls;
    @Nullable
    private float[] starEndRgb;
    @Nullable
    private int[] flashCandidateIndices;
    @Nullable
    private int[] candidateSelectionScratch;

    private long lastFrameNanos;
    private float shimmerTimeSeconds;

    // Reusable per-frame scratch state (zero per-frame heap allocations).
    private final Matrix4f celestialRotationScratch = new Matrix4f();
    private final Matrix4f modelViewScratch = new Matrix4f();
    private final Matrix4f moonOccluderModelViewScratch = new Matrix4f();
    private final Matrix4f clipMatrixScratch = new Matrix4f();
    private final Vector3f horizonUpScratch = new Vector3f();
    private final Vector3f sunDirEqScratch = new Vector3f(0.0F, 0.0F, 1.0F);
    private final Vector3f selectionZenithScratch = new Vector3f();
    private final TwilightHorizonMath.MutableTwilightState twilightStateScratch =
            new TwilightHorizonMath.MutableTwilightState();
    private float twilightGlowSuppressionScratch;
    private final float[] frustumPlanesScratch = new float[16];
    private final int[] faceSpanCounts = new int[CelestialSphereMath.CUBE_FACE_COUNT];
    private final int[] spanStarts = new int[CelestialSphereMath.CUBE_FACE_COUNT * MAX_SPANS_PER_FACE];
    private final int[] spanCounts = new int[CelestialSphereMath.CUBE_FACE_COUNT * MAX_SPANS_PER_FACE];
    private final int[] faceDeadStarCountsScratch = new int[CelestialSphereMath.CUBE_FACE_COUNT];
    private final Matrix4f[][] faceDeadStarBlocksScratch = createFaceDeadStarBlocks();
    private final Matrix4f[] lastUploadedDeadBlocks = {
            new Matrix4f(), new Matrix4f(), new Matrix4f(), new Matrix4f()
    };
    private final boolean[] deadBlockUploadValid = new boolean[4];

    private CelestialStarRenderer() {
    }

    private static Matrix4f[][] createFaceDeadStarBlocks() {
        Matrix4f[][] blocks = new Matrix4f[CelestialSphereMath.CUBE_FACE_COUNT][4];
        for (int f = 0; f < CelestialSphereMath.CUBE_FACE_COUNT; f++) {
            for (int b = 0; b < 4; b++) {
                blocks[f][b] = new Matrix4f();
            }
        }
        return blocks;
    }

    public static void setShader(@Nullable ShaderInstance shader) {
        shaderInstance = shader;
        shaderUniforms = shader != null ? new ShaderUniforms(shader) : null;
        Arrays.fill(INSTANCE.deadBlockUploadValid, false);
    }

    public static boolean hasStars() {
        return INSTANCE.hasStars;
    }

    public static int getCatalogVersion() {
        return INSTANCE.catalogVersion;
    }

    public static void reloadConfig() {
        cachedStarsEnabled = EncantationConfig.getLocalRealCelestialStarsEnabled();
        cachedEndSkyEnabled = EncantationConfig.getLocalEndCelestialSkyEnabled();
        cachedObserverLatitude = EncantationConfig.getLocalObserverLatitude();
        cachedObserverLongitude = EncantationConfig.getLocalObserverLongitude();
        configLoaded = true;
    }

    private static void ensureConfigLoaded() {
        if (!configLoaded && EncantationConfig.SPEC.isLoaded()) {
            reloadConfig();
        }
    }

    public static boolean isEnabled() {
        ensureConfigLoaded();
        return cachedStarsEnabled;
    }

    public static boolean isEndSkyEnabled() {
        ensureConfigLoaded();
        return cachedEndSkyEnabled;
    }

    @Override
    @Nullable
    protected List<CelestialStarCatalog.StarEntry> prepare(ResourceManager resourceManager, ProfilerFiller profiler) {
        return CelestialStarCatalog.load(resourceManager);
    }

    @Override
    protected void apply(
            @Nullable List<CelestialStarCatalog.StarEntry> prepared,
            ResourceManager resourceManager,
            ProfilerFiller profiler
    ) {
        this.cachedCatalog = prepared;
        if (prepared == null || prepared.isEmpty()) {
            this.loadFailed = true;
            this.hasStars = false;
            this.meshDirty = false;
            return;
        }
        this.loadFailed = false;
        this.meshDirty = true;
        if (RenderSystem.isOnRenderThread()) {
            uploadStarMesh(prepared);
        }
    }

    public static void closeBuffer() {
        INSTANCE.releaseBuffer();
    }

    private void releaseBuffer() {
        for (int f = 0; f < CelestialSphereMath.CUBE_FACE_COUNT; f++) {
            if (this.faceBuffers[f] != null) {
                this.faceBuffers[f].close();
                this.faceBuffers[f] = null;
            }
            if (this.endFaceBuffers[f] != null) {
                this.endFaceBuffers[f].close();
                this.endFaceBuffers[f] = null;
            }
            this.faceStarts[f] = 0;
            this.faceEnds[f] = 0;
            this.faceIndexCounts[f] = 0;
        }
        if (this.moonOccluderBuffer != null) {
            this.moonOccluderBuffer.close();
            this.moonOccluderBuffer = null;
        }
        this.overworldBuffersUploaded = false;
        this.endBuffersUploaded = false;
        Arrays.fill(this.patchIndexCount, 0);
        Arrays.fill(this.deadBlockUploadValid, false);
        this.cachedCatalog = null;
        this.sortedStarIndices = null;
        this.starUnitCoords = null;
        this.starHalfSizes = null;
        this.starRolls = null;
        this.starEndRgb = null;
        this.flashCandidateIndices = null;
        this.candidateSelectionScratch = null;
        this.hasStars = false;
        this.catalogVersion++;
        this.meshDirty = true;
        this.loadFailed = false;
        this.lastFrameNanos = 0L;
    }

    /**
     * Computes The End's inverted, counter-rotating celestial rotation matrix.
     */
    public static void computeEndCelestialRotation(
            ClientLevel level,
            float partialTick,
            Matrix4f outRotation
    ) {
        ensureConfigLoaded();
        double endLat = CelestialSphereMath.oppositeLatitude(cachedObserverLatitude);
        double endLst = computeEndLocalSiderealTimeRadians(level, partialTick, cachedObserverLongitude);
        CelestialSphereMath.buildCelestialRotation(endLat, endLst, outRotation);
    }

    private static double computeOverworldLocalSiderealTimeRadians(
            ClientLevel level,
            float partialTick,
            double longitudeDeg
    ) {
        if (EncantationConfig.getLocalSmoothCelestialTimeEnabled()
                && level instanceof SmoothCelestialTimeAccess smoothTime) {
            return CelestialSphereMath.localSiderealTimeRadians(
                    smoothTime.encantation$getSmoothDayTimeWhole(partialTick),
                    smoothTime.encantation$getSmoothDayTimeFraction(partialTick),
                    longitudeDeg
            );
        }
        return CelestialSphereMath.localSiderealTimeRadians(level.getDayTime(), partialTick, longitudeDeg);
    }

    private static double computeEndLocalSiderealTimeRadians(
            ClientLevel level,
            float partialTick,
            double overworldLongitudeDeg
    ) {
        if (EncantationConfig.getLocalSmoothCelestialTimeEnabled()
                && level instanceof SmoothCelestialTimeAccess smoothTime) {
            return CelestialSphereMath.endLocalSiderealTimeRadians(
                    smoothTime.encantation$getSmoothDayTimeWhole(partialTick),
                    smoothTime.encantation$getSmoothDayTimeFraction(partialTick),
                    overworldLongitudeDeg
            );
        }
        return CelestialSphereMath.endLocalSiderealTimeRadians(level.getDayTime(), partialTick, overworldLongitudeDeg);
    }

    /**
     * Deterministically binds an active End flash slot to an isolated upper-hemisphere catalog star
     * on The End's inverted celestial dome, keeping simultaneous exploding stars well separated.
     */
    public static boolean bindEndFlashStar(
            ClientLevel level,
            EndFlashState state,
            EndFlashState.FlashSlot slot
    ) {
        return INSTANCE.bindEndFlashStarInternal(level, state, slot);
    }

    private boolean bindEndFlashStarInternal(
            ClientLevel level,
            EndFlashState state,
            EndFlashState.FlashSlot slot
    ) {
        int[] candidates = this.flashCandidateIndices;
        int[] scratch = this.candidateSelectionScratch;
        float[] units = this.starUnitCoords;
        float[] halfSizes = this.starHalfSizes;
        float[] rolls = this.starRolls;
        float[] endRgb = this.starEndRgb;
        if (!this.hasStars
                || candidates == null
                || scratch == null
                || units == null
                || halfSizes == null
                || rolls == null
                || endRgb == null
                || candidates.length == 0) {
            return false;
        }

        ensureConfigLoaded();
        double endLat = CelestialSphereMath.oppositeLatitude(cachedObserverLatitude);
        double endLst = computeEndLocalSiderealTimeRadians(level, 0.0F, cachedObserverLongitude);
        CelestialSphereMath.zenithInEquatorial(endLat, endLst, this.selectionZenithScratch);
        float zx = this.selectionZenithScratch.x;
        float zy = this.selectionZenithScratch.y;
        float zz = this.selectionZenithScratch.z;

        int chosen = pickCandidate(candidates, scratch, units, zx, zy, zz, state, true);
        if (chosen <= 0) {
            chosen = pickCandidate(candidates, scratch, units, zx, zy, zz, state, false);
        }
        if (chosen <= 0) {
            return false;
        }

        int starIdx = scratch[(int) Long.remainderUnsigned(slot.getFlashSeed(), chosen)];
        int base = starIdx * 3;
        slot.bindStar(
                starIdx,
                units[base],
                units[base + 1],
                units[base + 2],
                halfSizes[starIdx],
                rolls[starIdx],
                endRgb[base],
                endRgb[base + 1],
                endRgb[base + 2]
        );
        return true;
    }

    private static int pickCandidate(
            int[] candidates,
            int[] outValid,
            float[] units,
            float zx,
            float zy,
            float zz,
            EndFlashState state,
            boolean enforceSeparation
    ) {
        int validCount = 0;
        int slotCount = state.getSlotCount();
        for (int starIdx : candidates) {
            if (state.isStarSuppressed(starIdx)) {
                continue;
            }
            int base = starIdx * 3;
            float ux = units[base];
            float uy = units[base + 1];
            float uz = units[base + 2];

            float altSin = ux * zx + uy * zy + uz * zz;
            if (altSin < FLASH_MIN_ALT_SIN || altSin > FLASH_MAX_ALT_SIN) {
                continue;
            }

            if (enforceSeparation) {
                boolean tooClose = false;
                for (int s = 0; s < slotCount; s++) {
                    EndFlashState.FlashSlot other = state.getSlot(s);
                    if (!other.isScheduled() || !other.isStarBound()) {
                        continue;
                    }
                    float dot = ux * other.getUx() + uy * other.getUy() + uz * other.getUz();
                    if (dot > FLASH_SEPARATION_COS) {
                        tooClose = true;
                        break;
                    }
                }
                if (tooClose) {
                    continue;
                }
            }

            outValid[validCount++] = starIdx;
        }
        return validCount;
    }

    /**
     * Renders the Overworld real-world celestial starfield if enabled and ready.
     *
     * @return {@code true} if handled, {@code false} to fall back to vanilla stars.
     */
    public static boolean render(
            ClientLevel level,
            Matrix4f frustumMatrix,
            Matrix4f projectionMatrix,
            float partialTick,
            float vanillaStarBrightness,
            float bloodMoonIntensity
    ) {
        return INSTANCE.renderOverworldInternal(
                level,
                frustumMatrix,
                projectionMatrix,
                partialTick,
                vanillaStarBrightness,
                bloodMoonIntensity
        );
    }

    /**
     * Writes the Moon's opaque 8x8 central body into the depth buffer only (no color output)
     * strictly closer than the radius-100 star sphere so stars rendered afterward fail depth
     * testing behind the Moon while leaving the sky gradient and outer Moon halo untouched.
     *
     * @return {@code true} if the depth occluder was rendered and the caller should clear
     *         the depth buffer after drawing stars.
     */
    public static boolean drawMoonDepthOccluder(
            Matrix4f moonModelViewMatrix,
            Matrix4f projectionMatrix,
            ShaderInstance positionShader,
            float moonQuadSize
    ) {
        return INSTANCE.drawMoonDepthOccluderInternal(
                moonModelViewMatrix,
                projectionMatrix,
                positionShader,
                moonQuadSize
        );
    }

    private boolean drawMoonDepthOccluderInternal(
            Matrix4f moonModelViewMatrix,
            Matrix4f projectionMatrix,
            @Nullable ShaderInstance positionShader,
            float moonQuadSize
    ) {
        float halfSize = CelestialSphereMath.moonOccluderHalfSize(moonQuadSize);
        if (halfSize <= 0.0F || positionShader == null) {
            return false;
        }
        VertexBuffer buffer = ensureMoonOccluderBuffer();
        if (buffer == null) {
            return false;
        }

        this.moonOccluderModelViewScratch
                .set(moonModelViewMatrix)
                .translate(0.0F, CelestialSphereMath.moonOccluderY(), 0.0F)
                .scale(halfSize, 1.0F, halfSize);

        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.colorMask(false, false, false, false);
        RenderSystem.depthMask(true);
        try {
            buffer.bind();
            buffer.drawWithShader(this.moonOccluderModelViewScratch, projectionMatrix, positionShader);
        } finally {
            VertexBuffer.unbind();
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.depthMask(false);
        }
        return true;
    }

    @Nullable
    private VertexBuffer ensureMoonOccluderBuffer() {
        if (this.moonOccluderBuffer != null) {
            return this.moonOccluderBuffer;
        }
        BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        // Matches vanilla's front-facing CCW moon quad winding as viewed from the origin looking along -Y.
        builder.addVertex(-1.0F, 0.0F, 1.0F);
        builder.addVertex(1.0F, 0.0F, 1.0F);
        builder.addVertex(1.0F, 0.0F, -1.0F);
        builder.addVertex(-1.0F, 0.0F, -1.0F);
        MeshData mesh = builder.build();
        if (mesh == null) {
            return null;
        }
        VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
        buffer.bind();
        buffer.upload(mesh);
        VertexBuffer.unbind();
        this.moonOccluderBuffer = buffer;
        return buffer;
    }

    /**
     * Renders The End's inverted, counter-rotating purple/pink/rare-blue celestial dome
     * and any active exploding-star End Flashes.
     *
     * @return {@code true} if handled (caller should cancel vanilla's tiled End skybox),
     *         {@code false} to fall back to vanilla's End skybox.
     */
    public static boolean renderEndSky(
            ClientLevel level,
            Matrix4f frustumMatrix,
            Matrix4f projectionMatrix,
            float partialTick
    ) {
        return INSTANCE.renderEndSkyInternal(level, frustumMatrix, projectionMatrix, partialTick);
    }

    private boolean renderOverworldInternal(
            ClientLevel level,
            Matrix4f frustumMatrix,
            Matrix4f projectionMatrix,
            float partialTick,
            float vanillaStarBrightness,
            float bloodMoonIntensity
    ) {
        if (shaderInstance == null || shaderUniforms == null) {
            return false;
        }

        // Vanilla getStarBrightness peaks at 0.5 at midnight; normalize to [0, 1] so bright
        // catalog stars gleam crisply under additive blending while still fading with dusk/rain.
        float starVisibility = Mth.clamp(vanillaStarBrightness * 2.0F, 0.0F, 1.0F);
        if (starVisibility <= 0.001F) {
            return true;
        }

        Minecraft minecraft = Minecraft.getInstance();
        if (!ensureMeshReady(minecraft) || !ensureOverworldBuffersUploaded()) {
            return false;
        }
        advanceShimmerTime(minecraft);

        ensureConfigLoaded();
        double latitudeDeg = cachedObserverLatitude;
        double longitudeDeg = cachedObserverLongitude;
        double lstRadians = computeOverworldLocalSiderealTimeRadians(level, partialTick, longitudeDeg);

        CelestialSphereMath.buildCelestialRotation(latitudeDeg, lstRadians, this.celestialRotationScratch);
        this.modelViewScratch.set(frustumMatrix).mul(this.celestialRotationScratch);
        CelestialSphereMath.zenithInEquatorial(latitudeDeg, lstRadians, this.horizonUpScratch);

        if (TwilightHorizonRenderer.sampleTwilightState(level, partialTick, bloodMoonIntensity, this.twilightStateScratch)) {
            float sx = this.twilightStateScratch.sunDirX;
            float sy = this.twilightStateScratch.sunDirY;
            // Transform world-space sun direction (sx, sy, 0) into equatorial coordinates via R^T
            Matrix4f r = this.celestialRotationScratch;
            this.sunDirEqScratch.set(
                    r.m00() * sx + r.m01() * sy,
                    r.m10() * sx + r.m11() * sy,
                    r.m20() * sx + r.m21() * sy
            );
            this.twilightGlowSuppressionScratch =
                    TwilightHorizonMath.computeStarTwilightSuppression(this.twilightStateScratch);
        } else {
            this.sunDirEqScratch.set(this.horizonUpScratch);
            this.twilightGlowSuppressionScratch = 0.0F;
        }

        drawStarDome(minecraft, this.faceBuffers, projectionMatrix, starVisibility, true, bloodMoonIntensity, false);
        return true;
    }

    private boolean renderEndSkyInternal(
            ClientLevel level,
            Matrix4f frustumMatrix,
            Matrix4f projectionMatrix,
            float partialTick
    ) {
        float skyVisibility = EndFlashManager.getEndSkyVisibility(level, partialTick);
        if (skyVisibility <= 0.001F) {
            return true;
        }
        if (shaderInstance == null || shaderUniforms == null) {
            return false;
        }

        Minecraft minecraft = Minecraft.getInstance();
        if (!ensureMeshReady(minecraft) || !ensureEndBuffersUploaded()) {
            return false;
        }
        advanceShimmerTime(minecraft);

        computeEndCelestialRotation(level, partialTick, this.celestialRotationScratch);
        this.modelViewScratch.set(frustumMatrix).mul(this.celestialRotationScratch);
        this.twilightGlowSuppressionScratch = 0.0F;

        EndFlashManager.ensureActiveStarsBound(level);
        int totalDeadStars = EndFlashManager.packSuppressedStarsByFace(
                level,
                partialTick,
                this.faceDeadStarBlocksScratch,
                this.faceDeadStarCountsScratch
        );

        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(
                GlStateManager.SourceFactor.SRC_ALPHA,
                GlStateManager.DestFactor.ONE,
                GlStateManager.SourceFactor.ONE,
                GlStateManager.DestFactor.ZERO
        );
        RenderSystem.depthMask(false);
        FogRenderer.setupNoFog();
        try {
            drawStarDome(
                    minecraft,
                    this.endFaceBuffers,
                    projectionMatrix,
                    skyVisibility,
                    false,
                    0.0F,
                    totalDeadStars > 0
            );

            if (EndFlashManager.getClientSkySourceScale(level) > 0.0F) {
                EndFlashRenderer.renderExplodingStars(
                        this.modelViewScratch,
                        EndFlashManager.getState(),
                        partialTick
                );
            }
        } finally {
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.depthMask(true);
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
        }
        return true;
    }

    private boolean ensureMeshReady(Minecraft minecraft) {
        if (this.meshDirty && !this.loadFailed) {
            List<CelestialStarCatalog.StarEntry> prepared = this.cachedCatalog;
            if (prepared != null && !prepared.isEmpty()) {
                uploadStarMesh(prepared);
            } else {
                rebuildStarMesh(minecraft.getResourceManager());
            }
        }
        return this.hasStars;
    }

    private void advanceShimmerTime(Minecraft minecraft) {
        long nowNanos = System.nanoTime();
        if (this.lastFrameNanos != 0L && !minecraft.isPaused()) {
            float dtSeconds = Math.min((nowNanos - this.lastFrameNanos) * 1.0E-9F, MAX_DT_SECONDS);
            this.shimmerTimeSeconds += dtSeconds;
            if (this.shimmerTimeSeconds > 86400.0F) {
                this.shimmerTimeSeconds -= 86400.0F;
            }
        }
        this.lastFrameNanos = nowNanos;
    }

    private void drawStarDome(
            Minecraft minecraft,
            VertexBuffer[] buffers,
            Matrix4f projectionMatrix,
            float starVisibility,
            boolean horizonFadeEnabled,
            float bloodMoonIntensity,
            boolean hasPerFaceDeadStars
    ) {
        ShaderInstance shader = shaderInstance;
        ShaderUniforms uniforms = shaderUniforms;
        if (shader == null || uniforms == null) {
            return;
        }

        // Extract 4 frustum side planes (Left, Right, Bottom, Top) in equatorial mesh space.
        this.clipMatrixScratch.set(projectionMatrix).mul(this.modelViewScratch);
        CelestialSphereMath.extractFrustumSidePlanes(this.clipMatrixScratch, this.frustumPlanesScratch);

        float hx = this.horizonUpScratch.x;
        float hy = this.horizonUpScratch.y;
        float hz = this.horizonUpScratch.z;

        // Coarse face cull + fine 96-patch cull, merging contiguous visible patches into spans.
        int totalSpans = 0;
        for (int f = 0; f < CelestialSphereMath.CUBE_FACE_COUNT; f++) {
            this.faceSpanCounts[f] = 0;
            if (this.faceIndexCounts[f] == 0 || buffers[f] == null) {
                continue;
            }

            if (horizonFadeEnabled) {
                float faceAlt = this.faceCenterX[f] * hx + this.faceCenterY[f] * hy + this.faceCenterZ[f] * hz;
                if (faceAlt + this.faceRadius[f] < HORIZON_CULL_PLANE) {
                    continue;
                }
            }
            if (!CelestialSphereMath.isSphereInFrustumSidePlanes(
                    this.frustumPlanesScratch,
                    this.faceCenterX[f],
                    this.faceCenterY[f],
                    this.faceCenterZ[f],
                    this.faceRadius[f]
            )) {
                continue;
            }

            int spanBase = f * MAX_SPANS_PER_FACE;
            int spanCount = 0;
            int patchBase = f * CelestialSphereMath.PATCHES_PER_FACE;

            for (int p = 0; p < CelestialSphereMath.PATCHES_PER_FACE; p++) {
                int patchIdx = patchBase + p;
                int count = this.patchIndexCount[patchIdx];
                if (count == 0) {
                    continue;
                }

                if (horizonFadeEnabled) {
                    float patchAlt = this.patchCenterX[patchIdx] * hx
                            + this.patchCenterY[patchIdx] * hy
                            + this.patchCenterZ[patchIdx] * hz;
                    if (patchAlt + this.patchRadius[patchIdx] < HORIZON_CULL_PLANE) {
                        continue;
                    }
                }
                if (!CelestialSphereMath.isSphereInFrustumSidePlanes(
                        this.frustumPlanesScratch,
                        this.patchCenterX[patchIdx],
                        this.patchCenterY[patchIdx],
                        this.patchCenterZ[patchIdx],
                        this.patchRadius[patchIdx]
                )) {
                    continue;
                }

                int start = this.patchIndexStart[patchIdx];
                if (spanCount > 0) {
                    int prevIdx = spanBase + spanCount - 1;
                    if (this.spanStarts[prevIdx] + this.spanCounts[prevIdx] == start) {
                        this.spanCounts[prevIdx] += count;
                        continue;
                    }
                }
                int writeIdx = spanBase + spanCount;
                this.spanStarts[writeIdx] = start;
                this.spanCounts[writeIdx] = count;
                spanCount++;
            }

            this.faceSpanCounts[f] = spanCount;
            totalSpans += spanCount;
        }

        if (totalSpans == 0) {
            return;
        }

        if (uniforms.horizonUpEq != null) {
            uniforms.horizonUpEq.set(hx, hy, hz);
        }
        if (uniforms.starTime != null) {
            uniforms.starTime.set(this.shimmerTimeSeconds);
        }
        if (uniforms.starVisibility != null) {
            uniforms.starVisibility.set(CelestialSphereMath.scaleStarVisibility(starVisibility));
        }
        if (uniforms.horizonFadeEnabled != null) {
            uniforms.horizonFadeEnabled.set(horizonFadeEnabled ? 1.0F : 0.0F);
        }
        if (uniforms.bloodMoonIntensity != null) {
            uniforms.bloodMoonIntensity.set(Mth.clamp(bloodMoonIntensity, 0.0F, 1.0F));
        }
        if (uniforms.sunDirEq != null) {
            uniforms.sunDirEq.set(this.sunDirEqScratch.x, this.sunDirEqScratch.y, this.sunDirEqScratch.z);
        }
        if (uniforms.twilightGlowSuppression != null) {
            uniforms.twilightGlowSuppression.set(horizonFadeEnabled ? this.twilightGlowSuppressionScratch : 0.0F);
        }
        if (uniforms.deadStarCount != null) {
            uniforms.deadStarCount.set(0.0F);
        }

        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.AutoStorageIndexBuffer sequentialIndices = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS);
        int glMode = VertexFormat.Mode.QUADS.asGLMode;

        shader.setDefaultUniforms(VertexFormat.Mode.QUADS, this.modelViewScratch, projectionMatrix, minecraft.getWindow());
        shader.apply();
        int gpuDeadStarCount = 0;
        try {
            for (int f = 0; f < CelestialSphereMath.CUBE_FACE_COUNT; f++) {
                int spanCount = this.faceSpanCounts[f];
                if (spanCount == 0) {
                    continue;
                }
                VertexBuffer faceBuffer = buffers[f];
                if (faceBuffer == null) {
                    continue;
                }

                if (hasPerFaceDeadStars) {
                    int faceDeadCount = this.faceDeadStarCountsScratch[f];
                    if (faceDeadCount != gpuDeadStarCount) {
                        if (uniforms.deadStarCount != null) {
                            uniforms.deadStarCount.set((float) faceDeadCount);
                            uniforms.deadStarCount.upload();
                        }
                        gpuDeadStarCount = faceDeadCount;
                    }
                    if (faceDeadCount > 0) {
                        Matrix4f[] faceBlocks = this.faceDeadStarBlocksScratch[f];
                        uploadDeadStarBlockIfChanged(uniforms.deadStars0, 0, faceBlocks[0]);
                        if (faceDeadCount > 4) {
                            uploadDeadStarBlockIfChanged(uniforms.deadStars1, 1, faceBlocks[1]);
                        }
                        if (faceDeadCount > 8) {
                            uploadDeadStarBlockIfChanged(uniforms.deadStars2, 2, faceBlocks[2]);
                        }
                        if (faceDeadCount > 12) {
                            uploadDeadStarBlockIfChanged(uniforms.deadStars3, 3, faceBlocks[3]);
                        }
                    }
                }

                faceBuffer.bind();
                int faceIndices = this.faceIndexCounts[f];
                if (!sequentialIndices.hasStorage(faceIndices)) {
                    sequentialIndices.bind(faceIndices);
                }
                VertexFormat.IndexType indexType = sequentialIndices.type();
                int glIndexType = indexType.asGLType;
                long indexBytes = indexType.bytes;

                int spanBase = f * MAX_SPANS_PER_FACE;
                for (int s = 0; s < spanCount; s++) {
                    int idx = spanBase + s;
                    GlStateManager._drawElements(
                            glMode,
                            this.spanCounts[idx],
                            glIndexType,
                            (long) this.spanStarts[idx] * indexBytes
                    );
                }
            }
        } finally {
            VertexBuffer.unbind();
            shader.clear();
        }
    }

    private void uploadDeadStarBlockIfChanged(@Nullable Uniform uniform, int blockIndex, Matrix4f block) {
        if (uniform == null) {
            return;
        }
        if (this.deadBlockUploadValid[blockIndex] && this.lastUploadedDeadBlocks[blockIndex].equals(block)) {
            return;
        }
        uniform.set(block);
        uniform.upload();
        this.lastUploadedDeadBlocks[blockIndex].set(block);
        this.deadBlockUploadValid[blockIndex] = true;
    }

    private boolean ensureOverworldBuffersUploaded() {
        if (this.overworldBuffersUploaded) {
            return true;
        }
        this.overworldBuffersUploaded = uploadDimensionBuffers(this.faceBuffers, false);
        return this.overworldBuffersUploaded;
    }

    private boolean ensureEndBuffersUploaded() {
        if (this.endBuffersUploaded) {
            return true;
        }
        this.endBuffersUploaded = uploadDimensionBuffers(this.endFaceBuffers, true);
        return this.endBuffersUploaded;
    }

    private boolean uploadDimensionBuffers(VertexBuffer[] targetBuffers, boolean useEndPalette) {
        List<CelestialStarCatalog.StarEntry> stars = this.cachedCatalog;
        int[] sortedIndices = this.sortedStarIndices;
        float[] unitCoords = this.starUnitCoords;
        float[] halfSizes = this.starHalfSizes;
        float[] rolls = this.starRolls;
        float[] endRgb = this.starEndRgb;
        if (!this.hasStars
                || stars == null
                || sortedIndices == null
                || unitCoords == null
                || halfSizes == null
                || rolls == null
                || endRgb == null) {
            return false;
        }

        Tesselator tesselator = Tesselator.getInstance();
        Vector3f rightAxis = new Vector3f();
        Vector3f upAxis = new Vector3f();
        float[] rgbScratch = new float[3];
        boolean anyUploaded = false;

        for (int f = 0; f < CelestialSphereMath.CUBE_FACE_COUNT; f++) {
            int faceStart = this.faceStarts[f];
            int faceEnd = this.faceEnds[f];
            if (faceEnd <= faceStart) {
                continue;
            }
            MeshData mesh = buildFaceMesh(
                    tesselator, stars, sortedIndices, faceStart, faceEnd,
                    unitCoords, halfSizes, rolls, endRgb, rightAxis, upAxis, rgbScratch, useEndPalette
            );
            if (mesh == null) {
                continue;
            }
            if (targetBuffers[f] == null) {
                targetBuffers[f] = new VertexBuffer(VertexBuffer.Usage.STATIC);
            }
            targetBuffers[f].bind();
            targetBuffers[f].upload(mesh);
            anyUploaded = true;
        }
        VertexBuffer.unbind();
        return anyUploaded;
    }

    private void rebuildStarMesh(ResourceManager resourceManager) {
        List<CelestialStarCatalog.StarEntry> stars = CelestialStarCatalog.load(resourceManager);
        this.cachedCatalog = stars;
        if (stars == null || stars.isEmpty()) {
            this.meshDirty = false;
            this.loadFailed = true;
            this.hasStars = false;
            return;
        }
        uploadStarMesh(stars);
    }

    private void uploadStarMesh(List<CelestialStarCatalog.StarEntry> stars) {
        this.meshDirty = false;
        int count = stars.size();
        if (count == 0) {
            this.loadFailed = true;
            this.hasStars = false;
            return;
        }

        // Invalidate existing GPU VBOs so each dimension rebuilds lazily on next render
        this.overworldBuffersUploaded = false;
        this.endBuffersUploaded = false;
        Arrays.fill(this.deadBlockUploadValid, false);

        // Pass 1: compute equatorial unit vectors, half-sizes, rolls, End RGB, magnitudes, and O(N) counting-sort
        // by cube-map Morton key so faces and their 16 patches are strictly contiguous.
        float[] unitCoords = new float[count * 3];
        float[] magnitudes = new float[count];
        float[] halfSizes = new float[count];
        float[] rolls = new float[count];
        float[] endRgb = new float[count * 3];
        int[] keys = new int[count];
        int[] bucketOffsets = new int[CelestialSphereMath.SPATIAL_BUCKET_COUNT];
        int[] patchStarCounts = new int[CelestialSphereMath.TOTAL_PATCH_COUNT];
        Vector3f unitScratch = new Vector3f();
        float[] rgbScratch = new float[3];

        for (int i = 0; i < count; i++) {
            CelestialStarCatalog.StarEntry star = stars.get(i);
            CelestialSphereMath.equatorialToUnitVector(star.raDeg(), star.decDeg(), unitScratch);
            int base = i * 3;
            unitCoords[base] = unitScratch.x;
            unitCoords[base + 1] = unitScratch.y;
            unitCoords[base + 2] = unitScratch.z;
            float mag = star.magnitude();
            magnitudes[i] = mag;
            halfSizes[i] = CelestialSphereMath.starHalfSize(mag);
            rolls[i] = CelestialSphereMath.starPhase(i) * Mth.TWO_PI;
            CelestialSphereMath.endStarColor(star.kelvin(), i, rgbScratch);
            endRgb[base] = rgbScratch[0];
            endRgb[base + 1] = rgbScratch[1];
            endRgb[base + 2] = rgbScratch[2];

            int key = CelestialSphereMath.spatialSortKey(unitScratch.x, unitScratch.y, unitScratch.z);
            keys[i] = key;
            bucketOffsets[key]++;
            patchStarCounts[key >>> 4]++;
        }

        int running = 0;
        for (int b = 0; b < bucketOffsets.length; b++) {
            int c = bucketOffsets[b];
            bucketOffsets[b] = running;
            running += c;
        }

        int[] sortedIndices = new int[count];
        for (int i = 0; i < count; i++) {
            sortedIndices[bucketOffsets[keys[i]]++] = i;
        }

        boolean anyFaceHasStars = false;
        int cursor = 0;

        for (int f = 0; f < CelestialSphereMath.CUBE_FACE_COUNT; f++) {
            int faceStart = cursor;
            int patchBase = f * CelestialSphereMath.PATCHES_PER_FACE;
            for (int p = 0; p < CelestialSphereMath.PATCHES_PER_FACE; p++) {
                int patchIdx = patchBase + p;
                int patchStars = patchStarCounts[patchIdx];
                this.patchIndexStart[patchIdx] = (cursor - faceStart) * 6;
                this.patchIndexCount[patchIdx] = patchStars * 6;
                if (patchStars > 0) {
                    computeBoundingSphere(
                            sortedIndices,
                            cursor,
                            cursor + patchStars,
                            unitCoords,
                            halfSizes,
                            this.patchCenterX,
                            this.patchCenterY,
                            this.patchCenterZ,
                            this.patchRadius,
                            patchIdx
                    );
                } else {
                    this.patchRadius[patchIdx] = 0.0F;
                }
                cursor += patchStars;
            }

            int faceEnd = cursor;
            this.faceStarts[f] = faceStart;
            this.faceEnds[f] = faceEnd;
            int faceStars = faceEnd - faceStart;
            if (faceStars == 0) {
                this.faceIndexCounts[f] = 0;
                this.faceRadius[f] = 0.0F;
                continue;
            }

            computeBoundingSphere(
                    sortedIndices,
                    faceStart,
                    faceEnd,
                    unitCoords,
                    halfSizes,
                    this.faceCenterX,
                    this.faceCenterY,
                    this.faceCenterZ,
                    this.faceRadius,
                    f
            );

            this.faceIndexCounts[f] = faceStars * 6;
            anyFaceHasStars = true;
        }

        // O(N) 3D spatial voxel-grid isolation check across all cube faces (including seams)
        int[] candidates = CelestialSphereMath.findIsolatedBrightStarIndices(
                unitCoords,
                magnitudes,
                count,
                FLASH_CANDIDATE_MAX_MAG,
                FLASH_ISOLATION_COS
        );

        this.sortedStarIndices = sortedIndices;
        this.starUnitCoords = unitCoords;
        this.starHalfSizes = halfSizes;
        this.starRolls = rolls;
        this.starEndRgb = endRgb;
        this.flashCandidateIndices = candidates;
        this.candidateSelectionScratch = new int[Math.max(1, candidates.length)];

        this.hasStars = anyFaceHasStars;
        this.catalogVersion++;
        if (anyFaceHasStars) {
            Encantation.LOGGER.info(
                    "Prepared {} real celestial stars across {} cube faces ({} End flash candidates) from {}",
                    count,
                    CelestialSphereMath.CUBE_FACE_COUNT,
                    candidates.length,
                    CelestialStarCatalog.CATALOG_LOCATION
            );
        }
    }

    @Nullable
    private static MeshData buildFaceMesh(
            Tesselator tesselator,
            List<CelestialStarCatalog.StarEntry> stars,
            int[] sortedIndices,
            int faceStart,
            int faceEnd,
            float[] unitCoords,
            float[] halfSizes,
            float[] rolls,
            float[] endRgb,
            Vector3f rightAxis,
            Vector3f upAxis,
            float[] rgbScratch,
            boolean useEndPalette
    ) {
        BufferBuilder buffer = tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        for (int slot = faceStart; slot < faceEnd; slot++) {
            int origIdx = sortedIndices[slot];
            CelestialStarCatalog.StarEntry star = stars.get(origIdx);
            int base = origIdx * 3;
            float ux = unitCoords[base];
            float uy = unitCoords[base + 1];
            float uz = unitCoords[base + 2];

            float cx = ux * CelestialSphereMath.STAR_SPHERE_RADIUS;
            float cy = uy * CelestialSphereMath.STAR_SPHERE_RADIUS;
            float cz = uz * CelestialSphereMath.STAR_SPHERE_RADIUS;

            float halfSize = halfSizes[origIdx];
            float brightness = CelestialSphereMath.starBaseBrightness(star.magnitude());
            // Preserve original catalog index so every star keeps identical phase, roll, and dropout behavior
            float phase = CelestialSphereMath.starPhase(origIdx);
            float dropout = CelestialSphereMath.starDropoutSusceptibility(star.magnitude(), origIdx);

            CelestialSphereMath.buildStarTangentAxes(ux, uy, uz, rolls[origIdx], rightAxis, upAxis);

            float rx = rightAxis.x * halfSize;
            float ry = rightAxis.y * halfSize;
            float rz = rightAxis.z * halfSize;
            float upX = upAxis.x * halfSize;
            float upY = upAxis.y * halfSize;
            float upZ = upAxis.z * halfSize;

            float r;
            float g;
            float b;
            if (useEndPalette) {
                r = endRgb[base];
                g = endRgb[base + 1];
                b = endRgb[base + 2];
            } else {
                CelestialSphereMath.starColorFromKelvin(star.kelvin(), rgbScratch);
                r = rgbScratch[0];
                g = rgbScratch[1];
                b = rgbScratch[2];
            }

            buffer.addVertex(cx + rx - upX, cy + ry - upY, cz + rz - upZ)
                    .setUv(phase, dropout)
                    .setColor(r, g, b, brightness);
            buffer.addVertex(cx + rx + upX, cy + ry + upY, cz + rz + upZ)
                    .setUv(phase, dropout)
                    .setColor(r, g, b, brightness);
            buffer.addVertex(cx - rx + upX, cy - ry + upY, cz - rz + upZ)
                    .setUv(phase, dropout)
                    .setColor(r, g, b, brightness);
            buffer.addVertex(cx - rx - upX, cy - ry - upY, cz - rz - upZ)
                    .setUv(phase, dropout)
                    .setColor(r, g, b, brightness);
        }
        return buffer.build();
    }

    private static void computeBoundingSphere(
            int[] sortedIndices,
            int startSlot,
            int endSlot,
            float[] unitCoords,
            float[] halfSizes,
            float[] outCenterX,
            float[] outCenterY,
            float[] outCenterZ,
            float[] outRadius,
            int outIndex
    ) {
        int n = endSlot - startSlot;
        float sumX = 0.0F;
        float sumY = 0.0F;
        float sumZ = 0.0F;
        for (int slot = startSlot; slot < endSlot; slot++) {
            int base = sortedIndices[slot] * 3;
            sumX += unitCoords[base];
            sumY += unitCoords[base + 1];
            sumZ += unitCoords[base + 2];
        }
        float scale = CelestialSphereMath.STAR_SPHERE_RADIUS / n;
        float mx = sumX * scale;
        float my = sumY * scale;
        float mz = sumZ * scale;

        float maxRadius = 0.0F;
        for (int slot = startSlot; slot < endSlot; slot++) {
            int origIdx = sortedIndices[slot];
            int base = origIdx * 3;
            float dx = unitCoords[base] * CelestialSphereMath.STAR_SPHERE_RADIUS - mx;
            float dy = unitCoords[base + 1] * CelestialSphereMath.STAR_SPHERE_RADIUS - my;
            float dz = unitCoords[base + 2] * CelestialSphereMath.STAR_SPHERE_RADIUS - mz;
            float dist = (float) Math.sqrt((double) dx * dx + (double) dy * dy + (double) dz * dz)
                    + halfSizes[origIdx] * QUAD_CORNER_PADDING;
            if (dist > maxRadius) {
                maxRadius = dist;
            }
        }

        outCenterX[outIndex] = mx;
        outCenterY[outIndex] = my;
        outCenterZ[outIndex] = mz;
        outRadius[outIndex] = maxRadius;
    }

    private static final class ShaderUniforms {
        @Nullable final Uniform horizonUpEq;
        @Nullable final Uniform starTime;
        @Nullable final Uniform starVisibility;
        @Nullable final Uniform horizonFadeEnabled;
        @Nullable final Uniform bloodMoonIntensity;
        @Nullable final Uniform sunDirEq;
        @Nullable final Uniform twilightGlowSuppression;
        @Nullable final Uniform deadStarCount;
        @Nullable final Uniform deadStars0;
        @Nullable final Uniform deadStars1;
        @Nullable final Uniform deadStars2;
        @Nullable final Uniform deadStars3;

        private ShaderUniforms(ShaderInstance shader) {
            this.horizonUpEq = shader.getUniform("HorizonUpEq");
            this.starTime = shader.getUniform("StarTime");
            this.starVisibility = shader.getUniform("StarVisibility");
            this.horizonFadeEnabled = shader.getUniform("HorizonFadeEnabled");
            this.bloodMoonIntensity = shader.getUniform("BloodMoonIntensity");
            this.sunDirEq = shader.getUniform("SunDirEq");
            this.twilightGlowSuppression = shader.getUniform("TwilightGlowSuppression");
            this.deadStarCount = shader.getUniform("DeadStarCount");
            this.deadStars0 = shader.getUniform("DeadStars0");
            this.deadStars1 = shader.getUniform("DeadStars1");
            this.deadStars2 = shader.getUniform("DeadStars2");
            this.deadStars3 = shader.getUniform("DeadStars3");
        }
    }
}
