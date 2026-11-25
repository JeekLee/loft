package com.jeeklee.loft.bulletin.domain.model.notice;

import com.jeeklee.loft.bulletin.domain.exception.BulletinErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import lombok.NonNull;

/** Trimmed text, measured in Unicode code points. */
public record NoticeBody(@NonNull String value) {
    public static final int MAX_LENGTH = 2000;

    public NoticeBody {
        value = value.replace("\r\n", "\n").replace("\r", "\n").strip();
        int length = value.codePointCount(0, value.length());
        if (length < 1 || length > MAX_LENGTH) throw ExceptionCreator.create(BulletinErrorCode.INVALID_BODY);
    }

    public static NoticeBody of(String raw) {
        return new NoticeBody(raw);
    }
}
