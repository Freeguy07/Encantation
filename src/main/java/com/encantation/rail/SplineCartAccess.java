package com.encantation.rail;

/**
 * Duck interface implemented by {@code AbstractMinecartMixin} exposing per-cart unified engine state.
 */
public interface SplineCartAccess {
    MinecartEngineState encantation$getEngineState();
}
