package com.jeeklee.loft.moderation.domain.model;

import com.jeeklee.loft.moderation.domain.exception.ModerationErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import org.jspecify.annotations.Nullable;

/** Immutable subject coordinates captured by the server; old reports are member reports. */
public record ReportSubject(
        Kind kind,
        @Nullable ReportStudioId studioId,
        @Nullable Long photoVersion) {
    public enum Kind {
        MEMBER,
        DOOR_PHOTO
    }

    public ReportSubject {
        boolean valid = kind == Kind.MEMBER
                ? studioId == null && photoVersion == null
                : kind == Kind.DOOR_PHOTO && studioId != null && photoVersion != null && photoVersion > 0;
        if (!valid) throw ExceptionCreator.create(ModerationErrorCode.INVALID_REPORT_SUBJECT);
    }

    public static ReportSubject member() {
        return new ReportSubject(Kind.MEMBER, null, null);
    }

    public static ReportSubject doorPhoto(String studioId, long version) {
        return new ReportSubject(Kind.DOOR_PHOTO, new ReportStudioId(studioId), version);
    }
}
