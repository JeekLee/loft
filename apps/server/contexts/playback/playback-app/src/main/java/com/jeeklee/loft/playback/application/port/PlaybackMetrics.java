package com.jeeklee.loft.playback.application.port;

import com.jeeklee.loft.playback.domain.model.channel.ChannelId;

/** Nonblocking server timing observations, separate from playback's authoritative state. */
public interface PlaybackMetrics {
    void advanceLateness(long millis);

    void boost(ChannelId channel, int millis);

    void forget(ChannelId channel);

    void sweepFixed(String kind);

    Runnable lockWait();

    void pushQueue(java.util.function.IntSupplier depth);

    void pushDropped();

    PlaybackMetrics NONE = new PlaybackMetrics() {
        @Override
        public void advanceLateness(long millis) {}

        @Override
        public void boost(ChannelId channel, int millis) {}

        @Override
        public void forget(ChannelId channel) {}

        @Override
        public void sweepFixed(String kind) {}

        @Override
        public Runnable lockWait() {
            return () -> {};
        }

        @Override
        public void pushQueue(java.util.function.IntSupplier depth) {}

        @Override
        public void pushDropped() {}
    };
}
