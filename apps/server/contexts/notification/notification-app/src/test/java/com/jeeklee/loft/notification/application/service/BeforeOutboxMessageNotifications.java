package com.jeeklee.loft.notification.application.service;

import com.jeeklee.loft.notification.application.repository.NotificationRepository;
import com.jeeklee.loft.notification.domain.model.common.UserId;
import com.jeeklee.loft.notification.domain.model.notification.Notification;
import com.jeeklee.loft.notification.domain.model.notification.NotificationId;
import com.jeeklee.loft.notification.domain.model.notification.NotificationKind;
import com.jeeklee.loft.notification.domain.model.notification.NotificationPayload;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Message inbox items (M22 R15, ADR-0030 "알림"). Unread messages from one sender are one MESSAGE_RECEIVED item: a new
 * message collapses into the unread item of (recipient, sender) or starts a new one. Reading the conversation up to
 * the latest message marks that item read. Both run inside the message BC's transaction, so a rollback leaves nothing
 * and {@link NotificationChanges} pushes once after commit.
 */
@Service
@RequiredArgsConstructor
public class BeforeOutboxMessageNotifications {
    /** A lost insert race means the other send's item now exists; the second round always finds it. */
    static final int ATTEMPTS = 3;

    private final NotificationRepository notificationRepository;
    private final NotificationChanges notificationChanges;
    private final Clock clock;

    @Transactional(propagation = Propagation.MANDATORY)
    public void received(
            UUID recipient, UUID sender, String conversationId, String messageId, String preview, Instant sentAt) {
        Instant now = clock.instant();
        Instant inboxStart = now.minus(Duration.ofDays(30));
        for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
            Notification unread =
                    notificationRepository.lockUnreadMessage(recipient, sender).orElse(null);
            if (unread != null && !unread.createdAt().isAfter(inboxStart)) {
                // Past the 30-day inbox the item is invisible (the daily purge has not reached it yet): retire it
                // instead of hiding the new message in it.
                notificationRepository.markRead(recipient, List.of(unread.id().value()), now);
                unread = null;
            }
            if (unread != null) {
                notificationRepository.updateMessage(unread.addMessage(messageId, conversationId, preview, sentAt));
                notificationChanges.changed(recipient, List.of(unread.id().value()));
                return;
            }
            var item = new Notification(
                    new NotificationId(NotificationWriter.newId(clock)),
                    new UserId(recipient),
                    NotificationKind.MESSAGE_RECEIVED,
                    new UserId(sender),
                    new NotificationPayload.Message(conversationId, 1, preview, messageId),
                    "message:" + messageId,
                    sentAt,
                    null);
            if (notificationRepository.insertUnreadMessage(item)) {
                notificationChanges.changed(recipient, List.of(item.id().value()));
                return;
            }
            // A concurrent send from the same sender committed its item first: lock that one and collapse into it.
        }
        throw new IllegalStateException("message item for one sender kept racing");
    }

    /** {@code reader} read the conversation with {@code counterpart} up to its latest message. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void conversationRead(UUID reader, UUID counterpart) {
        var changed = notificationRepository.markUnreadMessagesRead(reader, counterpart, clock.instant());
        if (!changed.isEmpty()) notificationChanges.changed(reader, changed);
    }

    /**
     * Blanks the preview of every message item about {@code sender} and pushes the changed items (account deletion,
     * rulings R30/R32). Rows, counts and read state stay. Idempotent.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void forgetPreviews(UUID sender) {
        notificationRepository
                .forgetMessagePreviews(sender)
                .forEach(c -> notificationChanges.changed(c.recipient(), List.of(c.id())));
    }

    /** Keeps the item/count/read state; a newer collapsed message's preview must remain intact (M23 R28). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void redactPreviews(List<String> messageIds, List<UUID> recipients, String preview) {
        if (messageIds.isEmpty() || recipients.isEmpty()) return;
        notificationRepository
                .redactMessagePreviews(messageIds, recipients, preview)
                .forEach(c -> notificationChanges.changed(c.recipient(), List.of(c.id())));
    }

    /**
     * The message BC forgot every message of {@code user} (account deletion, under that user's message locks; rulings
     * R30/R32): their own inbox goes (M20 R10; a send to them that was in flight has committed its item by now) and
     * the previews of items about them in other inboxes are blanked.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void messagesForgotten(UUID user) {
        notificationRepository.deleteInbox(user);
        forgetPreviews(user);
    }
}
