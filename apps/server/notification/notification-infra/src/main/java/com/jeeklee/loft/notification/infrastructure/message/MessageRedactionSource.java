package com.jeeklee.loft.notification.infrastructure.message;

import com.jeeklee.loft.message.application.event.MessagesRedacted;
import com.jeeklee.loft.notification.application.service.MessageNotifications;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.*;

/** Redaction also cleans retained inbox rows while messages are switched off; it never creates an item. */
@Component
class MessageRedactionSource {
    private final MessageNotifications notifications;

    MessageRedactionSource(MessageNotifications notifications) {
        this.notifications = notifications;
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void redacted(MessagesRedacted e) {
        notifications.redactPreviews(e.messageIds(), e.recipientIds(), e.preview());
    }
}
