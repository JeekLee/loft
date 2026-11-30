package com.jeeklee.loft.notification.api.event;

import com.jeeklee.loft.notification.application.service.BusinessNotifications;
import com.jeeklee.loft.shared.support.event.*;
import java.time.Instant;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class BusinessNotificationEvents {
    private final BusinessNotifications businessNotifications;

    public record Request(UUID requesterId, UUID addresseeId, Instant requestCreatedAt) {}

    @IntegrationEventListener(
            value = "social.friend-request-sent",
            consumer = "notification.friend-request-sent",
            group = "notification.business")
    public void onRequest(Request e, DeliveryContext context) {
        businessNotifications.request(
                e.requesterId(),
                e.addresseeId(),
                e.requestCreatedAt(),
                context.envelope().occurredAt());
    }

    public record Accepted(UUID requesterId, UUID addresseeId, Instant friendshipCreatedAt) {}

    @IntegrationEventListener(
            value = "social.friend-request-accepted",
            consumer = "notification.friend-request-accepted",
            group = "notification.business")
    public void onAccepted(Accepted e, DeliveryContext context) {
        businessNotifications.accepted(
                e.requesterId(),
                e.addresseeId(),
                e.friendshipCreatedAt(),
                context.envelope().occurredAt());
    }

    public record Closed(UUID requesterId, UUID addresseeId, Instant requestCreatedAt, String outcome) {}

    @IntegrationEventListener(
            value = "social.friend-request-closed",
            consumer = "notification.friend-request-closed",
            group = "notification.business")
    public void onClosed(Closed e, DeliveryContext context) {
        businessNotifications.closed(e.requesterId(), e.addresseeId(), e.requestCreatedAt(), e.outcome());
    }

    public record Ended(UUID aId, UUID bId) {}

    @IntegrationEventListener(
            value = "social.friendship-ended",
            consumer = "notification.friendship-ended",
            group = "notification.business")
    public void onEnded(Ended e, DeliveryContext context) {
        businessNotifications.friendshipEnded(
                e.aId(), e.bId(), context.envelope().occurredAt());
    }

    public record Sent(
            String messageId, String conversationId, UUID senderId, UUID recipientId, String preview, Instant sentAt) {}

    @IntegrationEventListener(
            value = "social.message-sent",
            consumer = "notification.message-sent",
            group = "notification.business")
    public void onSent(Sent e, DeliveryContext context) {
        businessNotifications.sent(
                e.recipientId(),
                e.senderId(),
                e.conversationId(),
                e.messageId(),
                e.preview(),
                e.sentAt(),
                context.envelope().occurredAt(),
                Objects.requireNonNull(
                        context.producerTransactionId(),
                        "Durable message fact requires producer transaction identity"));
    }

    public record Read(UUID readerId, UUID counterpartId, boolean readToLatest) {}

    @IntegrationEventListener(
            value = "social.conversation-read",
            consumer = "notification.conversation-read",
            group = "notification.business")
    public void onRead(Read e, DeliveryContext context) {
        businessNotifications.read(
                e.readerId(),
                e.counterpartId(),
                e.readToLatest(),
                context.envelope().occurredAt(),
                Objects.requireNonNull(
                        context.producerTransactionId(), "Durable read fact requires producer transaction identity"),
                Objects.requireNonNull(context.producerSnapshot(), "Durable read fact requires producer snapshot"));
    }

    public record Forgotten(UUID userId) {}

    @IntegrationEventListener(
            value = "social.messages-forgotten",
            consumer = "notification.messages-forgotten",
            group = "notification.business")
    public void onForgotten(Forgotten e, DeliveryContext context) {
        businessNotifications.forgotten(e.userId());
    }

    public record Redacted(List<String> messageIds, List<UUID> recipientIds, List<UUID> actorIds, String preview) {}

    @IntegrationEventListener(
            value = "social.messages-redacted",
            consumer = "notification.messages-redacted",
            group = "notification.business")
    public void onRedacted(Redacted e, DeliveryContext context) {
        businessNotifications.redacted(e.messageIds(), e.recipientIds(), e.actorIds(), e.preview());
    }

    public record Approved(String applicationId, String applicantId, String name, int floor, int slot) {}

    @IntegrationEventListener(
            value = "studio.application-approved",
            consumer = "notification.application-approved",
            group = "notification.business")
    public void onApproved(Approved e, DeliveryContext context) {
        businessNotifications.approved(
                e.applicationId(),
                UUID.fromString(e.applicantId()),
                e.name(),
                e.floor(),
                e.slot(),
                context.envelope().occurredAt());
    }

    public record Rejected(String applicationId, String applicantId, String name, String reason) {}

    @IntegrationEventListener(
            value = "studio.application-rejected",
            consumer = "notification.application-rejected",
            group = "notification.business")
    public void onRejected(Rejected e, DeliveryContext context) {
        businessNotifications.rejected(
                e.applicationId(),
                UUID.fromString(e.applicantId()),
                e.name(),
                e.reason(),
                context.envelope().occurredAt());
    }

    public record Revoked(String studioId, String ownerId, String name, int floor, int slot, String reason) {}

    @IntegrationEventListener(
            value = "studio.revoked",
            consumer = "notification.studio-revoked",
            group = "notification.business")
    public void onRevoked(Revoked e, DeliveryContext context) {
        businessNotifications.revoked(
                e.studioId(),
                UUID.fromString(e.ownerId()),
                e.name(),
                e.floor(),
                e.slot(),
                e.reason(),
                context.envelope().occurredAt());
    }
}
