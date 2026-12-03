package com.encantation.rail;

/**
 * Duck interface implemented on {@code MinecartFurnace} via mixin to expose fuel-tiered top speeds
 * and push direction uniformly to both vanilla rail physics and 3D spline physics.
 */
public interface FurnaceCartAccess {
    boolean encantation$hasFuel();

    double encantation$getFuelMaxSpeed(boolean inWater);

    double encantation$getPushX();

    double encantation$getPushZ();

    void encantation$setPushDir(double x, double z);
}
