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
 * the latest message marks that item read. Durable consumers run in notification's delivery transaction; the producer records only an outbox fact.
 * A failed delivery rolls back its rows/receipt and {@link NotificationChanges} pushes only after notification commit.
 */
@Service
@RequiredArgsConstructor
public class MessageNotifications {
    /** A lost insert race means the other send's item now exists; the second round always finds it. */
    static final int ATTEMPTS = 3;

    private final NotificationRepository notificationRepository;
    private final NotificationChanges notificationChanges;
    private final Clock clock;

    @Transactional(propagation = Propagation.MANDATORY)
    public void received(
            UUID recipient, UUID sender, String conversationId, String messageId, String preview, Instant sentAt) {
        receivedAt(recipient, sender, conversationId, messageId, preview, sentAt, clock.instant());
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void receivedAt(
            UUID recipient,
            UUID sender,
            String conversationId,
            String messageId,
            String preview,
            Instant sentAt,
            Instant now) {
        receivedAt(recipient, sender, conversationId, messageId, preview, sentAt, now, null);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void receivedAt(
            UUID recipient,
            UUID sender,
            String conversationId,
            String messageId,
            String preview,
            Instant sentAt,
            Instant now,
            @org.jspecify.annotations.Nullable String producerTransactionId) {
        Instant inboxStart = now.minus(Duration.ofDays(30));
        var read = notificationRepository
                .lockMessageReadAfter(recipient, sender, now, producerTransactionId)
                .orElse(null);
        if (read != null) {
            notificationRepository.updateMessage(read.mergeMessage(messageId, conversationId, preview, sentAt));
            notificationChanges.changed(recipient, List.of(read.id().value()));
            return;
        }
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
                    new NotificationId(NotificationWriter.newId(Clock.fixed(now, java.time.ZoneOffset.UTC))),
                    new UserId(recipient),
                    NotificationKind.MESSAGE_RECEIVED,
                    new UserId(sender),
                    new NotificationPayload.Message(conversationId, 1, preview, messageId),
                    "message:" + messageId,
                    sentAt,
                    null);
            if (notificationRepository.insertUnreadMessage(item, now, producerTransactionId)) {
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
        conversationReadAt(reader, counterpart, clock.instant());
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void conversationReadAt(UUID reader, UUID counterpart, Instant at) {
        conversationReadAt(reader, counterpart, at, null, null);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void conversationReadAt(
            UUID reader,
            UUID counterpart,
            Instant at,
            @org.jspecify.annotations.Nullable String producerTransactionId,
            @org.jspecify.annotations.Nullable String producerSnapshot) {
        var changed = notificationRepository.markUnreadMessagesRead(
                reader, counterpart, at, producerTransactionId, producerSnapshot);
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
     * The message BC forgot every message of {@code user} (account deletion; rulings
     * R30/R32): their own inbox goes (M20 R10; a send to them that was in flight has committed its item by now) and
     * the previews of items about them in other inboxes are blanked.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void messagesForgotten(UUID user) {
        notificationRepository.deleteInbox(user);
        forgetPreviews(user);
    }
}
