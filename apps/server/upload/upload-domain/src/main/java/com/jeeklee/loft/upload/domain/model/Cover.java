package com.jeeklee.loft.upload.domain.model;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.upload.domain.exception.UploadErrorCode;
import java.util.Objects;

/** A stored cover image: jpg, png or webp of 1 byte to {@value UploadLimits#MAX_COVER_BYTES} bytes. */
public record Cover(CoverFormat format, long sizeBytes) {

    public Cover {
        Objects.requireNonNull(format, "format");
        if (sizeBytes < 1 || sizeBytes > UploadLimits.MAX_COVER_BYTES) {
            throw ExceptionCreator.create(UploadErrorCode.INVALID_COVER);
        }
    }
}
