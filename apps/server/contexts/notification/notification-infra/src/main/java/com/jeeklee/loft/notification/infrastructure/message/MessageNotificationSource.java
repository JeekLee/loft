package com.jeeklee.loft.notification.infrastructure.message;

import com.jeeklee.loft.message.application.event.ConversationRead;
import com.jeeklee.loft.message.application.event.MessageSent;
import com.jeeklee.loft.message.application.event.MessagesForgotten;
import com.jeeklee.loft.notification.application.service.MessageNotifications;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * The message BC's events → MESSAGE_RECEIVED inbox items (M22 R15). Storage joins the send or read transaction
 * (BEFORE_COMMIT): a rolled-back send leaves no item, and {@code NotificationChanges} pushes once after commit. Only
 * while {@code loft.features.messages} is on (ruling R4: no message item can be created while off, not even by an
 * in-process send).
 */
@Component
@ConditionalOnProperty(name = "loft.features.messages", havingValue = "true")
class MessageNotificationSource {
    private final MessageNotifications notifications;

    MessageNotificationSource(MessageNotifications notifications) {
        this.notifications = notifications;
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void sent(MessageSent e) {
        notifications.received(
                e.recipientId(), e.senderId(), e.conversationId(), e.messageId(), e.preview(), e.sentAt());
    }

    /** Read to the latest message: the reader's item about the counterpart is read too. A partial read keeps it. */
    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void read(ConversationRead e) {
        if (e.readToLatest()) notifications.conversationRead(e.readerId(), e.counterpartId());
    }

    /**
     * Ruling R32: inside the message BC's account-deletion transaction, under the deleted user's message locks, so an
     * item written by a send that was in flight is handled too: one from the deleted user is blanked, one to them is
     * deleted with the rest of their inbox. Lock order stays message locks → notification rows,
     * the same as a send's own BEFORE_COMMIT write (ADR-0030 "알림").
     */
    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void forgotten(MessagesForgotten e) {
        notifications.messagesForgotten(e.userId());
    }
}
