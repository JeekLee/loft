package com.jeeklee.loft.social.infrastructure.external.event;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.shared.support.event.*;
import com.jeeklee.loft.social.application.event.*;
import com.jeeklee.loft.social.application.port.IntegrationEvents;
import java.time.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component("socialOutboxIntegrationEvents")
@RequiredArgsConstructor
@org.springframework.transaction.annotation.Transactional(
        propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
public class OutboxIntegrationEvents implements IntegrationEvents {
    private final IntegrationEventPublisher integrationEventPublisher;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    private IntegrationEventPublisher.Event event(
            String name, @org.jspecify.annotations.Nullable String key, Object fact) {
        return new IntegrationEventPublisher.Event(
                new EventEnvelope(UUID.randomUUID(), name, 1, clock.instant(), key, null),
                objectMapper.valueToTree(fact));
    }

    private void publish(String name, @org.jspecify.annotations.Nullable String key, Object fact) {
        var e = event(name, key, fact);
        integrationEventPublisher.publish(e.envelope(), e.payload());
    }

    public record Request(UUID requesterId, UUID addresseeId, Instant requestCreatedAt) {}

    public record Accepted(UUID requesterId, UUID addresseeId, Instant friendshipCreatedAt) {}

    public record Closed(UUID requesterId, UUID addresseeId, Instant requestCreatedAt, String outcome) {}

    public record Ended(UUID aId, UUID bId) {}

    public record Sent(
            String messageId, String conversationId, UUID senderId, UUID recipientId, String preview, Instant sentAt) {}

    public record Read(
            String conversationId, UUID readerId, UUID counterpartId, String upToMessageId, boolean readToLatest) {}

    public record Forgotten(UUID userId) {}

    public record Redacted(List<String> messageIds, List<UUID> recipientIds, List<UUID> actorIds, String preview) {}

    @Override
    public void publish(FriendRequestSent f) {
        publish(
                "social.friend-request-sent",
                "social:friendships",
                new Request(f.requesterId(), f.addresseeId(), f.requestCreatedAt()));
    }

    @Override
    public void publish(FriendRequestAccepted f) {
        publish(
                "social.friend-request-accepted",
                "social:friendships",
                new Accepted(f.requesterId(), f.addresseeId(), f.friendshipCreatedAt()));
    }

    @Override
    public void publish(FriendRequestClosed f) {
        publish(
                "social.friend-request-closed",
                "social:friendships",
                new Closed(
                        f.requesterId(),
                        f.addresseeId(),
                        f.requestCreatedAt(),
                        f.outcome().name()));
    }

    @Override
    public void publish(FriendshipEnded f) {
        publish("social.friendship-ended", "social:friendships", new Ended(f.aId(), f.bId()));
    }

    @Override
    public void publish(MessageSent f) {
        publish(
                "social.message-sent",
                "conversation:" + f.conversationId(),
                new Sent(f.messageId(), f.conversationId(), f.senderId(), f.recipientId(), f.preview(), f.sentAt()));
    }

    @Override
    public void publish(ConversationRead f) {
        publish(
                "social.conversation-read",
                "conversation:" + f.conversationId(),
                new Read(f.conversationId(), f.readerId(), f.counterpartId(), f.upToMessageId(), f.readToLatest()));
    }

    @Override
    public void publish(MessagesForgotten f) {
        publish("social.messages-forgotten", "social:forgotten:" + f.userId(), new Forgotten(f.userId()));
    }

    @Override
    public void publish(MessagesRedacted f, List<UUID> actorIds) {
        publish(
                "social.messages-redacted",
                null,
                new Redacted(f.messageIds(), f.recipientIds(), actorIds, f.preview()));
    }
}
