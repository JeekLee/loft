package com.jeeklee.loft.moderation.domain.model.common;

import com.jeeklee.loft.moderation.domain.exception.ModerationErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import lombok.NonNull;

/** A studio reference in moderation's terms; public ids also reach the not-reportable check. */
public record ReportStudioId(@NonNull String value) {
    public ReportStudioId {
        if (value.isBlank() || value.length() > 36)
            throw ExceptionCreator.create(ModerationErrorCode.INVALID_REPORT_SUBJECT);
    }
}
