package com.encantation.client.render;

import com.encantation.Encantation;
import com.encantation.config.EncantationConfig;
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
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.Mth;
import net.minecraft.util.profiling.ProfilerFiller;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.List;

/**
 * Renders the real-world celestial sphere from the Yale Bright Star Catalog (BSC5)
 * as individual tangent-aligned square quads, oriented by configurable observer
 * latitude and longitude, with GPU-driven twinkling and intermittent fading.
 *
 * <p>Stars are partitioned into 6 cube-face static VBOs (~1,500 quads each so Minecraft's global
 * sequential quad index buffer stays in 16-bit {@code SHORT} mode) and 96 Morton-ordered sky
 * patches culled on the CPU each frame against the horizon plane and 4 frustum side planes.</p>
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

    @Nullable
    private static ShaderInstance shaderInstance;
    @Nullable
    private static ShaderUniforms shaderUniforms;

    private static volatile boolean configLoaded;
    private static volatile boolean cachedStarsEnabled = true;
    private static volatile double cachedObserverLatitude = 49.9935D;
    private static volatile double cachedObserverLongitude = 36.2304D;

    private volatile boolean meshDirty = true;
    private volatile boolean loadFailed;
    @Nullable
    private volatile List<CelestialStarCatalog.StarEntry> cachedCatalog;
    private boolean hasStars;

    // 6 cube-face VBOs (~1.5k quads each) keep sharedSequentialQuad within 16-bit SHORT indices.
    private final VertexBuffer[] faceBuffers = new VertexBuffer[CelestialSphereMath.CUBE_FACE_COUNT];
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

    private long lastFrameNanos;
    private float shimmerTimeSeconds;

    // Reusable per-frame scratch state (zero per-frame heap allocations).
    private final Matrix4f celestialRotationScratch = new Matrix4f();
    private final Matrix4f modelViewScratch = new Matrix4f();
    private final Matrix4f clipMatrixScratch = new Matrix4f();
    private final Vector3f horizonUpScratch = new Vector3f();
    private final float[] frustumPlanesScratch = new float[16];
    private final int[] faceSpanCounts = new int[CelestialSphereMath.CUBE_FACE_COUNT];
    private final int[] spanStarts = new int[CelestialSphereMath.CUBE_FACE_COUNT * MAX_SPANS_PER_FACE];
    private final int[] spanCounts = new int[CelestialSphereMath.CUBE_FACE_COUNT * MAX_SPANS_PER_FACE];

    private CelestialStarRenderer() {
    }

    public static void setShader(@Nullable ShaderInstance shader) {
        shaderInstance = shader;
        shaderUniforms = shader != null ? new ShaderUniforms(shader) : null;
    }

    @Nullable
    public static ShaderInstance getShader() {
        return shaderInstance;
    }

    public static void reloadConfig() {
        cachedStarsEnabled = EncantationConfig.getLocalRealCelestialStarsEnabled();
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
            this.faceIndexCounts[f] = 0;
        }
        Arrays.fill(this.patchIndexCount, 0);
        this.cachedCatalog = null;
        this.hasStars = false;
        this.meshDirty = true;
        this.loadFailed = false;
        this.lastFrameNanos = 0L;
    }

    /**
     * Renders the real-world celestial starfield if enabled and ready.
     *
     * @return {@code true} if handled, {@code false} to fall back to vanilla stars.
     */
    public static boolean render(
            ClientLevel level,
            Matrix4f frustumMatrix,
            Matrix4f projectionMatrix,
            float partialTick,
            float vanillaStarBrightness
    ) {
        return INSTANCE.renderInternal(level, frustumMatrix, projectionMatrix, partialTick, vanillaStarBrightness);
    }

    private boolean renderInternal(
            ClientLevel level,
            Matrix4f frustumMatrix,
            Matrix4f projectionMatrix,
            float partialTick,
            float vanillaStarBrightness
    ) {
        ShaderInstance shader = shaderInstance;
        ShaderUniforms uniforms = shaderUniforms;
        if (shader == null || uniforms == null) {
            return false;
        }

        // Vanilla getStarBrightness peaks at 0.5 at midnight; normalize to [0, 1] so bright
        // catalog stars gleam crisply under additive blending while still fading with dusk/rain.
        float starVisibility = Mth.clamp(vanillaStarBrightness * 2.0F, 0.0F, 1.0F);
        if (starVisibility <= 0.001F) {
            return true;
        }

        Minecraft minecraft = Minecraft.getInstance();
        if (this.meshDirty && !this.loadFailed) {
            List<CelestialStarCatalog.StarEntry> prepared = this.cachedCatalog;
            if (prepared != null && !prepared.isEmpty()) {
                uploadStarMesh(prepared);
            } else {
                rebuildStarMesh(minecraft.getResourceManager());
            }
        }
        if (!this.hasStars) {
            return false;
        }

        long nowNanos = System.nanoTime();
        if (this.lastFrameNanos != 0L && !minecraft.isPaused()) {
            float dtSeconds = Math.min((nowNanos - this.lastFrameNanos) * 1.0E-9F, MAX_DT_SECONDS);
            this.shimmerTimeSeconds += dtSeconds;
            if (this.shimmerTimeSeconds > 86400.0F) {
                this.shimmerTimeSeconds -= 86400.0F;
            }
        }
        this.lastFrameNanos = nowNanos;

        ensureConfigLoaded();
        double latitudeDeg = cachedObserverLatitude;
        double longitudeDeg = cachedObserverLongitude;
        double lstRadians = CelestialSphereMath.localSiderealTimeRadians(level.getDayTime(), partialTick, longitudeDeg);

        CelestialSphereMath.buildCelestialRotation(latitudeDeg, lstRadians, this.celestialRotationScratch);
        this.modelViewScratch.set(frustumMatrix).mul(this.celestialRotationScratch);
        CelestialSphereMath.zenithInEquatorial(latitudeDeg, lstRadians, this.horizonUpScratch);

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
            if (this.faceIndexCounts[f] == 0 || this.faceBuffers[f] == null) {
                continue;
            }

            float faceAlt = this.faceCenterX[f] * hx + this.faceCenterY[f] * hy + this.faceCenterZ[f] * hz;
            if (faceAlt + this.faceRadius[f] < HORIZON_CULL_PLANE) {
                continue;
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

                float patchAlt = this.patchCenterX[patchIdx] * hx
                        + this.patchCenterY[patchIdx] * hy
                        + this.patchCenterZ[patchIdx] * hz;
                if (patchAlt + this.patchRadius[patchIdx] < HORIZON_CULL_PLANE) {
                    continue;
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
            return true;
        }

        if (uniforms.horizonUpEq != null) {
            uniforms.horizonUpEq.set(hx, hy, hz);
        }
        if (uniforms.starTime != null) {
            uniforms.starTime.set(this.shimmerTimeSeconds);
        }
        if (uniforms.starVisibility != null) {
            uniforms.starVisibility.set(starVisibility);
        }

        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.AutoStorageIndexBuffer sequentialIndices = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS);
        int glMode = VertexFormat.Mode.QUADS.asGLMode;

        shader.setDefaultUniforms(VertexFormat.Mode.QUADS, this.modelViewScratch, projectionMatrix, minecraft.getWindow());
        shader.apply();
        try {
            for (int f = 0; f < CelestialSphereMath.CUBE_FACE_COUNT; f++) {
                int spanCount = this.faceSpanCounts[f];
                if (spanCount == 0) {
                    continue;
                }
                VertexBuffer faceBuffer = this.faceBuffers[f];
                if (faceBuffer == null) {
                    continue;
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
        return true;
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

        // Pass 1: compute equatorial unit vectors + half-sizes once and O(N) counting-sort by
        // cube-map Morton key so faces and their 16 patches are strictly contiguous.
        float[] unitCoords = new float[count * 3];
        float[] halfSizes = new float[count];
        int[] keys = new int[count];
        int[] bucketOffsets = new int[CelestialSphereMath.SPATIAL_BUCKET_COUNT];
        int[] patchStarCounts = new int[CelestialSphereMath.TOTAL_PATCH_COUNT];
        Vector3f unitScratch = new Vector3f();

        for (int i = 0; i < count; i++) {
            CelestialStarCatalog.StarEntry star = stars.get(i);
            CelestialSphereMath.equatorialToUnitVector(star.raDeg(), star.decDeg(), unitScratch);
            int base = i * 3;
            unitCoords[base] = unitScratch.x;
            unitCoords[base + 1] = unitScratch.y;
            unitCoords[base + 2] = unitScratch.z;
            halfSizes[i] = CelestialSphereMath.starHalfSize(star.magnitude());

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

        Tesselator tesselator = Tesselator.getInstance();
        Vector3f rightAxis = new Vector3f();
        Vector3f upAxis = new Vector3f();
        float[] rgbScratch = new float[3];

        boolean anyUploaded = false;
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
                CelestialSphereMath.starColorFromKelvin(star.kelvin(), rgbScratch);
                // Preserve original catalog index so every star keeps identical phase, roll, and dropout behavior
                float phase = CelestialSphereMath.starPhase(origIdx);
                float dropout = CelestialSphereMath.starDropoutSusceptibility(star.magnitude(), origIdx);

                float roll = phase * Mth.TWO_PI;
                CelestialSphereMath.buildStarTangentAxes(ux, uy, uz, roll, rightAxis, upAxis);

                float rx = rightAxis.x * halfSize;
                float ry = rightAxis.y * halfSize;
                float rz = rightAxis.z * halfSize;
                float upX = upAxis.x * halfSize;
                float upY = upAxis.y * halfSize;
                float upZ = upAxis.z * halfSize;

                float r = rgbScratch[0];
                float g = rgbScratch[1];
                float b = rgbScratch[2];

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

            MeshData mesh = buffer.build();
            if (mesh == null) {
                this.faceIndexCounts[f] = 0;
                continue;
            }

            if (this.faceBuffers[f] == null) {
                this.faceBuffers[f] = new VertexBuffer(VertexBuffer.Usage.STATIC);
            }
            this.faceBuffers[f].bind();
            this.faceBuffers[f].upload(mesh);
            this.faceIndexCounts[f] = faceStars * 6;
            anyUploaded = true;
        }
        VertexBuffer.unbind();

        this.hasStars = anyUploaded;
        if (anyUploaded) {
            Encantation.LOGGER.info(
                    "Loaded {} real celestial stars across {} cube faces from {}",
                    count,
                    CelestialSphereMath.CUBE_FACE_COUNT,
                    CelestialStarCatalog.CATALOG_LOCATION
            );
        }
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

        private ShaderUniforms(ShaderInstance shader) {
            this.horizonUpEq = shader.getUniform("HorizonUpEq");
            this.starTime = shader.getUniform("StarTime");
            this.starVisibility = shader.getUniform("StarVisibility");
        }
    }
}
