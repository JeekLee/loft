package com.jeeklee.loft.notification.infrastructure.listener;

import com.jeeklee.loft.identity.application.event.UserDeletedEvent;
import com.jeeklee.loft.notification.application.service.NotificationAccountDeletion;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.*;

@Component
class NotificationAccountDeletionCleanup {
    private final NotificationAccountDeletion deletion;

    NotificationAccountDeletionCleanup(NotificationAccountDeletion deletion) {
        this.deletion = deletion;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void deleted(UserDeletedEvent event) {
        deletion.delete(UUID.fromString(event.userId().value()));
    }
}
