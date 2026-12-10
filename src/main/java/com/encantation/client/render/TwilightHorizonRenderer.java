package com.encantation.client.render;

import com.encantation.Encantation;
import com.encantation.compat.IrisCompat;
import com.encantation.config.EncantationConfig;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.joml.Matrix4f;

import javax.annotation.Nullable;

/**
 * Renders the Overworld full-dome procedural sunrise, sunset, and horizon twilight gradient shader
 * ({@code encantation:twilight_horizon}) in place of vanilla's flat 16-segment sunrise triangle fan,
 * and exposes shared per-frame twilight state for clouds, directional horizon fog, stars, and golden-hour lighting.
 */
public final class TwilightHorizonRenderer {
    public static final ResourceLocation SHADER_LOCATION =
            ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "twilight_horizon");

    private static final float DOME_RADIUS = 80.0F;
    private static final int AZIMUTH_SEGMENTS = 48;
    private static final int ELEVATION_RINGS = 24;

    @Nullable
    private static ShaderInstance shaderInstance;
    @Nullable
    private static ShaderUniforms shaderUniforms;
    @Nullable
    private static VertexBuffer domeBuffer;

    private static volatile boolean configLoaded;
    private static volatile boolean cachedEnabled = true;
    private static volatile double cachedIntensity = TwilightHorizonMath.DEFAULT_INTENSITY;
    private static volatile boolean cachedAntiSolarEnabled = true;
    private static volatile boolean cachedCloudFogTintEnabled = true;
    private static volatile boolean cachedGoldenHourLightmapEnabled = true;

    private static final TwilightHorizonMath.MutableTwilightState RENDER_STATE_SCRATCH =
            new TwilightHorizonMath.MutableTwilightState();

    private TwilightHorizonRenderer() {
    }

    public static void setShader(@Nullable ShaderInstance shader) {
        shaderInstance = shader;
        shaderUniforms = shader != null ? new ShaderUniforms(shader) : null;
    }

    public static void reloadConfig() {
        cachedEnabled = EncantationConfig.getLocalTwilightHorizonEnabled();
        cachedIntensity = EncantationConfig.getLocalTwilightIntensity();
        cachedAntiSolarEnabled = EncantationConfig.getLocalTwilightAntiSolarGlowEnabled();
        cachedCloudFogTintEnabled = EncantationConfig.getLocalTwilightCloudFogTintingEnabled();
        cachedGoldenHourLightmapEnabled = EncantationConfig.getLocalTwilightGoldenHourLightmapEnabled();
        configLoaded = true;
    }

    private static void ensureConfigLoaded() {
        if (!configLoaded && EncantationConfig.SPEC.isLoaded()) {
            reloadConfig();
        }
    }

    public static boolean isEnabled() {
        ensureConfigLoaded();
        return cachedEnabled;
    }

    public static double getIntensity() {
        ensureConfigLoaded();
        return cachedIntensity;
    }

    public static boolean isAntiSolarEnabled() {
        ensureConfigLoaded();
        return cachedAntiSolarEnabled;
    }

    public static boolean isCloudFogTintEnabled() {
        ensureConfigLoaded();
        return cachedEnabled && cachedCloudFogTintEnabled;
    }

    public static boolean isGoldenHourLightmapEnabled() {
        ensureConfigLoaded();
        return cachedEnabled && cachedGoldenHourLightmapEnabled;
    }

    /**
     * Returns {@code true} when {@code level} is the vanilla Overworld sky without an active Iris/Oculus shaderpack.
     */
    public static boolean isEligibleOverworld(@Nullable ClientLevel level) {
        return level != null
                && level.dimension() == Level.OVERWORLD
                && level.effects() instanceof DimensionSpecialEffects.OverworldEffects
                && !IrisCompat.isShaderPackInUse();
    }

    /**
     * Populates {@code out} with the current Overworld atmospheric and twilight state across the full
     * 24-hour cycle (day, twilight, and night).
     *
     * @return {@code true} if Encantation's Overworld atmospheric sky dome is enabled and eligible.
     */
    public static boolean sampleAtmosphericState(
            @Nullable ClientLevel level,
            float partialTick,
            float bloodMoonIntensity,
            TwilightHorizonMath.MutableTwilightState out
    ) {
        if (!isEnabled() || !isEligibleOverworld(level)) {
            out.envelope = 0.0F;
            return false;
        }
        float timeOfDay = level.getTimeOfDay(partialTick);
        float rainLevel = level.getRainLevel(partialTick);
        float thunderLevel = level.getThunderLevel(partialTick);
        double cloudCoverage = CloudNoiseManager.getEffectiveCoverage(level);
        TwilightHorizonMath.computeInto(
                timeOfDay,
                rainLevel,
                thunderLevel,
                cloudCoverage,
                bloodMoonIntensity,
                getIntensity(),
                isAntiSolarEnabled(),
                out
        );
        out.sunVisibility = out.isActive()
                ? SunVisibilityTracker.sampleSmoothedVisibility(level, partialTick)
                : 1.0F;
        return true;
    }

    /**
     * Populates {@code out} with the current Overworld twilight state for twilight-only consumers
     * (clouds twilight tint, stars twilight washout, sun sprite tint, golden-hour lightmap).
     *
     * @return {@code true} if the Overworld twilight system is active and {@code out.isActive()} is true.
     */
    public static boolean sampleTwilightState(
            @Nullable ClientLevel level,
            float partialTick,
            float bloodMoonIntensity,
            TwilightHorizonMath.MutableTwilightState out
    ) {
        return sampleAtmosphericState(level, partialTick, bloodMoonIntensity, out) && out.isActive();
    }

    /**
     * Renders the full-dome Overworld atmospheric horizon-to-zenith gradient pass across the full
     * 24-hour cycle (day, sunrise/sunset twilight, and night) if enabled and ready.
     *
     * @return {@code true} if Encantation's atmospheric sky system handled the pass (caller should suppress
     *         vanilla's 16-segment sunrise/sunset triangle fan), or {@code false} to fall back to vanilla.
     */
    public static boolean render(
            @Nullable ClientLevel level,
            Matrix4f frustumMatrix,
            Matrix4f projectionMatrix,
            float partialTick,
            float bloodMoonIntensity,
            @Nullable Runnable skyFogSetup
    ) {
        return render(level, frustumMatrix, projectionMatrix, partialTick, bloodMoonIntensity, skyFogSetup, 1.0F);
    }

    /**
     * Renders the full-dome Overworld atmospheric horizon-to-zenith gradient pass scaled smoothly by
     * {@code skyVisibility in [0, 1]} so underground cave transitions blend seamlessly into {@code FogColor}.
     */
    public static boolean render(
            @Nullable ClientLevel level,
            Matrix4f frustumMatrix,
            Matrix4f projectionMatrix,
            float partialTick,
            float bloodMoonIntensity,
            @Nullable Runnable skyFogSetup,
            float skyVisibility
    ) {
        if (!isEnabled() || !isEligibleOverworld(level)) {
            return false;
        }
        float clampedVisibility = Float.isFinite(skyVisibility)
                ? Math.max(0.0F, Math.min(1.0F, skyVisibility))
                : 1.0F;
        if (CaveSkyOcclusionMath.isSkyFullyHidden(clampedVisibility)) {
            return true;
        }
        ShaderInstance shader = shaderInstance;
        ShaderUniforms uniforms = shaderUniforms;
        if (shader == null || uniforms == null) {
            return false;
        }

        if (!sampleAtmosphericState(level, partialTick, bloodMoonIntensity, RENDER_STATE_SCRATCH)) {
            return false;
        }

        VertexBuffer buffer = ensureDomeBuffer();
        if (buffer == null) {
            return false;
        }

        float[] fogColor = RenderSystem.getShaderFogColor();
        FogControlManager.MutableTerrainFogSnapshot fogSnapshot = FogControlManager.getTerrainFogSnapshot();
        float baseSkyR;
        float baseSkyG;
        float baseSkyB;
        float horizonLift;
        if (fogSnapshot.hasBaseSkyColor) {
            baseSkyR = fogSnapshot.baseSkyR;
            baseSkyG = fogSnapshot.baseSkyG;
            baseSkyB = fogSnapshot.baseSkyB;
            horizonLift = fogSnapshot.horizonLift;
        } else {
            net.minecraft.world.phys.Vec3 liveSky = level.getSkyColor(
                    net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().getPosition(),
                    partialTick
            );
            baseSkyR = (float) liveSky.x;
            baseSkyG = (float) liveSky.y;
            baseSkyB = (float) liveSky.z;
            horizonLift = RENDER_STATE_SCRATCH.overcastDamping;
        }

        uploadUniforms(
                uniforms,
                RENDER_STATE_SCRATCH,
                fogColor[0], fogColor[1], fogColor[2],
                baseSkyR, baseSkyG, baseSkyB,
                horizonLift
        );

        // Keep standard alpha blending active so ColorModulator.a = clampedVisibility blends the dome
        // smoothly over the FogColor-cleared framebuffer whenever skyVisibility < 1.0.
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, clampedVisibility);
        FogRenderer.setupNoFog();
        try {
            buffer.bind();
            buffer.drawWithShader(frustumMatrix, projectionMatrix, shader);
        } finally {
            VertexBuffer.unbind();
            RenderSystem.enableCull();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            if (skyFogSetup != null) {
                skyFogSetup.run();
            }
        }
        return true;
    }

    private static void uploadUniforms(
            ShaderUniforms u,
            TwilightHorizonMath.MutableTwilightState s,
            float baseFogR,
            float baseFogG,
            float baseFogB,
            float baseSkyR,
            float baseSkyG,
            float baseSkyB,
            float horizonLift
    ) {
        if (u.baseFogColor != null) {
            u.baseFogColor.set(baseFogR, baseFogG, baseFogB);
        }
        if (u.baseSkyColor != null) {
            u.baseSkyColor.set(baseSkyR, baseSkyG, baseSkyB);
        }
        if (u.horizonLift != null) {
            u.horizonLift.set(horizonLift);
        }
        if (u.sunDir != null) {
            u.sunDir.set(s.sunDirX, s.sunDirY, s.sunDirZ);
        }
        if (u.horizonColor != null) {
            u.horizonColor.set(s.horizonR, s.horizonG, s.horizonB);
        }
        if (u.midSkyColor != null) {
            u.midSkyColor.set(s.midSkyR, s.midSkyG, s.midSkyB);
        }
        if (u.zenithColor != null) {
            u.zenithColor.set(s.zenithR, s.zenithG, s.zenithB);
        }
        if (u.antiSolarShadowColor != null) {
            u.antiSolarShadowColor.set(s.antiSolarShadowR, s.antiSolarShadowG, s.antiSolarShadowB);
        }
        if (u.antiSolarBeltColor != null) {
            u.antiSolarBeltColor.set(s.antiSolarBeltR, s.antiSolarBeltG, s.antiSolarBeltB);
        }
        if (u.mieHaloColor != null) {
            u.mieHaloColor.set(s.mieHaloR, s.mieHaloG, s.mieHaloB);
        }
        if (u.twilightWeights != null) {
            u.twilightWeights.set(s.envelope, s.solarGlow, s.afterglowWeight, s.antiSolarStrength);
        }
        if (u.scatteringParams != null) {
            u.scatteringParams.set(s.mieStrength, s.mieTightness, s.overcastDamping, s.dramaIntensity);
        }
        if (u.sunVisibility != null) {
            u.sunVisibility.set(s.sunVisibility);
        }
    }

    @Nullable
    private static VertexBuffer ensureDomeBuffer() {
        if (domeBuffer != null) {
            return domeBuffer;
        }
        BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION);
        for (int ring = 0; ring < ELEVATION_RINGS; ring++) {
            double phi0 = -Math.PI * 0.5D + Math.PI * ((double) ring / (double) ELEVATION_RINGS);
            double phi1 = -Math.PI * 0.5D + Math.PI * ((double) (ring + 1) / (double) ELEVATION_RINGS);
            float y0 = (float) (Math.sin(phi0) * DOME_RADIUS);
            float r0 = (float) (Math.cos(phi0) * DOME_RADIUS);
            float y1 = (float) (Math.sin(phi1) * DOME_RADIUS);
            float r1 = (float) (Math.cos(phi1) * DOME_RADIUS);

            for (int seg = 0; seg < AZIMUTH_SEGMENTS; seg++) {
                double theta0 = Math.PI * 2.0D * ((double) seg / (double) AZIMUTH_SEGMENTS);
                double theta1 = Math.PI * 2.0D * ((double) (seg + 1) / (double) AZIMUTH_SEGMENTS);
                float cos0 = (float) Math.cos(theta0);
                float sin0 = (float) Math.sin(theta0);
                float cos1 = (float) Math.cos(theta1);
                float sin1 = (float) Math.sin(theta1);

                float x00 = r0 * cos0, z00 = r0 * sin0;
                float x10 = r0 * cos1, z10 = r0 * sin1;
                float x01 = r1 * cos0, z01 = r1 * sin0;
                float x11 = r1 * cos1, z11 = r1 * sin1;

                if (ring > 0) {
                    builder.addVertex(x00, y0, z00);
                    builder.addVertex(x01, y1, z01);
                    builder.addVertex(x10, y0, z10);
                }
                if (ring < ELEVATION_RINGS - 1) {
                    builder.addVertex(x10, y0, z10);
                    builder.addVertex(x01, y1, z01);
                    builder.addVertex(x11, y1, z11);
                }
            }
        }

        MeshData mesh = builder.build();
        if (mesh == null) {
            return null;
        }
        VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
        buffer.bind();
        buffer.upload(mesh);
        VertexBuffer.unbind();
        domeBuffer = buffer;
        return buffer;
    }

    public static void closeBuffer() {
        if (domeBuffer != null) {
            domeBuffer.close();
            domeBuffer = null;
        }
    }

    private static final class ShaderUniforms {
        @Nullable final Uniform baseFogColor;
        @Nullable final Uniform baseSkyColor;
        @Nullable final Uniform horizonLift;
        @Nullable final Uniform sunDir;
        @Nullable final Uniform horizonColor;
        @Nullable final Uniform midSkyColor;
        @Nullable final Uniform zenithColor;
        @Nullable final Uniform antiSolarShadowColor;
        @Nullable final Uniform antiSolarBeltColor;
        @Nullable final Uniform mieHaloColor;
        @Nullable final Uniform twilightWeights;
        @Nullable final Uniform scatteringParams;
        @Nullable final Uniform sunVisibility;

        private ShaderUniforms(ShaderInstance shader) {
            this.baseFogColor = shader.getUniform("BaseFogColor");
            this.baseSkyColor = shader.getUniform("BaseSkyColor");
            this.horizonLift = shader.getUniform("HorizonLift");
            this.sunDir = shader.getUniform("SunDir");
            this.horizonColor = shader.getUniform("HorizonColor");
            this.midSkyColor = shader.getUniform("MidSkyColor");
            this.zenithColor = shader.getUniform("ZenithColor");
            this.antiSolarShadowColor = shader.getUniform("AntiSolarShadowColor");
            this.antiSolarBeltColor = shader.getUniform("AntiSolarBeltColor");
            this.mieHaloColor = shader.getUniform("MieHaloColor");
            this.twilightWeights = shader.getUniform("TwilightWeights");
            this.scatteringParams = shader.getUniform("ScatteringParams");
            this.sunVisibility = shader.getUniform("SunVisibility");
        }
    }
}
