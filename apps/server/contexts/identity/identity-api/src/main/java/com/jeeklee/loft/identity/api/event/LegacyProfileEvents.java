package com.jeeklee.loft.identity.api.event;

import com.jeeklee.loft.identity.application.event.*;
import com.jeeklee.loft.shared.support.event.InProcessIntegrationEvents;
import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.*;

/** Preserves the legacy after-commit path while removing Java event types from consumers. */
@Component
@RequiredArgsConstructor
public class LegacyProfileEvents {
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
}
