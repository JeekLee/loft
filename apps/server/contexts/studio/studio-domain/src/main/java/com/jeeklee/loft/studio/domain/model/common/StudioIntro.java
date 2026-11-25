package com.jeeklee.loft.studio.domain.model.common;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import com.jeeklee.loft.studio.domain.support.Text;
import lombok.NonNull;

/** A studio's introduction: NFC, trimmed, 0-200 code points; line breaks allowed. */
public record StudioIntro(@NonNull String value) {

    public static final int MAX_LENGTH = 200;

    public StudioIntro {
        if (Text.length(value) > MAX_LENGTH) {
            throw ExceptionCreator.create(StudioErrorCode.INVALID_STUDIO_INTRO);
        }
    }

    /**
     * Normalizes and validates {@code raw}.
     *
     * @throws com.jeeklee.loft.shared.exception.BadRequestException {@code STU-010}
     */
    public static StudioIntro of(String raw) {
        return new StudioIntro(Text.normalize(raw));
    }

    @Override
    public String toString() {
        return value;
    }
}
