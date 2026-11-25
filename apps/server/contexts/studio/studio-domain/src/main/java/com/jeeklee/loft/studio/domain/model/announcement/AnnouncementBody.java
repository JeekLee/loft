package com.jeeklee.loft.studio.domain.model.announcement;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import com.jeeklee.loft.studio.domain.support.Text;
import lombok.NonNull;

@CheckReturnValue
public record AnnouncementBody(@NonNull String value) {
    public AnnouncementBody {
        if (value == null) throw ExceptionCreator.create(StudioErrorCode.INVALID_ANNOUNCEMENT_TEXT);
        value = Text.normalize(value.replace("\r\n", "\n"));
        if (Text.length(value) > 300
                || value.codePoints()
                        .anyMatch(cp -> cp != '\n'
                                && (Character.isISOControl(cp)
                                        || Character.getType(cp) == Character.LINE_SEPARATOR
                                        || Character.getType(cp) == Character.PARAGRAPH_SEPARATOR)))
            throw ExceptionCreator.create(StudioErrorCode.INVALID_ANNOUNCEMENT_TEXT);
    }

    public static AnnouncementBody of(String raw) {
        return new AnnouncementBody(raw);
    }
}
