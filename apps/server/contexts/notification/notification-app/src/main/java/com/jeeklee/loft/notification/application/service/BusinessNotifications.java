package com.jeeklee.loft.notification.application.service;

import com.jeeklee.loft.notification.application.port.NotificationDeliveryState;
import com.jeeklee.loft.notification.domain.model.notification.*;
import java.time.Instant;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

/** Durable facts join their notification delivery transaction, never the producer transaction. */
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class BusinessNotifications {
    private final NotificationWriter notificationWriter;
    private final MessageNotifications messageNotifications;
    private final FriendPerformAlerts friendPerformAlerts;
    private final NotificationDeliveryState notificationDeliveryState;

    public void request(UUID requester, UUID addressee, Instant at, Instant occurredAt) {
        notificationDeliveryState.lockUsers(List.of(requester, addressee));
        if (!notificationDeliveryState.deleted(addressee))
            notificationWriter.createAt(
                    addressee,
                    NotificationKind.FRIEND_REQUEST_RECEIVED,
                    requester,
                    new NotificationPayload.FriendRequest(FriendRequestState.PENDING),
                    key("friend-request", requester, addressee, at),
                    occurredAt);
    }

    public void accepted(UUID requester, UUID addressee, Instant at, Instant occurredAt) {
        notificationDeliveryState.lockUsers(List.of(requester, addressee));
        if (!notificationDeliveryState.deleted(requester))
            notificationWriter.createAt(
                    requester,
                    NotificationKind.FRIEND_REQUEST_ACCEPTED,
                    addressee,
                    new NotificationPayload.FriendAccepted(),
                    key("friend-accepted", requester, addressee, at),
                    occurredAt);
    }

    public void closed(UUID requester, UUID addressee, Instant at, String outcome) {
        notificationDeliveryState.lockUsers(List.of(requester, addressee));
        notificationWriter.closeFriendRequest(
                addressee, key("friend-request", requester, addressee, at), FriendRequestState.valueOf(outcome));
    }

    public void friendshipEnded(UUID a, UUID b, Instant at) {
        notificationDeliveryState.lockUsers(List.of(a, b));
        friendPerformAlerts.friendshipEndedAt(a, b, at);
    }

    public void sent(
            UUID recipient,
            UUID sender,
            String conversation,
            String message,
            String preview,
            Instant sentAt,
            Instant occurredAt) {
        sent(recipient, sender, conversation, message, preview, sentAt, occurredAt, null);
    }

    public void sent(
            UUID recipient,
            UUID sender,
            String conversation,
            String message,
            String preview,
            Instant sentAt,
            Instant occurredAt,
            @org.jspecify.annotations.Nullable String producerTransactionId) {
        notificationDeliveryState.lockUsers(List.of(recipient, sender));
        if (!notificationDeliveryState.deleted(recipient))
            messageNotifications.receivedAt(
                    recipient,
                    sender,
                    conversation,
                    message,
                    notificationDeliveryState.deleted(sender)
                            ? ""
                            : notificationDeliveryState.preview(message, preview),
                    sentAt,
                    occurredAt,
                    producerTransactionId);
    }

    public void read(UUID reader, UUID counterpart, boolean latest, Instant at) {
        read(reader, counterpart, latest, at, null, null);
    }

    public void read(
            UUID reader,
            UUID counterpart,
            boolean latest,
            Instant at,
            @org.jspecify.annotations.Nullable String producerTransactionId,
            @org.jspecify.annotations.Nullable String producerSnapshot) {
        notificationDeliveryState.lockUsers(List.of(reader, counterpart));
        if (latest)
            messageNotifications.conversationReadAt(reader, counterpart, at, producerTransactionId, producerSnapshot);
    }

    public void forgotten(UUID user) {
        notificationDeliveryState.deleteUser(user);
        messageNotifications.messagesForgotten(user);
    }

    public void redacted(List<String> ids, List<UUID> recipients, List<UUID> actors, String preview) {
        notificationDeliveryState.lockUsers(java.util.stream.Stream.concat(recipients.stream(), actors.stream())
                .toList());
        notificationDeliveryState.redact(ids, preview);
        if (actors.stream().noneMatch(notificationDeliveryState::deleted))
            messageNotifications.redactPreviews(ids, recipients, preview);
    }

    public void approved(String application, UUID recipient, String name, int floor, int slot, Instant at) {
        notificationDeliveryState.lockUsers(List.of(recipient));
        if (!notificationDeliveryState.deleted(recipient))
            notificationWriter.createAt(
                    recipient,
                    NotificationKind.STUDIO_APPROVED,
                    null,
                    new NotificationPayload.Studio(name, floor, slot, null),
                    "studio-decision:application:" + application + ":approved",
                    at);
    }

    public void rejected(String application, UUID recipient, String name, String reason, Instant at) {
        notificationDeliveryState.lockUsers(List.of(recipient));
        if (!notificationDeliveryState.deleted(recipient))
            notificationWriter.createAt(
                    recipient,
                    NotificationKind.STUDIO_REJECTED,
                    null,
                    new NotificationPayload.Studio(name, null, null, reason),
                    "studio-decision:application:" + application + ":rejected",
                    at);
    }

    public void revoked(String studio, UUID recipient, String name, int floor, int slot, String reason, Instant at) {
        notificationDeliveryState.lockUsers(List.of(recipient));
        if (!notificationDeliveryState.deleted(recipient))
            notificationWriter.createAt(
                    recipient,
                    NotificationKind.STUDIO_REVOKED,
                    null,
                    new NotificationPayload.Studio(name, floor, slot, reason),
                    "studio-decision:allocation:" + studio + ":revoked",
                    at);
    }

    private static String key(String prefix, UUID requester, UUID addressee, Instant at) {
        long micros = Math.addExact(Math.multiplyExact(at.getEpochSecond(), 1_000_000L), at.getNano() / 1_000);
        return prefix + ":" + requester + ":" + addressee + ":" + micros;
    }
}
