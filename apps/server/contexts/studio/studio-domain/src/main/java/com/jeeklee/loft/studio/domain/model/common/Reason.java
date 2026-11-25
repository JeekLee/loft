package com.jeeklee.loft.studio.domain.model.common;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import com.jeeklee.loft.studio.domain.support.Text;
import lombok.NonNull;

/** An admin's reason for a rejection or a revoke, shown to the user: NFC, trimmed, 1-200 code points. */
public record Reason(@NonNull String value) {

    public static final int MAX_LENGTH = 200;

    public Reason {
        int length = Text.length(value);
        if (length < 1 || length > MAX_LENGTH) {
            throw ExceptionCreator.create(StudioErrorCode.INVALID_REASON);
        }
    }

    /**
     * Normalizes and validates {@code raw}.
     *
     * @throws com.jeeklee.loft.shared.exception.BadRequestException {@code STU-014}
     */
    public static Reason of(String raw) {
        return new Reason(Text.normalize(raw));
    }

    @Override
    public String toString() {
        return value;
    }
}
