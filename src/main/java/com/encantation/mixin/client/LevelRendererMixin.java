package com.encantation.mixin.client;

import com.encantation.bloodmoon.BloodMoonHelper;
import com.encantation.bloodmoon.BloodMoonManager;
import com.encantation.client.render.BloodMoonSectionReloader;
import com.encantation.client.render.CaveSkyOcclusionMath;
import com.encantation.client.render.CaveSkyOcclusionTracker;
import com.encantation.client.render.CelestialStarRenderer;
import com.encantation.client.render.EndFlashManager;
import com.encantation.client.render.EndFlashRenderer;
import com.encantation.client.render.GradientCloudRenderer;
import com.encantation.client.render.HighAltitudeWeatherRenderer;
import com.encantation.client.render.HorizonDepthFogRenderer;
import com.encantation.client.render.TwilightHorizonMath;
import com.encantation.client.render.TwilightHorizonRenderer;
import com.encantation.compat.SodiumCompat;
import com.encantation.config.EncantationConfig;
import com.encantation.lighting.EndFlashMath;
import com.encantation.lighting.EndFlashState;
import com.encantation.registry.ModParticles;
import com.encantation.weather.HighAltitudeWeatherHelper;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.function.Predicate;

@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin implements BloodMoonSectionReloader {
    @Unique
    private static final Predicate<BlockState> ENCANTATION$WATER_STATE_PREDICATE =
            state -> state.getFluidState().is(FluidTags.WATER);

    // Matches LevelRenderer.compileSections' PrioritizeChunkUpdates.NEARBY synchronous rebuild radius^2 (768.0).
    @Unique
    private static final double ENCANTATION$NEARBY_SYNC_DIST_SQR = 768.0D;

    @Unique
    private static final int ENCANTATION$MAX_SYNC_NEARBY_SECTIONS_PER_TICK = 2;

    @Unique
    private static final int ENCANTATION$MAX_WATER_SECTIONS_PER_TICK = 10;

    @Shadow
    @Final
    private static ResourceLocation SUN_LOCATION;

    @Shadow
    @Final
    private static ResourceLocation MOON_LOCATION;

    @Shadow
    @Final
    private static ResourceLocation RAIN_LOCATION;

    @Shadow
    @Final
    private static ResourceLocation SNOW_LOCATION;

    @Shadow
    @Final
    private Minecraft minecraft;

    @Shadow
    private ClientLevel level;

    @Shadow
    private int ticks;

    @Shadow
    @Final
    private float[] rainSizeX;

    @Shadow
    @Final
    private float[] rainSizeZ;

    @Shadow
    @Nullable
    private VertexBuffer skyBuffer;

    @Shadow
    @Nullable
    private VertexBuffer starBuffer;

    @Shadow
    @Nullable
    private VertexBuffer darkBuffer;

    @Shadow
    @Nullable
    private ViewArea viewArea;

    @Shadow
    protected abstract void setSectionDirty(int sectionX, int sectionY, int sectionZ, boolean reRenderOnMainThread);

    @Unique
    @Nullable
    private Matrix4f encantation$skyFrustumMatrix;

    @Unique
    @Nullable
    private Matrix4f encantation$skyProjectionMatrix;

    @Unique
    @Nullable
    private Runnable encantation$skyFogSetup;

    @Unique
    private float encantation$skyPartialTick;

    @Unique
    private float encantation$skyCaveVisibility = 1.0F;

    @Unique
    private float encantation$skyBloodMoonIntensity;

    @Unique
    private float encantation$skyEndFlashIntensity;

    @Unique
    private boolean encantation$drawingSun;

    @Unique
    private boolean encantation$drawingMoon;

    @Unique
    private float encantation$skyMoonSize;

    @Unique
    private boolean encantation$moonDrawnThisSky;

    @Unique
    private final TwilightHorizonMath.MutableTwilightState encantation$skyTwilightState =
            new TwilightHorizonMath.MutableTwilightState();

    @Unique
    private final float[] encantation$sunTintScratch = new float[3];

    @Unique
    private final float[] encantation$sunriseColorScratch = new float[4];

    @Unique
    private final ArrayList<SectionRenderDispatcher.RenderSection> encantation$pendingWaterSections = new ArrayList<>();

    @Unique
    private int encantation$pendingWaterCursor;

    @Unique
    private final LongArrayList encantation$pendingWaterSectionCoords = new LongArrayList();

    @Unique
    private int encantation$pendingWaterCoordCursor;

    @Override
    public void encantation$scheduleWaterSectionReload() {
        this.encantation$clearBloodMoonSectionReload();
        if (this.level == null) {
            return;
        }
        int gridY = this.level.getSectionsCount();
        int gridXZ = 0;
        SectionRenderDispatcher.RenderSection[] sections = this.viewArea != null ? this.viewArea.sections : null;
        if (sections != null && gridY > 0 && sections.length % gridY == 0) {
            int xzPlane = sections.length / gridY;
            int candidate = (int) Math.round(Math.sqrt(xzPlane));
            if (candidate > 0 && candidate * candidate == xzPlane) {
                gridXZ = candidate;
            }
        }

        if (SodiumCompat.isSodiumLoaded() || sections == null || gridXZ <= 1) {
            encantation$scheduleSodiumWaterSectionReload();
            return;
        }

        RenderType translucent = RenderType.translucent();
        int lastChunkX = Integer.MIN_VALUE;
        int lastChunkZ = Integer.MIN_VALUE;
        LevelChunk lastChunk = null;

        for (int k = 0; k < gridXZ; k++) {
            int zBase = k * gridY;
            for (int i = 0; i < gridXZ; i++) {
                for (int j = 0; j < gridY; j++) {
                    SectionRenderDispatcher.RenderSection section = sections[(zBase + j) * gridXZ + i];
                    if (section == null || section.getCompiled().isEmpty(translucent)) {
                        continue;
                    }
                    BlockPos origin = section.getOrigin();
                    int chunkX = SectionPos.blockToSectionCoord(origin.getX());
                    int chunkZ = SectionPos.blockToSectionCoord(origin.getZ());
                    if (chunkX != lastChunkX || chunkZ != lastChunkZ) {
                        lastChunk = this.level.getChunkSource().getChunkNow(chunkX, chunkZ);
                        lastChunkX = chunkX;
                        lastChunkZ = chunkZ;
                    }
                    if (lastChunk == null) {
                        continue;
                    }
                    int sectionIdx = this.level.getSectionIndex(origin.getY());
                    if (sectionIdx < 0 || sectionIdx >= lastChunk.getSectionsCount()) {
                        continue;
                    }
                    LevelChunkSection chunkSection = lastChunk.getSection(sectionIdx);
                    if (chunkSection.hasOnlyAir() || !chunkSection.maybeHas(ENCANTATION$WATER_STATE_PREDICATE)) {
                        continue;
                    }
                    this.encantation$pendingWaterSections.add(section);
                }
            }
        }

        if (this.encantation$pendingWaterSections.isEmpty()) {
            return;
        }

        Vec3 camPos = this.minecraft.gameRenderer.getMainCamera().getPosition();
        double camX = camPos.x;
        double camY = camPos.y;
        double camZ = camPos.z;
        this.encantation$pendingWaterSections.sort((a, b) -> Double.compare(
                encantation$sectionDistSqr(a, camX, camY, camZ),
                encantation$sectionDistSqr(b, camX, camY, camZ)
        ));
        this.encantation$tickBloodMoonSectionReload();
    }

    @Unique
    private void encantation$scheduleSodiumWaterSectionReload() {
        Vec3 camPos = this.minecraft.gameRenderer.getMainCamera().getPosition();
        double camX = camPos.x;
        double camY = camPos.y;
        double camZ = camPos.z;
        int camChunkX = SectionPos.blockToSectionCoord(Mth.floor(camX));
        int camChunkZ = SectionPos.blockToSectionCoord(Mth.floor(camZ));
        int renderDist = Math.max(2, this.minecraft.options.getEffectiveRenderDistance());

        for (int dz = -renderDist; dz <= renderDist; dz++) {
            int chunkZ = camChunkZ + dz;
            for (int dx = -renderDist; dx <= renderDist; dx++) {
                int chunkX = camChunkX + dx;
                LevelChunk chunk = this.level.getChunkSource().getChunkNow(chunkX, chunkZ);
                if (chunk == null) {
                    continue;
                }
                int sectionsCount = chunk.getSectionsCount();
                for (int sectionIdx = 0; sectionIdx < sectionsCount; sectionIdx++) {
                    LevelChunkSection chunkSection = chunk.getSection(sectionIdx);
                    if (chunkSection.hasOnlyAir() || !chunkSection.maybeHas(ENCANTATION$WATER_STATE_PREDICATE)) {
                        continue;
                    }
                    int sectionY = this.level.getSectionYFromSectionIndex(sectionIdx);
                    this.encantation$pendingWaterSectionCoords.add(SectionPos.asLong(chunkX, sectionY, chunkZ));
                }
            }
        }

        if (this.encantation$pendingWaterSectionCoords.isEmpty()) {
            return;
        }

        this.encantation$pendingWaterSectionCoords.sort((a, b) -> Double.compare(
                encantation$packedSectionDistSqr(a, camX, camY, camZ),
                encantation$packedSectionDistSqr(b, camX, camY, camZ)
        ));
        this.encantation$tickBloodMoonSectionReload();
    }

    @Override
    public void encantation$tickBloodMoonSectionReload() {
        int coordSize = this.encantation$pendingWaterSectionCoords.size();
        if (this.encantation$pendingWaterCoordCursor < coordSize) {
            if (this.level == null) {
                this.encantation$clearBloodMoonSectionReload();
                return;
            }
            int dirtied = 0;
            while (this.encantation$pendingWaterCoordCursor < coordSize
                    && dirtied < ENCANTATION$MAX_WATER_SECTIONS_PER_TICK) {
                long packed = this.encantation$pendingWaterSectionCoords.getLong(this.encantation$pendingWaterCoordCursor);
                this.encantation$pendingWaterCoordCursor++;
                this.setSectionDirty(SectionPos.x(packed), SectionPos.y(packed), SectionPos.z(packed), false);
                dirtied++;
            }
            if (this.encantation$pendingWaterCoordCursor >= coordSize) {
                this.encantation$clearBloodMoonSectionReload();
            }
            return;
        }

        int size = this.encantation$pendingWaterSections.size();
        if (this.encantation$pendingWaterCursor >= size) {
            return;
        }
        if (this.viewArea == null || this.level == null) {
            this.encantation$clearBloodMoonSectionReload();
            return;
        }

        Vec3 camPos = this.minecraft.gameRenderer.getMainCamera().getPosition();
        double camX = camPos.x;
        double camY = camPos.y;
        double camZ = camPos.z;
        RenderType translucent = RenderType.translucent();

        int dirtiedTotal = 0;
        int dirtiedNearby = 0;
        while (this.encantation$pendingWaterCursor < size && dirtiedTotal < ENCANTATION$MAX_WATER_SECTIONS_PER_TICK) {
            SectionRenderDispatcher.RenderSection section =
                    this.encantation$pendingWaterSections.get(this.encantation$pendingWaterCursor);
            if (section == null || section.getCompiled().isEmpty(translucent)) {
                this.encantation$pendingWaterSections.set(this.encantation$pendingWaterCursor, null);
                this.encantation$pendingWaterCursor++;
                continue;
            }
            if (encantation$sectionDistSqr(section, camX, camY, camZ) < ENCANTATION$NEARBY_SYNC_DIST_SQR) {
                if (dirtiedNearby >= ENCANTATION$MAX_SYNC_NEARBY_SECTIONS_PER_TICK) {
                    break;
                }
                dirtiedNearby++;
            }
            this.encantation$pendingWaterSections.set(this.encantation$pendingWaterCursor, null);
            this.encantation$pendingWaterCursor++;
            section.setDirty(false);
            dirtiedTotal++;
        }

        if (this.encantation$pendingWaterCursor >= size) {
            this.encantation$clearBloodMoonSectionReload();
        }
    }

    @Override
    public void encantation$clearBloodMoonSectionReload() {
        if (!this.encantation$pendingWaterSections.isEmpty()) {
            this.encantation$pendingWaterSections.clear();
        }
        this.encantation$pendingWaterCursor = 0;
        if (!this.encantation$pendingWaterSectionCoords.isEmpty()) {
            this.encantation$pendingWaterSectionCoords.clear();
        }
        this.encantation$pendingWaterCoordCursor = 0;
    }

    @Unique
    private static double encantation$sectionDistSqr(
            SectionRenderDispatcher.RenderSection section,
            double camX,
            double camY,
            double camZ
    ) {
        BlockPos origin = section.getOrigin();
        double dx = (origin.getX() + 8.0D) - camX;
        double dy = (origin.getY() + 8.0D) - camY;
        double dz = (origin.getZ() + 8.0D) - camZ;
        return dx * dx + dy * dy + dz * dz;
    }

    @Unique
    private static double encantation$packedSectionDistSqr(
            long packedSection,
            double camX,
            double camY,
            double camZ
    ) {
        double dx = (SectionPos.sectionToBlockCoord(SectionPos.x(packedSection)) + 8.0D) - camX;
        double dy = (SectionPos.sectionToBlockCoord(SectionPos.y(packedSection)) + 8.0D) - camY;
        double dz = (SectionPos.sectionToBlockCoord(SectionPos.z(packedSection)) + 8.0D) - camZ;
        return dx * dx + dy * dy + dz * dz;
    }

    @Inject(method = "setLevel", at = @At("HEAD"))
    private void encantation$clearPendingWaterReloadOnSetLevel(@Nullable ClientLevel level, CallbackInfo ci) {
        this.encantation$clearBloodMoonSectionReload();
        CaveSkyOcclusionTracker.reset();
    }

    @Inject(method = "allChanged", at = @At("HEAD"))
    private void encantation$clearPendingWaterReloadOnAllChanged(CallbackInfo ci) {
        this.encantation$clearBloodMoonSectionReload();
    }

    @Inject(
            method = "renderSnowAndRain",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/multiplayer/ClientLevel;getRainLevel(F)F"
            ),
            cancellable = true
    )
    private void encantation$renderHighAltitudeWeather(
            LightTexture lightTexture,
            float partialTick,
            double camX,
            double camY,
            double camZ,
            CallbackInfo ci
    ) {
        ClientLevel level = this.minecraft.level;
        if (level == null) {
            return;
        }
        float cloudHeight = level.effects().getCloudHeight();
        boolean useHighAltitudeSnow = HighAltitudeWeatherHelper.isEnabled(level) && !Float.isNaN(cloudHeight);
        boolean useBiomeRainColor = EncantationConfig.getLocalBiomeColoredRainEnabled();
        if (!useHighAltitudeSnow && !useBiomeRainColor) {
            return;
        }
        HighAltitudeWeatherRenderer.render(
                level,
                lightTexture,
                this.ticks,
                partialTick,
                camX,
                camY,
                camZ,
                this.rainSizeX,
                this.rainSizeZ,
                RAIN_LOCATION,
                SNOW_LOCATION,
                useHighAltitudeSnow,
                cloudHeight,
                useBiomeRainColor
        );
        ci.cancel();
    }

    @Inject(method = "renderSky", at = @At("HEAD"), cancellable = true)
    private void encantation$captureSkyRenderState(
            Matrix4f frustumMatrix,
            Matrix4f projectionMatrix,
            float partialTick,
            Camera camera,
            boolean isFoggy,
            Runnable skyFogSetup,
            CallbackInfo ci
    ) {
        float caveSkyVisibility = CaveSkyOcclusionTracker.sampleSkyVisibility(this.level, partialTick);
        this.encantation$skyCaveVisibility = caveSkyVisibility;
        if (CaveSkyOcclusionTracker.isEligibleOverworld(this.level)
                && CaveSkyOcclusionMath.isSkyFullyHidden(caveSkyVisibility)) {
            if (skyFogSetup != null) {
                skyFogSetup.run();
            }
            RenderSystem.depthMask(true);
            ci.cancel();
            return;
        }
        this.encantation$skyFrustumMatrix = frustumMatrix;
        this.encantation$skyProjectionMatrix = projectionMatrix;
        this.encantation$skyFogSetup = skyFogSetup;
        this.encantation$skyPartialTick = partialTick;
        this.encantation$skyBloodMoonIntensity = BloodMoonManager.getClientIntensity(this.level, partialTick);
        this.encantation$skyEndFlashIntensity = EndFlashManager.getClientSkyFlashIntensity(this.level, partialTick);
        this.encantation$drawingSun = false;
        this.encantation$drawingMoon = false;
        this.encantation$skyMoonSize = 20.0F;
        this.encantation$moonDrawnThisSky = false;
    }

    @Inject(method = "renderSky", at = @At("RETURN"))
    private void encantation$clearSkyRenderState(
            Matrix4f frustumMatrix,
            Matrix4f projectionMatrix,
            float partialTick,
            Camera camera,
            boolean isFoggy,
            Runnable skyFogSetup,
            CallbackInfo ci
    ) {
        this.encantation$skyFrustumMatrix = null;
        this.encantation$skyProjectionMatrix = null;
        this.encantation$skyFogSetup = null;
        this.encantation$skyCaveVisibility = 1.0F;
        this.encantation$skyBloodMoonIntensity = 0.0F;
        this.encantation$skyEndFlashIntensity = 0.0F;
        this.encantation$drawingSun = false;
        this.encantation$drawingMoon = false;
        this.encantation$skyMoonSize = 20.0F;
        this.encantation$moonDrawnThisSky = false;
    }

    @Inject(method = "renderEndSky", at = @At("HEAD"), cancellable = true)
    private void encantation$renderEndCelestialDome(PoseStack poseStack, CallbackInfo ci) {
        if (this.level != null && EndFlashManager.getEndSkyVisibility(this.level, this.encantation$skyPartialTick) <= 0.001F) {
            if (this.encantation$skyFogSetup != null) {
                this.encantation$skyFogSetup.run();
            }
            ci.cancel();
            return;
        }
        if (this.level != null
                && this.encantation$skyFrustumMatrix != null
                && this.encantation$skyProjectionMatrix != null
                && CelestialStarRenderer.isEndSkyEnabled()) {
            if (CelestialStarRenderer.renderEndSky(
                    this.level,
                    this.encantation$skyFrustumMatrix,
                    this.encantation$skyProjectionMatrix,
                    this.encantation$skyPartialTick
            )) {
                if (this.encantation$skyFogSetup != null) {
                    this.encantation$skyFogSetup.run();
                }
                ci.cancel();
            }
        }
    }

    @ModifyConstant(method = "renderEndSky", constant = @Constant(intValue = -14145496))
    private int encantation$tintEndSkyboxDuringFlash(int baseColor) {
        float intensity = this.encantation$skyEndFlashIntensity;
        return intensity > 0.0F ? EndFlashMath.endSkyboxTintArgb(intensity) : baseColor;
    }

    @Inject(method = "renderEndSky", at = @At("TAIL"))
    private void encantation$renderEndSkyFlash(PoseStack poseStack, CallbackInfo ci) {
        if (this.level == null) {
            return;
        }
        float skyScale = EndFlashManager.getClientSkySourceScale(this.level);
        if (skyScale <= 0.0F) {
            return;
        }
        EndFlashState state = EndFlashManager.getState();
        float partialTick = this.encantation$skyPartialTick;
        int slotCount = state.getSlotCount();
        for (int i = 0; i < slotCount; i++) {
            EndFlashState.FlashSlot slot = state.getSlot(i);
            float slotIntensity = slot.getIntensity(partialTick) * skyScale;
            if (slotIntensity > 0.0F) {
                EndFlashRenderer.render(
                        poseStack,
                        slotIntensity,
                        slot.getXAngle(),
                        slot.getYAngle()
                );
            }
        }
    }

    @WrapOperation(
            method = "renderSky",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/DimensionSpecialEffects;getSunriseColor(FF)[F"
            )
    )
    @Nullable
    private float[] encantation$renderTwilightHorizonDome(
            DimensionSpecialEffects effects,
            float timeOfDay,
            float partialTick,
            Operation<float[]> original
    ) {
        if (this.level != null
                && this.encantation$skyFrustumMatrix != null
                && this.encantation$skyProjectionMatrix != null
                && TwilightHorizonRenderer.render(
                        this.level,
                        this.encantation$skyFrustumMatrix,
                        this.encantation$skyProjectionMatrix,
                        this.encantation$skyPartialTick,
                        this.encantation$skyBloodMoonIntensity,
                        this.encantation$skyFogSetup,
                        this.encantation$skyCaveVisibility
                )) {
            return null;
        }
        float[] sunrise = original.call(effects, timeOfDay, partialTick);
        if (sunrise != null
                && sunrise.length >= 4
                && !CaveSkyOcclusionMath.isSkyFullyVisible(this.encantation$skyCaveVisibility)) {
            this.encantation$sunriseColorScratch[0] = sunrise[0];
            this.encantation$sunriseColorScratch[1] = sunrise[1];
            this.encantation$sunriseColorScratch[2] = sunrise[2];
            this.encantation$sunriseColorScratch[3] = sunrise[3] * this.encantation$skyCaveVisibility;
            return this.encantation$sunriseColorScratch;
        }
        return sunrise;
    }

    @ModifyConstant(method = "renderSky", constant = @Constant(floatValue = 20.0F))
    private float encantation$scaleBloodMoonSize(float baseMoonSize) {
        float intensity = this.encantation$skyBloodMoonIntensity;
        float scaled = intensity > 0.0F ? baseMoonSize * BloodMoonHelper.moonScale(intensity) : baseMoonSize;
        this.encantation$skyMoonSize = scaled;
        return scaled;
    }

    @WrapOperation(
            method = "renderSky",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/systems/RenderSystem;setShaderTexture(ILnet/minecraft/resources/ResourceLocation;)V"
            )
    )
    private void encantation$trackMoonTextureBinding(int slot, ResourceLocation texture, Operation<Void> original) {
        original.call(slot, texture);
        this.encantation$drawingSun = (slot == 0 && SUN_LOCATION.equals(texture));
        this.encantation$drawingMoon = (slot == 0 && MOON_LOCATION.equals(texture));
    }

    @WrapOperation(
            method = "renderSky",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/vertex/BufferUploader;drawWithShader(Lcom/mojang/blaze3d/vertex/MeshData;)V"
            )
    )
    private void encantation$tintBloodMoonDisc(MeshData meshData, Operation<Void> original) {
        float caveSkyVis = this.encantation$skyCaveVisibility;
        if (this.encantation$drawingSun) {
            this.encantation$drawingSun = false;
            if (this.level != null) {
                float baseAlpha = 1.0F - this.level.getRainLevel(this.encantation$skyPartialTick);
                if (TwilightHorizonRenderer.sampleTwilightState(
                        this.level,
                        this.encantation$skyPartialTick,
                        this.encantation$skyBloodMoonIntensity,
                        this.encantation$skyTwilightState
                )) {
                    TwilightHorizonMath.computeSunSpriteTintRgb(this.encantation$skyTwilightState, this.encantation$sunTintScratch);
                    RenderSystem.setShaderColor(
                            this.encantation$sunTintScratch[0],
                            this.encantation$sunTintScratch[1],
                            this.encantation$sunTintScratch[2],
                            baseAlpha * caveSkyVis
                    );
                    original.call(meshData);
                    RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, baseAlpha);
                    return;
                }
                if (!CaveSkyOcclusionMath.isSkyFullyVisible(caveSkyVis)) {
                    RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, baseAlpha * caveSkyVis);
                    original.call(meshData);
                    RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, baseAlpha);
                    return;
                }
            }
        }
        if (this.encantation$drawingMoon) {
            this.encantation$drawingMoon = false;
            this.encantation$moonDrawnThisSky = true;
            float intensity = this.encantation$skyBloodMoonIntensity;
            if (this.level != null) {
                float baseAlpha = 1.0F - this.level.getRainLevel(this.encantation$skyPartialTick);
                if (intensity > 0.0F) {
                    float mainAlpha = baseAlpha * BloodMoonHelper.moonAlphaScale(intensity) * caveSkyVis;
                    RenderSystem.setShaderColor(
                            BloodMoonHelper.moonRed(intensity),
                            BloodMoonHelper.moonGreen(intensity),
                            BloodMoonHelper.moonBlue(intensity),
                            mainAlpha
                    );
                    original.call(meshData);
                    RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, baseAlpha);
                    return;
                }
                if (!CaveSkyOcclusionMath.isSkyFullyVisible(caveSkyVis)) {
                    RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, baseAlpha * caveSkyVis);
                    original.call(meshData);
                    RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, baseAlpha);
                    return;
                }
            }
        }
        original.call(meshData);
    }

    @WrapOperation(
            method = "renderSky",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/vertex/VertexBuffer;drawWithShader(Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;Lnet/minecraft/client/renderer/ShaderInstance;)V"
            )
    )
    private void encantation$renderRealCelestialStars(
            VertexBuffer instance,
            Matrix4f modelViewMatrix,
            Matrix4f projectionMatrix,
            ShaderInstance shader,
            Operation<Void> original
    ) {
        float caveSkyVis = this.encantation$skyCaveVisibility;
        boolean caveSkyFading = !CaveSkyOcclusionMath.isSkyFullyVisible(caveSkyVis);
        if (instance == this.skyBuffer && this.level != null && caveSkyFading) {
            if (TwilightHorizonRenderer.isEnabled() && TwilightHorizonRenderer.isEligibleOverworld(this.level)) {
                // Skip vanilla skyBuffer while fading underground so TwilightHorizonRenderer
                // alpha-blends cleanly over the FogColor-cleared framebuffer.
                return;
            }
            float[] cur = RenderSystem.getShaderColor();
            float[] fog = RenderSystem.getShaderFogColor();
            float prevR = cur[0];
            float prevG = cur[1];
            float prevB = cur[2];
            float prevA = cur[3];
            RenderSystem.setShaderColor(
                    Mth.lerp(caveSkyVis, fog[0], prevR),
                    Mth.lerp(caveSkyVis, fog[1], prevG),
                    Mth.lerp(caveSkyVis, fog[2], prevB),
                    prevA
            );
            original.call(instance, modelViewMatrix, projectionMatrix, shader);
            RenderSystem.setShaderColor(prevR, prevG, prevB, prevA);
            return;
        }
        if (instance == this.darkBuffer && this.level != null) {
            if (TwilightHorizonRenderer.isEnabled() && TwilightHorizonRenderer.isEligibleOverworld(this.level)) {
                double camY = this.minecraft.gameRenderer.getMainCamera().getPosition().y;
                double voidScale = (camY - (double) this.level.getMinBuildHeight())
                        * this.level.getLevelData().getClearColorScale();
                if (voidScale >= 0.05D) {
                    return;
                }
            }
            if (caveSkyFading) {
                float[] cur = RenderSystem.getShaderColor();
                float[] fog = RenderSystem.getShaderFogColor();
                float prevR = cur[0];
                float prevG = cur[1];
                float prevB = cur[2];
                float prevA = cur[3];
                RenderSystem.setShaderColor(
                        Mth.lerp(caveSkyVis, fog[0], prevR),
                        Mth.lerp(caveSkyVis, fog[1], prevG),
                        Mth.lerp(caveSkyVis, fog[2], prevB),
                        prevA
                );
                original.call(instance, modelViewMatrix, projectionMatrix, shader);
                RenderSystem.setShaderColor(prevR, prevG, prevB, prevA);
                return;
            }
        }
        if (instance == this.starBuffer && this.level != null) {
            float partialTick = this.encantation$skyPartialTick;
            float starBrightness = this.level.getStarBrightness(partialTick)
                    * (1.0F - this.level.getRainLevel(partialTick))
                    * caveSkyVis;
            float bloodMoonIntensity = this.encantation$skyBloodMoonIntensity;
            // Keep the physical normal Moon opaque to stars when sky is fully visible, while
            // suppressing the depth occluder during cave sky fade-out so no dark cutout square
            // appears while 0.001F < caveSkyVis < 0.999F (and letting crimson stars show through Blood Moon).
            boolean moonOccluded = this.encantation$moonDrawnThisSky
                    && bloodMoonIntensity <= 0.05F
                    && caveSkyVis >= 0.95F
                    && CelestialStarRenderer.drawMoonDepthOccluder(
                            modelViewMatrix,
                            projectionMatrix,
                            shader,
                            this.encantation$skyMoonSize
                    );
            try {
                if (this.encantation$skyFrustumMatrix != null && CelestialStarRenderer.isEnabled()) {
                    if (CelestialStarRenderer.render(
                            this.level,
                            this.encantation$skyFrustumMatrix,
                            projectionMatrix,
                            partialTick,
                            starBrightness,
                            bloodMoonIntensity
                    )) {
                        return;
                    }
                }
                // Restore vanilla star buffer binding after depth occluder or custom starfield fallback
                instance.bind();
                if (bloodMoonIntensity > 0.0F && starBrightness > 0.0F) {
                    float dim = Mth.lerp(bloodMoonIntensity, 1.0F, 0.35F);
                    float r = starBrightness * dim;
                    float g = starBrightness * dim * Mth.lerp(bloodMoonIntensity, 1.0F, 0.22F);
                    float b = starBrightness * dim * Mth.lerp(bloodMoonIntensity, 1.0F, 0.16F);
                    RenderSystem.setShaderColor(r, g, b, r);
                    original.call(instance, modelViewMatrix, projectionMatrix, shader);
                    RenderSystem.setShaderColor(starBrightness, starBrightness, starBrightness, starBrightness);
                    return;
                }
                if (caveSkyFading) {
                    RenderSystem.setShaderColor(starBrightness, starBrightness, starBrightness, starBrightness);
                }
                original.call(instance, modelViewMatrix, projectionMatrix, shader);
                return;
            } finally {
                if (moonOccluded) {
                    RenderSystem.depthMask(true);
                    RenderSystem.clearDepth(1.0D);
                    RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
                    RenderSystem.depthMask(false);
                }
            }
        }
        original.call(instance, modelViewMatrix, projectionMatrix, shader);
    }

    @Inject(method = "close", at = @At("TAIL"))
    private void encantation$closeGradientCloudBuffer(CallbackInfo ci) {
        this.encantation$clearBloodMoonSectionReload();
        GradientCloudRenderer.closeBuffer();
        CelestialStarRenderer.closeBuffer();
        TwilightHorizonRenderer.closeBuffer();
        HorizonDepthFogRenderer.closeResources();
    }

    @WrapOperation(
            method = "tickRain",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/biome/Biome;getPrecipitationAt(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/biome/Biome$Precipitation;"
            )
    )
    private Biome.Precipitation encantation$resolveClientTickRainPrecipitation(
            Biome biome,
            BlockPos pos,
            Operation<Biome.Precipitation> original
    ) {
        Biome.Precipitation basePrecipitation = original.call(biome, pos);
        ClientLevel level = this.minecraft.level;
        if (level == null || !HighAltitudeWeatherHelper.isEnabled(level)) {
            return basePrecipitation;
        }
        return HighAltitudeWeatherHelper.resolvePrecipitation(level, pos, basePrecipitation);
    }

    @WrapOperation(
            method = "tickRain",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/multiplayer/ClientLevel;addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V"
            )
    )
    private void encantation$useBiomeColoredRainSplash(
            ClientLevel level,
            ParticleOptions particleData,
            double x,
            double y,
            double z,
            double xSpeed,
            double ySpeed,
            double zSpeed,
            Operation<Void> original
    ) {
        ParticleOptions effectiveParticle = particleData;
        if (particleData == ParticleTypes.RAIN && EncantationConfig.getLocalBiomeColoredRainEnabled()) {
            effectiveParticle = ModParticles.RAIN_SPLASH.get();
        }
        original.call(level, effectiveParticle, x, y, z, xSpeed, ySpeed, zSpeed);
    }
}
