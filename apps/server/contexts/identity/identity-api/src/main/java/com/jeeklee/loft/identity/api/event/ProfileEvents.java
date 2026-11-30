package com.jeeklee.loft.identity.api.event;

import com.jeeklee.loft.identity.application.event.*;
import com.jeeklee.loft.shared.support.event.InProcessIntegrationEvents;
import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.*;

/** Publishes synchronous profile and deletion facts with the original transaction phases and ordering. */
@Component
@RequiredArgsConstructor
public class ProfileEvents {
    private final InProcessIntegrationEvents inProcessIntegrationEvents;

    public record User(String userId) {}

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void nickname(NicknameChangedEvent event) {
        inProcessIntegrationEvents.publish("identity.nickname-changed", new User(event.userIdValue()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void avatar(AvatarChangedEvent event) {
        inProcessIntegrationEvents.publish("identity.avatar-changed", new User(event.userIdValue()));
    }

    @Order(0)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void deleted(UserDeletedEvent event) {
        inProcessIntegrationEvents.publishAfterCompletion("identity.user-deleted", new User(event.userIdValue()));
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void deleting(UserDeletedEvent event) {
        inProcessIntegrationEvents.publishWithOriginalFailure("identity.user-deleting", new User(event.userIdValue()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Order(org.springframework.core.Ordered.LOWEST_PRECEDENCE - 2)
    public void beforeSessions(UserDeletedEvent event) {
        inProcessIntegrationEvents.publishAfterCompletionWithOriginalFailure(
                "identity.user-deleted-before-sessions", new User(event.userIdValue()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void cleanup(UserDeletedEvent event) {
        inProcessIntegrationEvents.publishAfterCompletionWithOriginalFailure(
                "identity.user-deleted-cleanup", new User(event.userIdValue()));
    }
}
