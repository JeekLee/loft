package com.jeeklee.loft.playback.application.dto;

import lombok.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * A queue or playlist item ({@code ItemDto} in the M5 plan, {@code PlaybackItemDto} in the web's mock). Never a
 * media URL (ruling R9): an upload's audio comes from {@code GET /api/playback/items/{id}/media}.
 */
public record PlaybackItemDto(
        @NonNull String id,

        @NonNull String source,

        @NonNull String sourceRef,

        @NonNull String title,
        int durationMs,

        @Nullable String thumbnailUrl,

        @NonNull PlaybackAddedByDto addedBy,
        boolean perform,
        boolean hasCover,

        @Nullable String sourceUrl) {

    public static PlaybackItemDto of(ItemView item) {
        return new PlaybackItemDto(
                item.id().value(),
                item.source().name(),
                item.sourceRef(),
                item.title(),
                item.durationMs(),
                item.thumbnailUrl(),
                new PlaybackAddedByDto(item.addedBy().value(), item.addedByName()),
                item.perform(),
                item.hasCover(),
                item.sourceUrl());
    }
}
