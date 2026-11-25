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
                UUID.fromString(e.applicantIdValue()),
                NotificationKind.STUDIO_APPROVED,
                null,
                new NotificationPayload.Studio(e.nameValue(), e.floorValue(), e.slotValue(), null),
                "studio-decision:application:" + e.applicationIdValue() + ":approved");
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void rejected(StudioApplicationRejected e) {
        notificationWriter.create(
                UUID.fromString(e.applicantIdValue()),
                NotificationKind.STUDIO_REJECTED,
                null,
                new NotificationPayload.Studio(e.nameValue(), null, null, e.reasonValue()),
                "studio-decision:application:" + e.applicationIdValue() + ":rejected");
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void revoked(StudioRevoked e) {
        notificationWriter.create(
                UUID.fromString(e.ownerIdValue()),
                NotificationKind.STUDIO_REVOKED,
                null,
                new NotificationPayload.Studio(e.nameValue(), e.floorValue(), e.slotValue(), e.reasonValue()),
                "studio-decision:allocation:" + e.studioIdValue() + ":revoked");
    }
}
