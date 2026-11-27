package com.encantation.client.sound;

import com.encantation.client.render.EndFlashManager;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Directional ticking sound instance for End Flashes, modeled after vanilla Minecraft 1.21.9's
 * {@code EndLightFlashSoundInstance}. Keeps each rumble anchored along its exploding star's sky
 * direction vector relative to the camera as the player moves or flies.
 */
public final class EndFlashSoundInstance extends AbstractTickableSoundInstance {
    private static final double ANCHOR_DISTANCE = 8.0D;
    private static final float BASE_VOLUME = 1.8F;

    private final double dirX;
    private final double dirY;
    private final double dirZ;

    public EndFlashSoundInstance(SoundEvent soundEvent, Camera camera, float dirX, float dirY, float dirZ) {
        this(soundEvent, camera, dirX, dirY, dirZ, 1.0F, 1.0F);
    }

    public EndFlashSoundInstance(
            SoundEvent soundEvent,
            Camera camera,
            float dirX,
            float dirY,
            float dirZ,
            float volumeScale,
            float pitch
    ) {
        super(soundEvent, SoundSource.WEATHER, SoundInstance.createUnseededRandom());
        this.dirX = dirX;
        this.dirY = dirY;
        this.dirZ = dirZ;
        this.volume = BASE_VOLUME * Math.max(0.1F, volumeScale);
        this.pitch = Math.max(0.5F, Math.min(2.0F, pitch));
        this.looping = false;
        this.delay = 0;
        this.attenuation = Attenuation.LINEAR;
        this.relative = false;
        updatePosition(camera);
    }

    @Override
    public void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || level.dimension() != Level.END || !EndFlashManager.isEndFlashesEnabled()) {
            this.stop();
            return;
        }
        updatePosition(minecraft.gameRenderer.getMainCamera());
    }

    public void cancel() {
        this.stop();
    }

    private void updatePosition(Camera camera) {
        Vec3 camPos = camera.getPosition();
        this.x = camPos.x + this.dirX * ANCHOR_DISTANCE;
        this.y = camPos.y + this.dirY * ANCHOR_DISTANCE;
        this.z = camPos.z + this.dirZ * ANCHOR_DISTANCE;
    }
}
