package com.jeeklee.loft.playback.application.port;

import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/** Current world facts and FIFO delivery, implemented through world's internal API by playback infra. */
public interface PlaybackAudience {
    String worldId();

    String hallFloor();

    Optional<String> channelOf(String user);

    Set<String> connections(String channel);

    @Nullable
    Target target(String user, String connection);

    void direct(String connection, byte[] frame);

    void direct(Target target, byte[] frame);

    record Target(String user, String connection, @Nullable String channel, long generation, long epoch) {}
}
