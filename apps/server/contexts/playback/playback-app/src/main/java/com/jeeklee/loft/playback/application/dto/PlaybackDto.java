package com.jeeklee.loft.playback.application.dto;

import java.util.List;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * A channel's full state ({@code PlaybackDto} in the M5 plan; the same content as the {@code PlaybackState} push).
 * {@code nowPlaying} is required and nullable; {@code PlaybackApiGroupConfig} rewrites it to
 * {@code oneOf: [NowPlaying, null]}.
 */
public record PlaybackDto(
        @NonNull String channelId,

        long version,

        @Nullable NowPlayingDto nowPlaying,

        @NonNull List<PlaybackItemDto> upcoming,

        int listenerDelayMs,

        @NonNull String queuePolicy,
        @NonNull List<PlaybackItemDto> playlistNext,
        int playlistSize,
        int playlistIndex) {

    public static PlaybackDto of(PlaybackStateView state) {
        NowPlayingView now = state.nowPlaying();
        return new PlaybackDto(
                state.channelId().value(),
                state.version(),
                now == null ? null : NowPlayingDto.of(now),
                state.upcoming().stream().map(PlaybackItemDto::of).toList(),
                state.listenerDelayMs(),
                state.queuePolicy().name(),
                state.playlistNext().stream().map(PlaybackItemDto::of).toList(),
                state.playlistSize(),
                state.playlistIndex());
    }
}
