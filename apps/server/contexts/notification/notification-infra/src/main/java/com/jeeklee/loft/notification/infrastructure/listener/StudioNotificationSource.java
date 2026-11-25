package com.jeeklee.loft.notification.infrastructure.listener;

import com.jeeklee.loft.notification.application.service.NotificationWriter;
import com.jeeklee.loft.notification.domain.model.notification.NotificationKind;
import com.jeeklee.loft.notification.domain.model.notification.NotificationPayload;
import com.jeeklee.loft.studio.application.event.*;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.*;

/** Atomic with the studio allocation: an insert failure rolls back the producer (ADR-0028). */
@Component
@RequiredArgsConstructor
class StudioNotificationSource {
    private final NotificationWriter notificationWriter;

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void approved(StudioApplicationApproved e) {
        notificationWriter.create(
                UUID.fromString(e.applicantId().value()),
                NotificationKind.STUDIO_APPROVED,
                null,
                new NotificationPayload.Studio(
                        e.name().value(),
                        e.location().floor().value(),
                        e.location().slot().value(),
                        null),
                "studio-decision:application:" + e.applicationId().value() + ":approved");
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void rejected(StudioApplicationRejected e) {
        notificationWriter.create(
                UUID.fromString(e.applicantId().value()),
                NotificationKind.STUDIO_REJECTED,
                null,
                new NotificationPayload.Studio(
                        e.name().value(), null, null, e.reason().value()),
                "studio-decision:application:" + e.applicationId().value() + ":rejected");
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void revoked(StudioRevoked e) {
        notificationWriter.create(
                UUID.fromString(e.ownerId().value()),
                NotificationKind.STUDIO_REVOKED,
                null,
                new NotificationPayload.Studio(
                        e.name().value(),
                        e.location().floor().value(),
                        e.location().slot().value(),
                        e.reason().value()),
                "studio-decision:allocation:" + e.studioId().value() + ":revoked");
    }
}
