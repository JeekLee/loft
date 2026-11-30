package com.jeeklee.loft.world.api.internal;

import org.jspecify.annotations.Nullable;

/** Playback's FIFO reply fence and enqueue-only stage/sign commands. */
public interface WorldPlaybackAccess {
    @Nullable
    Target target(String user, String connection);

    void direct(Target target, byte[] frame);

    void begin(String studio, String item, String performer);

    void end(String studio, String item);

    void sign(String studio, String sign);

    record Target(String user, String connection, @Nullable String channel, long generation, long epoch) {}
}
