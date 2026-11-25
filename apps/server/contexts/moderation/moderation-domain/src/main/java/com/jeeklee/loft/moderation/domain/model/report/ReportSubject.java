package com.jeeklee.loft.moderation.domain.model.report;

import com.jeeklee.loft.moderation.domain.exception.ModerationErrorCode;
import com.jeeklee.loft.moderation.domain.model.common.ReportStudioId;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * Immutable subject coordinates captured by the server; old reports are member reports. A door photo carries its
 * studio and version, a message (M22) its snapshot; a member report carries nothing.
 */
public record ReportSubject(
        @NonNull Kind kind,
        @Nullable ReportStudioId studioId,
        @Nullable Long photoVersion,
        @Nullable ReportedMessage message) {
    public enum Kind {
        MEMBER,
        DOOR_PHOTO,
        MESSAGE;

        public static Kind of(String value) {
            return valueOf(value);
        }
    }

    public ReportSubject {
        boolean valid = switch (kind) {
            case MEMBER -> studioId == null && photoVersion == null && message == null;
            case DOOR_PHOTO -> studioId != null && photoVersion != null && photoVersion > 0 && message == null;
            case MESSAGE -> studioId == null && photoVersion == null && message != null;
        };
        if (!valid) throw ExceptionCreator.create(ModerationErrorCode.INVALID_REPORT_SUBJECT);
    }

    /** A member or door-photo subject (no message snapshot). */
    public ReportSubject(Kind kind, @Nullable ReportStudioId studioId, @Nullable Long photoVersion) {
        this(kind, studioId, photoVersion, null);
    }

    public static ReportSubject member() {
        return new ReportSubject(Kind.MEMBER, null, null, null);
    }

    public static ReportSubject doorPhoto(String studioId, long version) {
        return new ReportSubject(Kind.DOOR_PHOTO, new ReportStudioId(studioId), version, null);
    }

    public static ReportSubject message(ReportedMessage message) {
        return new ReportSubject(Kind.MESSAGE, null, null, message);
    }
}
