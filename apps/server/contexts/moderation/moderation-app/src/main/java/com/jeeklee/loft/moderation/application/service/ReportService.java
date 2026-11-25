package com.jeeklee.loft.moderation.application.service;

import com.jeeklee.loft.moderation.application.dto.ReportMessageView;
import com.jeeklee.loft.moderation.domain.exception.ModerationErrorCode;
import com.jeeklee.loft.moderation.domain.model.common.MemberId;
import com.jeeklee.loft.moderation.domain.model.report.ReportId;
import com.jeeklee.loft.moderation.domain.model.report.ReportReason;
import com.jeeklee.loft.moderation.domain.model.report.ReportedMessage;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/** Converts adapter inputs before crossing the proxied transaction boundary (ADR-0038). */
@Service
@RequiredArgsConstructor
public class ReportService {
    private final ReportTransactions reportTransactions;

    public String fileMessageForCaller(
            String reporter, String sender, ReportMessageView message, String reason, @Nullable String detail) {
        return fileMessage(
                        new MemberId(reporter),
                        new MemberId(sender),
                        new ReportedMessage(
                                message.messageId(), message.conversationId(), message.body(), message.sentAt()),
                        parseReason(reason),
                        detail)
                .value();
    }

    public String file(
            String reporter,
            @Nullable String target,
            @Nullable String subjectKind,
            @Nullable String studioId,
            String reason,
            @Nullable String detail) {
        ReportReason why = parseReason(reason);
        boolean subject = subjectKind != null;
        if (target == null && !subject) throw ExceptionCreator.create(CommonErrorCode.INVALID_REQUEST);
        if ((target != null && subject) || (subject && !"DOOR_PHOTO".equals(subjectKind)))
            throw ExceptionCreator.create(ModerationErrorCode.INVALID_REPORT_SUBJECT);
        return (subject
                        ? fileDoorPhoto(MemberIds.viewer(reporter), Objects.requireNonNull(studioId), why, detail)
                        : file(
                                MemberIds.viewer(reporter),
                                MemberIds.parse(Objects.requireNonNull(target)),
                                why,
                                detail))
                .value();
    }

    public ReportId file(MemberId reporter, MemberId target, ReportReason reason, @Nullable String detail) {
        return reportTransactions.file(reporter, target, reason, detail);
    }

    public ReportId fileDoorPhoto(MemberId reporter, String studioId, ReportReason reason, @Nullable String detail) {
        return reportTransactions.fileDoorPhoto(reporter, studioId, reason, detail);
    }

    public ReportId fileMessage(
            MemberId reporter, MemberId sender, ReportedMessage message, ReportReason reason, @Nullable String detail) {
        return reportTransactions.fileMessage(reporter, sender, message, reason, detail);
    }

    private static ReportReason parseReason(String reason) {
        try {
            return ReportReason.of(reason);
        } catch (IllegalArgumentException e) {
            throw ExceptionCreator.create(CommonErrorCode.INVALID_REQUEST, e);
        }
    }
}
