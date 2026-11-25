package com.jeeklee.loft.notification.infrastructure.listener;

import com.jeeklee.loft.identity.application.event.UserDeletedEvent;
import com.jeeklee.loft.notification.application.service.NotificationAccountDeletion;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.*;

@Component
@RequiredArgsConstructor
class NotificationAccountDeletionCleanup {
    private final NotificationAccountDeletion notificationAccountDeletion;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void deleted(UserDeletedEvent event) {
        notificationAccountDeletion.delete(UUID.fromString(event.userId().value()));
    }
}
