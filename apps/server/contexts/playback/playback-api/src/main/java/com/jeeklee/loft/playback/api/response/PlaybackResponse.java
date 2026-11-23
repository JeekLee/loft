package com.jeeklee.loft.playback.api.response;

import com.jeeklee.loft.playback.application.service.NowPlayingView;
import com.jeeklee.loft.playback.application.service.PlaybackStateView;
import com.jeeklee.loft.playback.domain.model.channel.QueuePolicy;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A channel's full state ({@code PlaybackDto} in the M5 plan; the same content as the {@code PlaybackState} push).
 * {@code nowPlaying} is required and nullable; {@code PlaybackApiGroupConfig} rewrites it to
 * {@code oneOf: [NowPlaying, null]}.
 */
@Schema(name = "Playback")
public record PlaybackResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "studio:<studioId> or hall")
        String channelId,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                description = "Strictly increasing per channel, also across restarts")
        long version,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true, description = "null when nothing plays")
        @Nullable
        NowPlayingResponse nowPlaying,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                description = "A queue's waiting items; the hall's whole playlist")
        List<PlaybackItemResponse> upcoming,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "D setting, applies from the next item")
        int listenerDelayMs,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) QueuePolicy queuePolicy,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<PlaybackItemResponse> playlistNext,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int playlistSize,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int playlistIndex) {

    public static PlaybackResponse of(PlaybackStateView state) {
        NowPlayingView now = state.nowPlaying();
        return new PlaybackResponse(
                state.channelId().value(),
                state.version(),
                now == null ? null : NowPlayingResponse.of(now),
                state.upcoming().stream().map(PlaybackItemResponse::of).toList(),
                state.listenerDelayMs(),
                state.queuePolicy(),
                state.playlistNext().stream().map(PlaybackItemResponse::of).toList(),
                state.playlistSize(),
                state.playlistIndex());
    }
}
