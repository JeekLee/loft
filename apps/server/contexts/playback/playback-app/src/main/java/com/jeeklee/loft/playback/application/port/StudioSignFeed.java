package com.jeeklee.loft.playback.application.port;

import com.jeeklee.loft.playback.application.service.PlaybackStateView;

/** Enqueues committed state; implementation must never call world synchronously under the channel lock. */
@FunctionalInterface
public interface StudioSignFeed {
    StudioSignFeed DISABLED = state -> {};

    void publish(PlaybackStateView state);
}
