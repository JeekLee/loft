package com.jeeklee.loft.track.application.dto;

import java.net.URI;
import java.time.Instant;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

public record UploadDto(
        @NonNull String uploadId,
        @NonNull String ownerId,
        @NonNull String title,
        long durationMs,
        long sizeBytes,
        boolean hasCover,
        @Nullable Integer encoderDelaySamples,
        @Nullable Integer encoderPaddingSamples,
        @NonNull Instant createdAt,
        @Nullable URI coverUrl) {
    public static UploadDto of(TrackView view, @Nullable URI coverUrl) {
        return new UploadDto(
                view.uploadId().value(),
                view.ownerId().value(),
                view.title(),
                view.durationMs(),
                view.sizeBytes(),
                view.hasCover(),
                view.encoderDelaySamples(),
                view.encoderPaddingSamples(),
                view.createdAt(),
                coverUrl);
    }
}
