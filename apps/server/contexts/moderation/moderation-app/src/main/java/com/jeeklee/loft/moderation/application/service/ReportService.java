package com.jeeklee.loft.moderation.application.service;

import com.jeeklee.loft.moderation.application.dto.Member;
import com.jeeklee.loft.moderation.application.dto.ReportMessageView;
import com.jeeklee.loft.moderation.application.port.Members;
import com.jeeklee.loft.moderation.application.port.ReportContextSource;
import com.jeeklee.loft.moderation.application.port.ReportableDoorPhotos;
import com.jeeklee.loft.moderation.application.repository.ReportRepository;
import com.jeeklee.loft.moderation.domain.exception.ModerationErrorCode;
import com.jeeklee.loft.moderation.domain.model.common.MemberId;
import com.jeeklee.loft.moderation.domain.model.common.ReportStudioId;
import com.jeeklee.loft.moderation.domain.model.report.Report;
import com.jeeklee.loft.moderation.domain.model.report.ReportId;
import com.jeeklee.loft.moderation.domain.model.report.ReportReason;
import com.jeeklee.loft.moderation.domain.model.report.ReportSubject;
import com.jeeklee.loft.moderation.domain.model.report.ReportedMessage;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.time.Clock;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Filing a report (ruling R12): stored with a server-side context, handled by hand. */
@Service
@RequiredArgsConstructor
public class ReportService {

    @Transactional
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

    /** REST filing policy; subject validation and id conversion belong to the application (ADR-0049). */
    @Transactional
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

    private final ReportRepository reportRepository;
    private final Members members;
    private final ReportContextSource reportContextSource;
    private final ReportableDoorPhotos reportableDoorPhotos;
    private final ReportIdGenerator reportIdGenerator;
    private final Clock clock;

    /**
     * {@code reporter} reports {@code target}.
     *
     * @throws com.jeeklee.loft.shared.exception.BadRequestException {@code MOD-004} self-report, {@code MOD-005}
     *     {@code OTHER} without detail, {@code MOD-006} detail too long
     * @throws com.jeeklee.loft.shared.exception.NotFoundException {@code MOD-002} unknown or deleted target
     */
    @Transactional
    public ReportId file(MemberId reporter, MemberId target, ReportReason reason, @Nullable String detail) {
        if (reporter.equals(target)) {
            throw ExceptionCreator.create(ModerationErrorCode.CANNOT_REPORT_SELF);
        }
        Member found =
                members.find(target).orElseThrow(() -> ExceptionCreator.create(ModerationErrorCode.USER_NOT_FOUND));
        Report report = Report.file(
                reportIdGenerator.next(),
                reporter,
                target,
                reason,
                detail,
                reportContextSource.capture(reporter, found),
                clock.instant());
        reportRepository.add(report);
        return report.id();
    }
    /** The owner and immutable version are derived here, never supplied by the client. */
    @Transactional
    public ReportId fileDoorPhoto(MemberId reporter, String studioId, ReportReason reason, @Nullable String detail) {
        // Validate coordinates before crossing the studio boundary.
        ReportStudioId studio = new ReportStudioId(studioId);
        var photo = reportableDoorPhotos
                .current(studio.value())
                .orElseThrow(() -> ExceptionCreator.create(ModerationErrorCode.DOOR_PHOTO_NOT_FOUND));
        if (reporter.equals(photo.owner())) throw ExceptionCreator.create(ModerationErrorCode.CANNOT_REPORT_SELF);
        Member owner = members.find(photo.owner())
                .orElseThrow(() -> ExceptionCreator.create(ModerationErrorCode.DOOR_PHOTO_NOT_FOUND));
        Report report = Report.file(
                reportIdGenerator.next(),
                reporter,
                photo.owner(),
                reason,
                detail,
                reportContextSource.capture(reporter, owner),
                clock.instant(),
                ReportSubject.doorPhoto(studioId, photo.photoVersion()));
        reportRepository.add(report);
        return report.id();
    }

    /**
     * {@code reporter} reports a 쪽지 {@code sender} sent them (M22 ruling R26). The message BC has already checked that
     * the reporter received it and hands over the snapshot; moderation never reads messages (ruling R2). Same rules as
     * a member report: no dedupe, the shared {@code report} request budget limits it.
     *
     * @throws com.jeeklee.loft.shared.exception.BadRequestException {@code MOD-004} self-report, {@code MOD-005}
     *     {@code OTHER} without detail, {@code MOD-006} detail too long
     * @throws com.jeeklee.loft.shared.exception.NotFoundException {@code MOD-002} the sender's account is gone
     */
    @Transactional
    public ReportId fileMessage(
            MemberId reporter, MemberId sender, ReportedMessage message, ReportReason reason, @Nullable String detail) {
        if (reporter.equals(sender)) throw ExceptionCreator.create(ModerationErrorCode.CANNOT_REPORT_SELF);
        Member found =
                members.find(sender).orElseThrow(() -> ExceptionCreator.create(ModerationErrorCode.USER_NOT_FOUND));
        Report report = Report.file(
                reportIdGenerator.next(),
                reporter,
                sender,
                reason,
                detail,
                reportContextSource.capture(reporter, found),
                clock.instant(),
                ReportSubject.message(message));
        reportRepository.add(report);
        return report.id();
    }

    private static ReportReason parseReason(String reason) {
        try {
            return ReportReason.of(reason);
        } catch (IllegalArgumentException e) {
            throw ExceptionCreator.create(CommonErrorCode.INVALID_REQUEST, e);
        }
    }
}
