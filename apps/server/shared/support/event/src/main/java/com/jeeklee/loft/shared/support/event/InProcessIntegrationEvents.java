package com.jeeklee.loft.shared.support.event;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationUtils;

/** Name/JSON bridge for existing synchronous Spring after-commit paths; no persistence, retries or new threads. */
@Component
@RequiredArgsConstructor
public class InProcessIntegrationEvents {
    private final EventRegistry eventRegistry;
    private final ObjectMapper objectMapper;
    private final java.time.Clock clock;

    public void publish(String name, Object fact) {
        publish(name, fact, false, false);
    }

    /**
     * For explicitly migrated independent AFTER_COMMIT listeners only. Runs now, in order, on this thread;
     * Spring logs each failed consumer exactly as a failing afterCompletion synchronization and continues.
     * Ordinary publication (including publication inside a transaction) remains fail-fast.
     */
    public void publishAfterCompletion(String name, Object fact) {
        publish(name, fact, true, false);
    }

    /** Synchronous fail-fast bridge, retaining the original listener exception. */
    public void publishWithOriginalFailure(String name, Object fact) {
        publish(name, fact, false, true);
    }

    /** Independent completion callbacks, retaining their original exceptions and Spring logging. */
    public void publishAfterCompletionWithOriginalFailure(String name, Object fact) {
        publish(name, fact, true, true);
    }

    private void publish(String name, Object fact, boolean isolateAfterCompletion, boolean originalFailure) {
        var envelope = new EventEnvelope(UUID.randomUUID(), name, 1, clock.instant(), null, null);
        var payload = objectMapper.valueToTree(fact);
        var context = new DeliveryContext(envelope, 1);
        var listeners = eventRegistry.forEvent(envelope);
        if (!isolateAfterCompletion) {
            for (var listener : listeners) invoke(listener, payload, context, originalFailure);
            return;
        }
        var callbacks = new ArrayList<TransactionSynchronization>();
        for (var listener : listeners) {
            callbacks.add(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    invoke(listener, payload, context, originalFailure);
                }
            });
        }
        TransactionSynchronizationUtils.invokeAfterCompletion(callbacks, TransactionSynchronization.STATUS_COMMITTED);
    }

    private void invoke(
            EventRegistry.Listener listener,
            com.fasterxml.jackson.databind.JsonNode payload,
            DeliveryContext context,
            boolean originalFailure) {
        if (originalFailure) eventRegistry.invokeWithOriginalFailure(listener, payload, context);
        else eventRegistry.invoke(listener, payload, context);
    }
}
