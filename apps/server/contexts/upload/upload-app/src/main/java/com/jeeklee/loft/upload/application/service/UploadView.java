package com.jeeklee.loft.upload.application.service;

import com.jeeklee.loft.upload.domain.model.common.MemberId;
import com.jeeklee.loft.upload.domain.model.upload.Upload;
import com.jeeklee.loft.upload.domain.model.upload.UploadId;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * An upload as other code and BCs see it (no URLs).
 *
 * @param coverKey the cover's object key, or null without a cover (lets {@link UploadQueries#coverUrl(UploadView)}
 *     sign a URL without reading the row again)
 */
public record UploadView(
        UploadId uploadId,
        MemberId ownerId,
        String title,
        long durationMs,
        long sizeBytes,
        boolean hasCover,
        @Nullable Integer encoderDelaySamples,
        @Nullable Integer encoderPaddingSamples,
        Instant createdAt,
        @Nullable String coverKey) {

    static UploadView of(Upload upload) {
        return new UploadView(
                upload.id(),
                upload.owner(),
                upload.title().value(),
                upload.durationMs(),
                upload.sizeBytes(),
                upload.cover() != null,
                upload.audio().encoderDelaySamples(),
                upload.audio().encoderPaddingSamples(),
                upload.createdAt(),
                upload.coverKey().orElse(null));
    }
}
