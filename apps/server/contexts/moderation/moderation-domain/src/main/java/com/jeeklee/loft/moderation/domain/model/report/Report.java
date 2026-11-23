package com.jeeklee.loft.moderation.domain.model.report;

import com.jeeklee.loft.moderation.domain.model.common.MemberId;

import com.jeeklee.loft.moderation.domain.exception.ModerationErrorCode;
import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * A member reported another (ruling R12). Handled by hand; immutable once filed. Survives the deletion of either
 * account: the ids stay, names are resolved when read (null for a deleted account).
 *
 * @param detail free text, trimmed, 1-{@value #MAX_DETAIL_CODE_POINTS} code points; required for {@link
 *     ReportReason#OTHER}
 */
@CheckReturnValue
public record Report(
        ReportId id,
        MemberId reporter,
        MemberId target,
        ReportReason reason,
        Optional<String> detail,
        ReportContext context,
        Instant createdAt,
        ReportSubject subject) {
    public Report(
            ReportId id,
            MemberId reporter,
            MemberId target,
            ReportReason reason,
            Optional<String> detail,
            ReportContext context,
            Instant createdAt) {
        this(id, reporter, target, reason, detail, context, createdAt, ReportSubject.member());
    }

    public static final int MAX_DETAIL_CODE_POINTS = 500;

    public Report {
        Objects.requireNonNull(subject, "subject");
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(reporter, "reporter");
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(reason, "reason");
        Objects.requireNonNull(detail, "detail");
        Objects.requireNonNull(context, "context");
        Objects.requireNonNull(createdAt, "createdAt");
    }

    /**
     * Files a report.
     *
     * @param detail as typed; blank counts as none
     * @throws com.jeeklee.loft.shared.exception.BadRequestException {@code MOD-004} self-report, {@code MOD-005} no
     *     detail for {@code OTHER}, {@code MOD-006} detail over {@value #MAX_DETAIL_CODE_POINTS} code points
     */
    public static Report file(
            ReportId id,
            MemberId reporter,
            MemberId target,
            ReportReason reason,
            @Nullable String detail,
            ReportContext context,
            Instant now) {
        if (reporter.equals(target)) {
            throw ExceptionCreator.create(ModerationErrorCode.CANNOT_REPORT_SELF);
        }
        Optional<String> text = Optional.ofNullable(detail).map(String::strip).filter(s -> !s.isEmpty());
        if (text.isPresent() && text.get().codePointCount(0, text.get().length()) > MAX_DETAIL_CODE_POINTS) {
            throw ExceptionCreator.create(ModerationErrorCode.REPORT_DETAIL_TOO_LONG);
        }
        if (reason == ReportReason.OTHER && text.isEmpty()) {
            throw ExceptionCreator.create(ModerationErrorCode.REPORT_DETAIL_REQUIRED);
        }
        return new Report(id, reporter, target, reason, text, context, now.truncatedTo(ChronoUnit.MICROS));
    }

    public static Report file(
            ReportId id,
            MemberId reporter,
            MemberId target,
            ReportReason reason,
            @Nullable String detail,
            ReportContext context,
            Instant now,
            ReportSubject subject) {
        Report validated = file(id, reporter, target, reason, detail, context, now);
        return new Report(id, reporter, target, reason, validated.detail(), context, validated.createdAt(), subject);
    }

    /** Rebuilds an old member report (persistence adapters/tests). */
    public static Report restore(
            ReportId id,
            MemberId reporter,
            MemberId target,
            ReportReason reason,
            @Nullable String detail,
            ReportContext context,
            Instant createdAt) {
        return new Report(id, reporter, target, reason, Optional.ofNullable(detail), context, createdAt);
    }
}
