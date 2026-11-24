package com.jeeklee.loft.moderation.infrastructure.entity;

import com.jeeklee.loft.moderation.domain.model.common.ReportStudioId;
import com.jeeklee.loft.moderation.domain.model.report.ReportReason;
import com.jeeklee.loft.moderation.domain.model.report.ReportSubject;
import com.jeeklee.loft.moderation.domain.model.report.ReportedMessage;
import com.jeeklee.loft.moderation.infrastructure.mapper.ReportEntityMapper;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jspecify.annotations.Nullable;

/**
 * Row of {@code loft.reports} (Flyway V7; subject V17; message snapshot M22). Converted by {@link ReportEntityMapper}.
 */
@Entity
@Table(name = "reports")
public class ReportJpaEntity {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "reporter_id", nullable = false, updatable = false)
    private UUID reporterId;

    @Column(name = "target_id", nullable = false, updatable = false)
    private UUID targetId;

    @Enumerated(EnumType.STRING)
    @Column(name = "reason", nullable = false, updatable = false, length = 16)
    private ReportReason reason;

    @Column(name = "detail", updatable = false, length = 500)
    private @Nullable String detail;

    /** {@code ReportContext} as JSON ({@link ReportEntityMapper}). */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "context", nullable = false, updatable = false)
    private String context;

    @Enumerated(EnumType.STRING)
    @Column(name = "subject_kind", updatable = false, length = 16)
    private ReportSubject.@Nullable Kind subjectKind;

    @Column(name = "subject_studio_id", updatable = false, length = 36)
    private @Nullable String subjectStudioId;

    @Column(name = "subject_photo_version", updatable = false)
    private @Nullable Long subjectPhotoVersion;

    @Column(name = "subject_message_id", updatable = false, length = 36)
    private @Nullable String subjectMessageId;

    @Column(name = "subject_conversation_id", updatable = false, length = 36)
    private @Nullable String subjectConversationId;

    @Column(name = "subject_message_body", updatable = false, length = 2000)
    private @Nullable String subjectMessageBody;

    @Column(name = "subject_message_sent_at", updatable = false)
    private @Nullable Instant subjectMessageSentAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @SuppressWarnings("NullAway.Init") // JPA only
    protected ReportJpaEntity() {}

    public ReportJpaEntity(
            UUID id,
            UUID reporterId,
            UUID targetId,
            ReportReason reason,
            @Nullable String detail,
            String context,
            Instant createdAt,
            ReportSubject subject) {
        this.subjectKind = subject.kind();
        this.subjectStudioId =
                subject.studioId() == null ? null : subject.studioId().value();
        this.subjectPhotoVersion = subject.photoVersion();
        ReportedMessage message = subject.message();
        if (message != null) {
            this.subjectMessageId = message.messageId();
            this.subjectConversationId = message.conversationId();
            this.subjectMessageBody = message.body();
            this.subjectMessageSentAt = message.sentAt();
        }
        this.id = id;
        this.reporterId = reporterId;
        this.targetId = targetId;
        this.reason = reason;
        this.detail = detail;
        this.context = context;
        this.createdAt = createdAt;
    }

    public ReportSubject subject() {
        if (subjectKind == null) return ReportSubject.member();
        // Invariant (V29 reports_message_snapshot_check): a MESSAGE row has all four snapshot columns and any other row
        // has none, so `message` is null exactly when the kind is not MESSAGE. Without that CHECK a partial MESSAGE row
        // would make ReportSubject throw INVALID_REPORT_SUBJECT and turn the whole admin reports list into a 4xx.
        ReportedMessage message = subjectMessageId == null
                        || subjectConversationId == null
                        || subjectMessageBody == null
                        || subjectMessageSentAt == null
                ? null
                : new ReportedMessage(
                        subjectMessageId, subjectConversationId, subjectMessageBody, subjectMessageSentAt);
        return new ReportSubject(
                subjectKind,
                subjectStudioId == null ? null : new ReportStudioId(subjectStudioId),
                subjectPhotoVersion,
                message);
    }

    public UUID id() {
        return id;
    }

    public UUID reporterId() {
        return reporterId;
    }

    public UUID targetId() {
        return targetId;
    }

    public ReportReason reason() {
        return reason;
    }

    @Nullable
    public String detail() {
        return detail;
    }

    public String context() {
        return context;
    }

    public Instant createdAt() {
        return createdAt;
    }
}
