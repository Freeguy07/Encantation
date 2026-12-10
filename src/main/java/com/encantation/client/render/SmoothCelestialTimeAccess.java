package com.encantation.client.render;

/**
 * Duck interface implemented by {@code ClientLevelMixin} exposing allocation-free smoothed
 * continuous day-time values to client sky and atmosphere renderers.
 */
public interface SmoothCelestialTimeAccess {
    long encantation$getSmoothDayTimeWhole(float partialTick);

    double encantation$getSmoothDayTimeFraction(float partialTick);

    double encantation$getSmoothTimeOfDayTicks(float partialTick);
}
