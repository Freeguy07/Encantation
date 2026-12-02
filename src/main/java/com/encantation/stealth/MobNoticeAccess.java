package com.encantation.stealth;

/**
 * Lightweight per-mob transient notice-sound timestamp accessor implemented by {@code MobMixin}.
 */
public interface MobNoticeAccess {
    long encantation$getLastNoticeSoundTick();

    void encantation$setLastNoticeSoundTick(long gameTime);
}
