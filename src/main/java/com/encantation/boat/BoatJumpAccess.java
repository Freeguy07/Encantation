package com.encantation.boat;

/**
 * Duck interface implemented by {@link com.encantation.mixin.BoatMixin} exposing boat jump charge
 * queueing, cooldown, and surface-eligibility queries to the client jump controller.
 */
public interface BoatJumpAccess {
    void encantation$queuePendingJump(float jumpScale);

    int encantation$getJumpCooldownTicks();

    boolean encantation$canJumpFromCurrentStatus();
}
