package com.jeeklee.loft.playback.application.dto;

import java.util.List;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

/** Primitive presentation contract; playback domain values never cross into its API. */
public record RealtimePlaybackState(
        @NonNull String channelId,
        @Nullable String studioId,
        long version,
        @Nullable Playing nowPlaying,
        @NonNull List<Item> upcoming,
        int listenerDelayMs,
        @NonNull String queuePolicy,
        @NonNull List<Item> playlistNext,
        int playlistSize,
        int playlistIndex) {
    public static RealtimePlaybackState of(PlaybackStateView view) {
        var playing = view.nowPlaying();
        return new RealtimePlaybackState(
                view.channelId().value(),
                view.channelId().studioId().orElse(null),
                view.version(),
                playing == null
                        ? null
                        : new Playing(
                                item(playing.item()),
                                playing.startedAtServerMs(),
                                playing.delayMs(),
                                playing.fromPlaylist()),
                view.upcoming().stream().map(RealtimePlaybackState::item).toList(),
                view.listenerDelayMs(),
                view.queuePolicy().name(),
                view.playlistNext().stream().map(RealtimePlaybackState::item).toList(),
                view.playlistSize(),
                view.playlistIndex());
    }

    private static Item item(ItemView item) {
        return new Item(
                item.id().value(),
                item.source().name(),
                item.sourceRef(),
                item.title(),
                item.durationMs(),
                item.thumbnailUrl(),
                item.addedBy().value(),
                item.addedByName(),
                item.perform(),
                item.hasCover(),
                item.sourceUrl());
    }

    public record Playing(@NonNull Item item, long startedAtServerMs, int delayMs, boolean fromPlaylist) {}

    public record Item(
            @NonNull String id,
            @NonNull String source,
            @NonNull String sourceRef,
            @NonNull String title,
            int durationMs,
            @Nullable String thumbnailUrl,
            @NonNull String addedBy,
            @NonNull String addedByName,
            boolean perform,
            boolean hasCover,
            @Nullable String sourceUrl) {}
}
