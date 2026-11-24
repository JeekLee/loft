package com.jeeklee.loft.library.application.service;

import com.jeeklee.loft.library.domain.model.common.MemberId;
import com.jeeklee.loft.library.domain.model.track.TrackId;
import com.jeeklee.loft.library.domain.model.track.UploadTrack;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * An upload as other code and BCs see it (no URLs).
 *
 * @param coverKey the cover's object key, or null without a cover (lets {@link TrackQueries#coverUrl(TrackView)}
 *     sign a URL without reading the row again)
 */
public record TrackView(
        TrackId uploadId,
        MemberId ownerId,
        String title,
        long durationMs,
        long sizeBytes,
        boolean hasCover,
        @Nullable Integer encoderDelaySamples,
        @Nullable Integer encoderPaddingSamples,
        Instant createdAt,
        @Nullable String coverKey) {

    static TrackView of(UploadTrack upload) {
        return new TrackView(
                upload.id(),
                upload.owner(),
                upload.title(),
                upload.durationMs(),
                upload.sizeBytes(),
                upload.cover() != null,
                upload.audio().encoderDelaySamples(),
                upload.audio().encoderPaddingSamples(),
                upload.createdAt(),
                upload.coverKey().orElse(null));
    }
}
