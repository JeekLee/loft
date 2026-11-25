package com.jeeklee.loft.studio.domain.model.studio;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import java.text.Normalizer;
import lombok.NonNull;

/** Public door text, separate from the private allocation application introduction. */
public record DoorIntro(@NonNull String value) {
    public DoorIntro {
        if (value == null) throw ExceptionCreator.create(StudioErrorCode.INVALID_DOOR_INTRO);
        value = Normalizer.normalize(value, Normalizer.Form.NFC)
                .replaceAll("\\R", " ")
                .strip();
        if (value.codePointCount(0, value.length()) > 80)
            throw ExceptionCreator.create(StudioErrorCode.INVALID_DOOR_INTRO);
    }

    public static DoorIntro of(String value) {
        return new DoorIntro(value);
    }
}
