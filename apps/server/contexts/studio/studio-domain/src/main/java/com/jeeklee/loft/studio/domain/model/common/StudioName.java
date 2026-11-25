package com.jeeklee.loft.studio.domain.model.common;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import com.jeeklee.loft.studio.domain.support.Text;
import lombok.NonNull;

/** A studio's name: NFC, trimmed, 1-20 code points, one line (no line breaks or control characters). */
public record StudioName(@NonNull String value) {

    public static final int MAX_LENGTH = 20;

    public StudioName {
        int length = Text.length(value);
        if (length < 1 || length > MAX_LENGTH || Text.hasControlOrLineBreak(value) || !value.equals(value.strip())) {
            throw ExceptionCreator.create(StudioErrorCode.INVALID_STUDIO_NAME);
        }
    }

    /**
     * Normalizes and validates {@code raw}.
     *
     * @throws com.jeeklee.loft.shared.exception.BadRequestException {@code STU-009}
     */
    public static StudioName of(String raw) {
        return new StudioName(Text.normalize(raw));
    }

    @Override
    public String toString() {
        return value;
    }
}
