package com.jeeklee.loft.gathering.domain.model.gathering;

import com.jeeklee.loft.gathering.domain.exception.GatheringErrorCode;
import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.text.Normalizer;

@CheckReturnValue
public record GatheringTitle(String value) {
    public GatheringTitle {
        if (value == null) throw ExceptionCreator.create(GatheringErrorCode.INVALID_TEXT);

        value = Normalizer.normalize(value, Normalizer.Form.NFC).strip();
        int size = value.codePointCount(0, value.length());
        if (size < 1
                || size > 40
                || value.codePoints()
                        .anyMatch(cp -> (Character.isISOControl(cp)
                                || Character.getType(cp) == Character.LINE_SEPARATOR
                                || Character.getType(cp) == Character.PARAGRAPH_SEPARATOR)))
            throw ExceptionCreator.create(GatheringErrorCode.INVALID_TEXT);
    }

    public static GatheringTitle of(String value) {
        return new GatheringTitle(value);
    }
}
