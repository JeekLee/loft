package com.jeeklee.loft.notification.infrastructure.listener;

import com.jeeklee.loft.notification.application.service.MessageNotifications;
import com.jeeklee.loft.social.application.event.ConversationRead;
import com.jeeklee.loft.social.application.event.MessageSent;
import com.jeeklee.loft.social.application.event.MessagesForgotten;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * The message BC's events → MESSAGE_RECEIVED inbox items (M22 R15). Storage joins the send or read transaction
 * (BEFORE_COMMIT): a rolled-back send leaves no item, and {@code NotificationChanges} pushes once after commit.
 */
@Component
@RequiredArgsConstructor
class MessageNotificationSource {
    private final MessageNotifications messageNotifications;

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void sent(MessageSent e) {
        messageNotifications.received(
                e.recipientId(), e.senderId(), e.conversationId(), e.messageId(), e.preview(), e.sentAt());
    }

    /** Read to the latest message: the reader's item about the counterpart is read too. A partial read keeps it. */
    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void read(ConversationRead e) {
        if (e.readToLatest()) messageNotifications.conversationRead(e.readerId(), e.counterpartId());
    }

    /**
     * Ruling R32: inside the message BC's account-deletion transaction, under the deleted user's message locks, so an
     * item written by a send that was in flight is handled too: one from the deleted user is blanked, one to them is
     * deleted with the rest of their inbox. Lock order stays message locks → notification rows,
     * the same as a send's own BEFORE_COMMIT write (ADR-0030 "알림").
     */
    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void forgotten(MessagesForgotten e) {
        messageNotifications.messagesForgotten(e.userId());
    }
}
