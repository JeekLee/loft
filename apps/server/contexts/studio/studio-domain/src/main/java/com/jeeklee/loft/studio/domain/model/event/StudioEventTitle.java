package com.jeeklee.loft.studio.domain.model.event;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.domain.exception.StudioEventErrorCode;
import java.text.Normalizer;
import lombok.NonNull;

@CheckReturnValue
public record StudioEventTitle(@NonNull String value) {
    public StudioEventTitle {
        if (value == null) throw ExceptionCreator.create(StudioEventErrorCode.INVALID_TEXT);

        value = Normalizer.normalize(value, Normalizer.Form.NFC).strip();
        int size = value.codePointCount(0, value.length());
        if (size < 1
                || size > 40
                || value.codePoints()
                        .anyMatch(cp -> (Character.isISOControl(cp)
                                || Character.getType(cp) == Character.LINE_SEPARATOR
                                || Character.getType(cp) == Character.PARAGRAPH_SEPARATOR)))
            throw ExceptionCreator.create(StudioEventErrorCode.INVALID_TEXT);
    }

    public static StudioEventTitle of(String value) {
        return new StudioEventTitle(value);
    }
}
