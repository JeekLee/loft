package com.jeeklee.loft.voice.api.event;

import com.jeeklee.loft.identity.application.event.UserDeletedEvent;
import com.jeeklee.loft.voice.application.service.VoiceService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Preserves the legacy after-commit deletion handoff to voice while PR 12 owns the event migration.
 * LiveKit calls, failures, logs and metrics remain on the voice infrastructure executor.
 */
@Component
@RequiredArgsConstructor
public class VoiceAccountRemoval {

    private final VoiceService voiceService;

    // Runnable was scanned before BC listeners: keep its handoff after the order-0 world bridge
    // and before default-order session/cleanup listeners, regardless of the new package position.
    @Order(Ordered.LOWEST_PRECEDENCE - 1)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onUserDeleted(UserDeletedEvent event) {
        voiceService.removeDeletedUser(event.userIdValue());
    }
}
