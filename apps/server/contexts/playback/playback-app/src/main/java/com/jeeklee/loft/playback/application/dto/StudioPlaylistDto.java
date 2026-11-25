package com.jeeklee.loft.playback.application.dto;

import com.jeeklee.loft.playback.application.service.StudioPlaylistService.Playlist;
import java.util.List;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

public record StudioPlaylistDto(
        @NonNull String studioId,
        @NonNull List<PlaybackItemDto> items,
        int max,

        @Nullable String nowPlayingItemId) {
    public static StudioPlaylistDto of(Playlist playlist) {
        return new StudioPlaylistDto(
                playlist.studioId(),
                playlist.items().stream().map(PlaybackItemDto::of).toList(),
                playlist.max(),
                playlist.nowPlayingItemId() == null
                        ? null
                        : playlist.nowPlayingItemId().value());
    }
}
