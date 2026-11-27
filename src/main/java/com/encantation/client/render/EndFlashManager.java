package com.encantation.client.render;

import com.encantation.client.sound.EndFlashSoundInstance;
import com.encantation.config.EncantationConfig;
import com.encantation.lighting.EndFlashMath;
import com.encantation.lighting.EndFlashState;
import com.encantation.registry.ModSounds;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.Level;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Coordinates client-side dimension lighting toggles and periodic multi-star End Flashes
 * (state progression, catalog star binding, temporary dead-star masking, layered directional
 * tracking rumble sounds, full suppression while the Ender Dragon is alive, and Hide Lightning Flashes support).
 */
public final class EndFlashManager {
    private static final float DRAGON_PRESENCE_STEP_PER_TICK = 1.0F / 60.0F;

    private static final EndFlashState STATE = new EndFlashState();
    private static final ArrayList<EndFlashSoundInstance> ACTIVE_SOUNDS = new ArrayList<>(4);
    private static final Vector3f SCRATCH_DIR = new Vector3f();
    private static final Matrix4f SCRATCH_ROT = new Matrix4f();
    private static final Vector3f SCRATCH_ZENITH = new Vector3f();
    private static final Vector4f SCRATCH_COL = new Vector4f();

    @Nullable
    private static ClientLevel lastTrackedLevel;

    @Nullable
    private static volatile Boolean serverSyncedDragonAlive;

    private static float prevDragonPresence;
    private static float dragonPresence;
    private static boolean dragonPresenceSeeded;

    @Nullable
    private static ClientLevel cachedDragonAliveLevel;
    private static long cachedDragonAliveTick = Long.MIN_VALUE;
    private static boolean cachedDragonAlive;

    private static volatile boolean configLoaded;
    private static volatile boolean endFlashesEnabled = true;

    private EndFlashManager() {
    }

    public static void setServerSyncedDragonAlive(boolean dragonAlive) {
        serverSyncedDragonAlive = dragonAlive;
        invalidateDragonAliveCache();
        if (dragonAlive) {
            resetFlashState();
        }
    }

    public static void clearServerSyncedDragonAlive() {
        serverSyncedDragonAlive = null;
        invalidateDragonAliveCache();
    }

    public static void reloadConfig() {
        endFlashesEnabled = EncantationConfig.getLocalEnableEndFlashes();
        configLoaded = true;
    }

    private static void ensureConfigLoaded() {
        if (!configLoaded && EncantationConfig.SPEC.isLoaded()) {
            reloadConfig();
        }
    }

    public static boolean isEndFlashesEnabled() {
        ensureConfigLoaded();
        return endFlashesEnabled;
    }

    public static EndFlashState getState() {
        return STATE;
    }

    public static void reset() {
        lastTrackedLevel = null;
        prevDragonPresence = 0.0F;
        dragonPresence = 0.0F;
        dragonPresenceSeeded = false;
        invalidateDragonAliveCache();
        resetFlashState();
    }

    private static void invalidateDragonAliveCache() {
        cachedDragonAliveLevel = null;
        cachedDragonAliveTick = Long.MIN_VALUE;
        cachedDragonAlive = false;
    }

    private static void resetFlashState() {
        STATE.reset();
        stopActiveSounds();
    }

    public static void onClientTick(@Nullable ClientLevel level, @Nullable Camera camera) {
        if (level == null || level.dimension() != Level.END) {
            if (lastTrackedLevel != null || dragonPresenceSeeded || STATE.isActive() || !ACTIVE_SOUNDS.isEmpty() || !STATE.getDeadStars().isEmpty()) {
                reset();
            }
            return;
        }
        if (level != lastTrackedLevel) {
            reset();
            lastTrackedLevel = level;
        }

        boolean dragonAlive = resolveAndCacheDragonAlive(level);
        float targetPresence = dragonAlive ? 1.0F : 0.0F;
        if (!dragonPresenceSeeded) {
            prevDragonPresence = targetPresence;
            dragonPresence = targetPresence;
            dragonPresenceSeeded = true;
        } else {
            prevDragonPresence = dragonPresence;
            dragonPresence = approachFloat(dragonPresence, targetPresence, DRAGON_PRESENCE_STEP_PER_TICK);
        }

        if (!isEndFlashesEnabled() || dragonAlive) {
            if (STATE.isActive() || !ACTIVE_SOUNDS.isEmpty() || !STATE.getDeadStars().isEmpty()) {
                resetFlashState();
            }
            return;
        }

        for (int i = ACTIVE_SOUNDS.size() - 1; i >= 0; i--) {
            if (ACTIVE_SOUNDS.get(i).isStopped()) {
                ACTIVE_SOUNDS.remove(i);
            }
        }

        STATE.tick(level.getGameTime());

        boolean bindToDome = CelestialStarRenderer.isEndSkyEnabled() && CelestialStarRenderer.hasStars();
        int catalogVersion = bindToDome ? CelestialStarRenderer.getCatalogVersion() : Integer.MIN_VALUE;
        int slotCount = STATE.getSlotCount();
        for (int i = 0; i < slotCount; i++) {
            EndFlashState.FlashSlot slot = STATE.getSlot(i);
            if (bindToDome && slot.isActive() && !slot.isStarBound() && !slot.hasAttemptedBindForCatalog(catalogVersion)) {
                slot.markBindAttemptedForCatalog(catalogVersion);
                CelestialStarRenderer.bindEndFlashStar(level, STATE, slot);
            }
            if (slot.didTriggerSoundThisTick() && camera != null) {
                playDirectionalRumble(level, camera, slot);
            }
        }
    }

    /**
     * Returns smoothed Ender Dragon atmosphere presence in {@code [0.0, 1.0]}
     * ({@code 1.0} while the dragon is alive, fading smoothly to {@code 0.0} once slain).
     */
    public static float getDragonPresence(@Nullable ClientLevel level, float partialTick) {
        if (level == null || level.dimension() != Level.END) {
            return 0.0F;
        }
        if (!dragonPresenceSeeded || level != lastTrackedLevel) {
            return isDragonAlive(level) ? 1.0F : 0.0F;
        }
        float t = Math.max(0.0F, Math.min(1.0F, partialTick));
        return prevDragonPresence + t * (dragonPresence - prevDragonPresence);
    }

    /**
     * Returns End starry sky visibility in {@code [0.0, 1.0]} ({@code 0.0} while the Ender Dragon
     * is alive, revealing the starry celestial dome once slain).
     */
    public static float getEndSkyVisibility(@Nullable ClientLevel level, float partialTick) {
        return 1.0F - getDragonPresence(level, partialTick);
    }

    private static float approachFloat(float current, float target, float maxStep) {
        if (current < target) {
            return Math.min(target, current + maxStep);
        }
        if (current > target) {
            return Math.max(target, current - maxStep);
        }
        return target;
    }

    /**
     * Ensures any currently active flash slot is bound to a real catalog star once the star mesh
     * finishes loading on the render thread (handles late reload / first frame in The End).
     */
    public static void ensureActiveStarsBound(ClientLevel level) {
        if (!isEndFlashesEnabled()
                || !CelestialStarRenderer.isEndSkyEnabled()
                || !CelestialStarRenderer.hasStars()
                || isDragonAlive(level)) {
            return;
        }
        int catalogVersion = CelestialStarRenderer.getCatalogVersion();
        int slotCount = STATE.getSlotCount();
        for (int i = 0; i < slotCount; i++) {
            EndFlashState.FlashSlot slot = STATE.getSlot(i);
            if (slot.isActive() && !slot.isStarBound() && !slot.hasAttemptedBindForCatalog(catalogVersion)) {
                slot.markBindAttemptedForCatalog(catalogVersion);
                CelestialStarRenderer.bindEndFlashStar(level, STATE, slot);
            }
        }
    }

    /**
     * Packs currently exploding or temporarily extinguished/reappearing stars partitioned by
     * cube-map face ({@code 0..5}) into per-face {@code mat4[4]} uniform blocks
     * ({@code vec4(ux, uy, uz, visibilityMultiplier)} per column).
     *
     * @return the total number of suppressed/fading star entries written across all 6 faces.
     */
    public static int packSuppressedStarsByFace(
            ClientLevel level,
            float partialTick,
            Matrix4f[][] outFaceBlocks,
            int[] outFaceCounts
    ) {
        for (int f = 0; f < CelestialSphereMath.CUBE_FACE_COUNT; f++) {
            outFaceCounts[f] = 0;
        }
        if (level.dimension() != Level.END || !isEndFlashesEnabled() || isDragonAlive(level)) {
            return 0;
        }
        int totalCount = 0;
        int maxPerFace = outFaceBlocks[0].length * 4;

        // 1. Hide base-dome quads for all currently exploding stars until death handoff to deadStars
        int slotCount = STATE.getSlotCount();
        for (int i = 0; i < slotCount; i++) {
            EndFlashState.FlashSlot slot = STATE.getSlot(i);
            if (slot.isStarBound() && !slot.isDeathRecorded()) {
                float ux = slot.getUx();
                float uy = slot.getUy();
                float uz = slot.getUz();
                int face = CelestialSphereMath.cubeFaceOf(ux, uy, uz);
                int idx = outFaceCounts[face];
                if (idx < maxPerFace) {
                    writeDeadStarEntry(outFaceBlocks[face], idx, ux, uy, uz, 0.0F);
                    outFaceCounts[face] = idx + 1;
                    totalCount++;
                }
            }
        }

        // 2. Suppress or smoothly fade in recently dead stars
        long gameTime = level.getGameTime();
        List<EndFlashState.DeadStar> deadStars = STATE.getDeadStars();
        for (int i = 0; i < deadStars.size(); i++) {
            EndFlashState.DeadStar dead = deadStars.get(i);
            float vis = dead.visibilityAt(gameTime, partialTick);
            if (vis < 0.999F) {
                int face = CelestialSphereMath.cubeFaceOf(dead.ux(), dead.uy(), dead.uz());
                int idx = outFaceCounts[face];
                if (idx < maxPerFace) {
                    writeDeadStarEntry(outFaceBlocks[face], idx, dead.ux(), dead.uy(), dead.uz(), vis);
                    outFaceCounts[face] = idx + 1;
                    totalCount++;
                }
            }
        }
        return totalCount;
    }

    private static void writeDeadStarEntry(
            Matrix4f[] blocks,
            int entryIndex,
            float ux,
            float uy,
            float uz,
            float visibility
    ) {
        int blockIdx = entryIndex >>> 2;
        int colIdx = entryIndex & 3;
        blocks[blockIdx].setColumn(colIdx, SCRATCH_COL.set(ux, uy, uz, visibility));
    }

    public static float getClientWorldLightIntensity(@Nullable ClientLevel level, float partialTick) {
        if (level == null || level.dimension() != Level.END || !isEndFlashesEnabled() || isDragonAlive(level)) {
            return 0.0F;
        }
        float raw = STATE.getIntensity(partialTick);
        if (raw <= 0.0F) {
            return 0.0F;
        }
        Minecraft minecraft = Minecraft.getInstance();
        boolean hideFlashes = minecraft.options != null && minecraft.options.hideLightningFlash().get();
        return EndFlashMath.worldLightIntensity(raw, false, hideFlashes);
    }

    public static float getClientSkyFlashIntensity(@Nullable ClientLevel level, float partialTick) {
        if (level == null || level.dimension() != Level.END || !isEndFlashesEnabled() || isDragonAlive(level)) {
            return 0.0F;
        }
        float raw = STATE.getIntensity(partialTick);
        if (raw <= 0.0F) {
            return 0.0F;
        }
        return EndFlashMath.skySourceIntensity(raw, false);
    }

    public static float getClientSkySourceScale(@Nullable ClientLevel level) {
        if (level == null || level.dimension() != Level.END || !isEndFlashesEnabled() || isDragonAlive(level)) {
            return 0.0F;
        }
        return 1.0F;
    }

    public static float getXAngle() {
        return STATE.getXAngle();
    }

    public static float getYAngle() {
        return STATE.getYAngle();
    }

    /**
     * Returns {@code true} while The End's Ender Dragon is alive, using the authoritative server
     * sync snapshot when available and a once-per-tick cached boss-bar / loaded entity inspection
     * fallback on vanilla servers.
     */
    public static boolean isDragonAlive(@Nullable ClientLevel level) {
        Boolean synced = serverSyncedDragonAlive;
        if (synced != null) {
            return synced;
        }
        if (level == null) {
            return false;
        }
        long gameTime = level.getGameTime();
        if (level == cachedDragonAliveLevel && gameTime == cachedDragonAliveTick) {
            return cachedDragonAlive;
        }
        return resolveAndCacheDragonAlive(level);
    }

    private static boolean resolveAndCacheDragonAlive(ClientLevel level) {
        Boolean synced = serverSyncedDragonAlive;
        boolean alive;
        if (synced != null) {
            alive = synced;
        } else {
            alive = detectDragonAliveLocally(level);
        }
        cachedDragonAliveLevel = level;
        cachedDragonAliveTick = level.getGameTime();
        cachedDragonAlive = alive;
        return alive;
    }

    private static boolean detectDragonAliveLocally(ClientLevel level) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.gui != null
                && minecraft.gui.getBossOverlay() instanceof BossHealthOverlayAccess access
                && access.encantation$hasEndDragonBossBar()) {
            return true;
        }
        for (Entity entity : level.entitiesForRendering()) {
            if (entity instanceof EnderDragon dragon && dragon.isAlive()) {
                return true;
            }
        }
        return false;
    }

    private static void playDirectionalRumble(ClientLevel level, Camera camera, EndFlashState.FlashSlot slot) {
        if (slot.isStarBound() && CelestialStarRenderer.computeEndCelestialRotation(level, 1.0F, SCRATCH_ROT, SCRATCH_ZENITH)) {
            SCRATCH_DIR.set(slot.getUx(), slot.getUy(), slot.getUz());
            SCRATCH_ROT.transformDirection(SCRATCH_DIR);
        } else {
            EndFlashMath.directionVector(slot.getXAngle(), slot.getYAngle(), SCRATCH_DIR);
        }

        float volumeScale;
        float pitch;
        float seedUnit = (slot.getFlashSeed() & 0xFFL) / 255.0F;
        if (slot.slotIndex == 0) {
            volumeScale = 1.0F;
            pitch = 1.0F;
        } else if (slot.slotIndex == 1) {
            volumeScale = 0.80F;
            pitch = 0.94F + seedUnit * 0.14F;
        } else {
            volumeScale = 0.72F;
            pitch = 0.90F + seedUnit * 0.18F;
        }

        EndFlashSoundInstance instance = new EndFlashSoundInstance(
                ModSounds.END_FLASH.get(),
                camera,
                SCRATCH_DIR.x,
                SCRATCH_DIR.y,
                SCRATCH_DIR.z,
                volumeScale,
                pitch
        );
        ACTIVE_SOUNDS.add(instance);
        Minecraft.getInstance().getSoundManager().play(instance);
    }

    private static void stopActiveSounds() {
        for (EndFlashSoundInstance sound : ACTIVE_SOUNDS) {
            sound.cancel();
        }
        ACTIVE_SOUNDS.clear();
    }
}
