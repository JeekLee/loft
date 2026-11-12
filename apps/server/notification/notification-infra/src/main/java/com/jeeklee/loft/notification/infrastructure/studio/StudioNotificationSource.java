package com.jeeklee.loft.notification.infrastructure.studio;

import com.jeeklee.loft.notification.application.service.NotificationWriter;
import com.jeeklee.loft.notification.domain.model.*;
import com.jeeklee.loft.studio.application.event.*;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.*;

/** Atomic with the studio allocation: an insert failure rolls back the producer (ADR-0028). */
@Component
class StudioNotificationSource {
    private final NotificationWriter writer;

    StudioNotificationSource(NotificationWriter writer) {
        this.writer = writer;
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void acknowledged(StudioNoticeAcknowledged e) {
        writer.acknowledgeStudioNotice(
                UUID.fromString(e.recipient().value()), e.noticeId().value());
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void approved(StudioApplicationApproved e) {
        writer.create(
                UUID.fromString(e.applicantId().value()),
                NotificationKind.STUDIO_APPROVED,
                null,
                new NotificationPayload.Studio(
                        e.name().value(),
                        e.location().floor().value(),
                        e.location().slot().value(),
                        null),
                "studio-notice:" + e.noticeId().value());
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void rejected(StudioApplicationRejected e) {
        writer.create(
                UUID.fromString(e.applicantId().value()),
                NotificationKind.STUDIO_REJECTED,
                null,
                new NotificationPayload.Studio(
                        e.name().value(), null, null, e.reason().value()),
                "studio-notice:" + e.noticeId().value());
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void revoked(StudioRevoked e) {
        writer.create(
                UUID.fromString(e.ownerId().value()),
                NotificationKind.STUDIO_REVOKED,
                null,
                new NotificationPayload.Studio(
                        e.name().value(),
                        e.location().floor().value(),
                        e.location().slot().value(),
                        e.reason().value()),
                "studio-notice:" + e.noticeId().value());
    }
}
