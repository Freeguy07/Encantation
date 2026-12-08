package com.encantation.boat;

import org.joml.Quaternionf;

/**
 * Duck interface implemented by {@link com.encantation.mixin.BoatMixin} exposing client-side
 * interpolated airborne tilt state to {@link com.encantation.mixin.client.BoatRendererMixin}.
 */
public interface BoatTiltAccess {
    boolean encantation$hasActiveAirTilt();

    Quaternionf encantation$getInterpolatedAirTilt(float partialTick, Quaternionf out);
}
