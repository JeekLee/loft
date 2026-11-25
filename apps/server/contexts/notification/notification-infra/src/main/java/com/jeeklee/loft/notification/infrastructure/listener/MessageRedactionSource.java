package com.jeeklee.loft.notification.infrastructure.listener;

import com.jeeklee.loft.notification.application.service.MessageNotifications;
import com.jeeklee.loft.social.application.event.MessagesRedacted;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.*;

/** Redaction also cleans retained inbox rows while messages are switched off; it never creates an item. */
@Component
@RequiredArgsConstructor
class MessageRedactionSource {
    private final MessageNotifications messageNotifications;

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void redacted(MessagesRedacted e) {
        messageNotifications.redactPreviews(e.messageIds(), e.recipientIds(), e.preview());
    }
}
