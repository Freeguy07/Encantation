package com.encantation.client.render;

/**
 * Duck-typed interface mixed into {@link net.minecraft.client.gui.components.BossHealthOverlay}
 * to detect an active Ender Dragon boss bar as a vanilla-server fallback.
 */
public interface BossHealthOverlayAccess {
    boolean encantation$hasEndDragonBossBar();
}
