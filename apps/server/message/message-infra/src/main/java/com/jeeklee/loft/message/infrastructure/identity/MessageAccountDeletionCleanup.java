package com.jeeklee.loft.message.infrastructure.identity;

import com.jeeklee.loft.identity.application.event.UserDeletedEvent;
import com.jeeklee.loft.message.application.service.MessageAccountDeletion;
import com.jeeklee.loft.message.domain.model.UserId;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.*;

/** Ruling R13, after the account delete committed (like the other BCs' cleanups). */
@Component
class MessageAccountDeletionCleanup {
    private final MessageAccountDeletion deletion;

    MessageAccountDeletionCleanup(MessageAccountDeletion deletion) {
        this.deletion = deletion;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void deleted(UserDeletedEvent event) {
        deletion.delete(new UserId(UUID.fromString(event.userId().value())));
    }
}
