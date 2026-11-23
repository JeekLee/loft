package com.jeeklee.loft.gathering.domain.model.gathering;

import com.jeeklee.loft.gathering.domain.exception.GatheringErrorCode;
import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.text.Normalizer;

@CheckReturnValue
public record GatheringDescription(String value) {
    public GatheringDescription {
        if (value == null) throw ExceptionCreator.create(GatheringErrorCode.INVALID_TEXT);
        value = value.replace("\r\n", "\n");
        value = Normalizer.normalize(value, Normalizer.Form.NFC).strip();
        int size = value.codePointCount(0, value.length());
        if (size < 0
                || size > 300
                || value.codePoints()
                        .anyMatch(cp -> cp != '\n'
                                && (Character.isISOControl(cp)
                                        || Character.getType(cp) == Character.LINE_SEPARATOR
                                        || Character.getType(cp) == Character.PARAGRAPH_SEPARATOR)))
            throw ExceptionCreator.create(GatheringErrorCode.INVALID_TEXT);
    }

    public static GatheringDescription of(String value) {
        return new GatheringDescription(value);
    }
}
