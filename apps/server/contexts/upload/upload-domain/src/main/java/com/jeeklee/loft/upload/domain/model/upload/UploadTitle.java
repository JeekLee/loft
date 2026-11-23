package com.jeeklee.loft.upload.domain.model.upload;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.upload.domain.exception.UploadErrorCode;
import java.util.Objects;

/** The title of an upload: trimmed, 1-{@value UploadLimits#MAX_TITLE_CODE_POINTS} code points. */
public record UploadTitle(String value) {

    /** Used when neither the user, the ID3 tag nor the file name gives a title. */
    static final String FALLBACK = "Untitled";

    public UploadTitle {
        Objects.requireNonNull(value, "value");
        int length = value.codePointCount(0, value.length());
        if (!value.equals(value.strip()) || length < 1 || length > UploadLimits.MAX_TITLE_CODE_POINTS) {
            throw ExceptionCreator.create(UploadErrorCode.INVALID_TITLE);
        }
    }

    /**
     * A title a user typed.
     *
     * @throws com.jeeklee.loft.shared.exception.BadRequestException {@code UPL-006} empty after trimming or longer
     *     than 100 code points
     */
    public static UploadTitle of(String raw) {
        return new UploadTitle(raw.strip());
    }

    /**
     * A title derived from the file (ID3 tag or file name): trimmed and cut to 100 code points instead of refused;
     * {@value #FALLBACK} when nothing is left.
     */
    public static UploadTitle derived(String raw) {
        String stripped = raw.strip();
        if (stripped.isEmpty()) {
            return new UploadTitle(FALLBACK);
        }
        int length = stripped.codePointCount(0, stripped.length());
        if (length > UploadLimits.MAX_TITLE_CODE_POINTS) {
            stripped = stripped.substring(0, stripped.offsetByCodePoints(0, UploadLimits.MAX_TITLE_CODE_POINTS))
                    .strip();
        }
        return new UploadTitle(stripped);
    }

    @Override
    public String toString() {
        return value;
    }
}
