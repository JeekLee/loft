package com.jeeklee.loft.playback.application.dto;

import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.channel.QueuePolicy;
import java.util.List;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * A channel's full state (proto {@code PlaybackState}, HTTP {@code PlaybackDto}; ruling R3).
 *
 * @param version strictly increasing per channel, also across restarts (boot epoch ms × 1000 + a counter, ruling
 *     R12); a client drops a state whose version is not above the last one it applied
 * @param nowPlaying null when nothing plays
 * @param upcoming a queue's waiting items; the hall's whole playlist (see {@code PlaybackChannel.upcoming})
 * @param listenerDelayMs the channel's delay setting (applies from the next item)
 * @param queuePolicy the allocated queue permission setting; ANYONE for public studios and the hall
 */
public record PlaybackStateView(
        @NonNull ChannelId channelId,
        long version,
        @Nullable NowPlayingView nowPlaying,
        @NonNull List<ItemView> upcoming,
        int listenerDelayMs,
        @NonNull QueuePolicy queuePolicy,
        @NonNull List<ItemView> playlistNext,
        int playlistSize,
        int playlistIndex) {

    public PlaybackStateView(
            ChannelId channelId,
            long version,
            @Nullable NowPlayingView nowPlaying,
            List<ItemView> upcoming,
            int listenerDelayMs,
            QueuePolicy queuePolicy) {
        this(channelId, version, nowPlaying, upcoming, listenerDelayMs, queuePolicy, List.of(), 0, 0);
    }

    public PlaybackStateView(
            ChannelId channelId,
            long version,
            @Nullable NowPlayingView nowPlaying,
            List<ItemView> upcoming,
            int listenerDelayMs) {
        this(channelId, version, nowPlaying, upcoming, listenerDelayMs, QueuePolicy.ANYONE);
    }

    public PlaybackStateView {
        upcoming = List.copyOf(upcoming);
        playlistNext = List.copyOf(playlistNext);
    }
}
