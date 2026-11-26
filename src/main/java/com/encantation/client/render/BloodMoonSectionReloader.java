package com.encantation.client.render;

/**
 * Implemented by {@code LevelRendererMixin} to incrementally re-mesh only water-containing
 * render sections across a bounded per-tick budget when the Blood Moon water tint changes.
 */
public interface BloodMoonSectionReloader {
    void encantation$scheduleWaterSectionReload();

    void encantation$tickBloodMoonSectionReload();

    void encantation$clearBloodMoonSectionReload();
}
