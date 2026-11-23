package com.jeeklee.loft.upload.domain.model.upload;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.upload.domain.exception.UploadErrorCode;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * A stored cover image: jpg, png or webp of 1 byte to {@value UploadLimits#MAX_COVER_BYTES} bytes.
 *
 * @param token 16 lowercase hex digits, new for every stored cover: the object key {@code
 *     covers/<uploadId>-<token>.<ext>} is never reused, so removing an old cover (queued, retried later) can never
 *     hit a newer one, and a replacement never overwrites the live object before its transaction commits
 */
public record Cover(CoverFormat format, long sizeBytes, String token) {

    private static final Pattern TOKEN = Pattern.compile("[0-9a-f]{16}");

    public Cover {
        Objects.requireNonNull(format, "format");
        Objects.requireNonNull(token, "token");
        if (sizeBytes < 1 || sizeBytes > UploadLimits.MAX_COVER_BYTES) {
            throw ExceptionCreator.create(UploadErrorCode.INVALID_COVER);
        }
        if (!TOKEN.matcher(token).matches()) {
            throw new IllegalArgumentException("A cover token is 16 lowercase hex digits");
        }
    }

    /** {@code covers/<uploadId>-<token>.<ext>}. */
    public String key(UploadId upload) {
        return "covers/" + upload.value() + "-" + token + "." + format.extension();
    }
}
