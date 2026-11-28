package com.jeeklee.loft.social.api.event;

import com.jeeklee.loft.shared.support.event.InProcessIntegrationEvents;
import com.jeeklee.loft.social.application.event.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.*;

@Component
@RequiredArgsConstructor
public class LegacyBlockEvents {
    private final InProcessIntegrationEvents inProcessIntegrationEvents;

    public record Block(String blocker, String blocked) {}

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void blocked(UserBlocked event) {
        inProcessIntegrationEvents.publish(
                "social.user-blocked", new Block(event.blockerValue(), event.blockedValue()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void unblocked(UserUnblocked event) {
        inProcessIntegrationEvents.publish(
                "social.user-unblocked", new Block(event.blockerValue(), event.blockedValue()));
    }
}
