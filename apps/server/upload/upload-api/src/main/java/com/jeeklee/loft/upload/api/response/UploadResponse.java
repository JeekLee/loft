package com.jeeklee.loft.upload.api.response;

import com.jeeklee.loft.upload.application.service.UploadView;
import com.jeeklee.loft.upload.domain.model.LyricsKind;
import io.swagger.v3.oas.annotations.media.Schema;
import java.net.URI;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** One of my uploads ({@code UploadDto} in the plan). */
@Schema(name = "Upload")
public record UploadResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Upload id (UUID string)")
        String id,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "밤편지")
        String title,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Length in milliseconds")
        long durationMs,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "The mp3's size in bytes")
        long sizeBytes,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                allowableValues = {"NONE", "TEXT", "LRC"})
        LyricsKind lyricsKind,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean hasCover,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                types = {"string", "null"},
                description = "A read URL of the cover that works for about an hour; null without a cover")
        @Nullable
        String coverUrl,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, format = "date-time")
        Instant createdAt) {

    public static UploadResponse of(UploadView view, @Nullable URI coverUrl) {
        return new UploadResponse(
                view.uploadId().value(),
                view.title(),
                view.durationMs(),
                view.sizeBytes(),
                view.lyricsKind(),
                view.hasCover(),
                coverUrl == null ? null : coverUrl.toString(),
                view.createdAt());
    }
}
