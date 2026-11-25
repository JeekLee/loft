package com.jeeklee.loft.playback.api.response;

import com.jeeklee.loft.playback.application.dto.PlaybackItemDto;
import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/**
 * A queue or playlist item ({@code ItemDto} in the M5 plan, {@code PlaybackItemDto} in the web's mock). Never a
 * media URL (ruling R9): an upload's audio comes from {@code GET /api/playback/items/{id}/media}.
 */
@Schema(name = "PlaybackItem")
public record PlaybackItemResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Item id (UUID v7)")
        String id,

        @Schema(
                allowableValues = {"UPLOAD", "SOUNDCLOUD"},
                requiredMode = Schema.RequiredMode.REQUIRED)
        String source,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "SoundCloud numeric track id or upload id")
        String sourceRef,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String title,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int durationMs,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                nullable = true,
                description = "SoundCloud public thumbnail; null for an upload")
        @Nullable
        String thumbnailUrl,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) PlaybackAddedByResponse addedBy,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean perform,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean hasCover,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                nullable = true,
                description = "Canonical SoundCloud permalink for the credit link; null for other sources")
        @Nullable
        String sourceUrl) {

    public static PlaybackItemResponse of(PlaybackItemDto item) {
        return new PlaybackItemResponse(
                item.id(),
                item.source(),
                item.sourceRef(),
                item.title(),
                item.durationMs(),
                item.thumbnailUrl(),
                new PlaybackAddedByResponse(item.addedBy().id(), item.addedBy().name()),
                item.perform(),
                item.hasCover(),
                item.sourceUrl());
    }
}
