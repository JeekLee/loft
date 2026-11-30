package com.jeeklee.loft.playback.application.port;

import com.jeeklee.loft.playback.application.dto.RealtimePlaybackState;
import org.jspecify.annotations.Nullable;

/** Enqueue only, including when called under a channel lock. */
public interface PlaybackRealtime {
    void empty(String connection);

    void publish(RealtimePlaybackState state);

    void reply(PlaybackAudience.Target target, @Nullable RealtimePlaybackState state);
}
