package com.encantation.mixin.client;

import com.encantation.client.render.BossHealthOverlayAccess;
import com.encantation.client.render.FogControlManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.client.gui.components.LerpingBossEvent;
import net.minecraft.world.BossEvent;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;
import java.util.UUID;

/**
 * Suppresses forced central End island world fog on the client (including when connected to
 * vanilla servers) so The End's celestial dome and configured End fog remain unobstructed,
 * while exposing Ender Dragon boss-bar presence as a fallback detector.
 */
@Mixin(BossHealthOverlay.class)
public abstract class BossHealthOverlayMixin implements BossHealthOverlayAccess {
    @Shadow
    @Final
    private Minecraft minecraft;

    @Shadow
    @Final
    Map<UUID, LerpingBossEvent> events;

    @Inject(method = "shouldCreateWorldFog", at = @At("HEAD"), cancellable = true)
    private void encantation$suppressEndBossFog(CallbackInfoReturnable<Boolean> cir) {
        if (this.minecraft.level != null
                && this.minecraft.level.dimension() == Level.END
                && FogControlManager.getSettings().removeEndBossFog()) {
            cir.setReturnValue(false);
        }
    }

    @Override
    public boolean encantation$hasEndDragonBossBar() {
        if (this.events.isEmpty()) {
            return false;
        }
        for (BossEvent bossEvent : this.events.values()) {
            if (bossEvent.getColor() == BossEvent.BossBarColor.PINK
                    && (bossEvent.shouldCreateWorldFog() || bossEvent.shouldPlayBossMusic())) {
                return true;
            }
        }
        return false;
    }
}
