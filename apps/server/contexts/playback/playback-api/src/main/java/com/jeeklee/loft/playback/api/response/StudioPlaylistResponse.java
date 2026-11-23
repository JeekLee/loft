package com.jeeklee.loft.playback.api.response;

import com.jeeklee.loft.playback.application.service.StudioPlaylistService.Playlist;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import org.jspecify.annotations.Nullable;

@Schema(name = "StudioPlaylist")
public record StudioPlaylistResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String studioId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<PlaybackItemResponse> items,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int max,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
        String nowPlayingItemId) {
    public static StudioPlaylistResponse of(Playlist playlist) {
        return new StudioPlaylistResponse(
                playlist.studioId(),
                playlist.items().stream().map(PlaybackItemResponse::of).toList(),
                playlist.max(),
                playlist.nowPlayingItemId() == null
                        ? null
                        : playlist.nowPlayingItemId().value());
    }
}
