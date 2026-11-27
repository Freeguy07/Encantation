package com.encantation.lighting;

/**
 * Duck-typed interface mixed into {@link net.minecraft.world.level.dimension.end.EndDragonFight}
 * to expose whether the Ender Dragon is currently alive.
 */
public interface EndDragonFightState {
    boolean encantation$isDragonAlive();
}
