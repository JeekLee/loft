package com.jeeklee.loft.studio.domain.model.announcement;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import com.jeeklee.loft.studio.domain.support.Text;
import lombok.NonNull;

@CheckReturnValue
public record AnnouncementTitle(@NonNull String value) {
    public AnnouncementTitle {
        if (value == null) throw ExceptionCreator.create(StudioErrorCode.INVALID_ANNOUNCEMENT_TEXT);
        value = Text.normalize(value);
        if (Text.length(value) < 1 || Text.length(value) > 40 || Text.hasControlOrLineBreak(value))
            throw ExceptionCreator.create(StudioErrorCode.INVALID_ANNOUNCEMENT_TEXT);
    }

    public static AnnouncementTitle of(String raw) {
        return new AnnouncementTitle(raw);
    }
}
