package com.jeeklee.loft.shared.support.event;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
@lombok.RequiredArgsConstructor
public class IntegrationEventPublisher {
    private static final Object KEY_ORDER = new Object();
    private final EventStore eventStore;
    private final EventRegistry eventRegistry;
    private final EventJson eventJson;
    private final EventDispatcher eventDispatcher;
    private final BestEffortEvents bestEffortEvents;
    private final EventMetrics eventMetrics;

    @Transactional(propagation = Propagation.MANDATORY)
    public void publish(EventEnvelope envelope, JsonNode payload) {
        write(envelope, payload);
        afterCommit(eventDispatcher::wakeup);
    }

    /** Acquire all keys in lexical order. Retry the entire business transaction on database deadlock/serialization failure. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void publishAll(List<Event> events) {
        events.stream()
                .sorted(Comparator.comparing(
                        e -> e.envelope().orderingKey(), Comparator.nullsFirst(Comparator.naturalOrder())))
                .forEach(e -> write(e.envelope(), e.payload()));
        afterCommit(eventDispatcher::wakeup);
    }

    private void write(EventEnvelope envelope, JsonNode payload) {
        String key = envelope.orderingKey();
        if (key != null) {
            Object previous = TransactionSynchronizationManager.getResource(KEY_ORDER);
            if (previous instanceof KeyOrder order && order.last.compareTo(key) > 0)
                throw new IllegalArgumentException("Publish ordering keys in ascending order or use publishAll");
            if (previous instanceof KeyOrder order) order.last = key;
            else {
                KeyOrder order = new KeyOrder(key);
                TransactionSynchronizationManager.bindResource(KEY_ORDER, order);
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void suspend() {
                        TransactionSynchronizationManager.unbindResource(KEY_ORDER);
                    }

                    @Override
                    public void resume() {
                        TransactionSynchronizationManager.bindResource(KEY_ORDER, order);
                    }

                    @Override
                    public void afterCompletion(int status) {
                        TransactionSynchronizationManager.unbindResourceIfPossible(KEY_ORDER);
                    }
                });
            }
        }
        var listeners = validate(envelope, payload);
        if (listeners.isEmpty()) throw new IllegalArgumentException("No registered consumers for integration event");
        eventStore.insert(envelope, payload, listeners);
        afterCommit(() -> eventMetrics.count("published", envelope.name(), "all", "PENDING"));
    }

    public void publishBestEffort(EventEnvelope envelope, JsonNode payload) {
        validate(envelope, payload);
        JsonNode snapshot = payload.deepCopy();
        afterCommit(() -> {
            if (bestEffortEvents.enqueue(envelope, snapshot))
                eventMetrics.count("published", envelope.name(), "all", "BEST_EFFORT");
        });
    }

    private List<EventRegistry.Listener> validate(EventEnvelope envelope, JsonNode payload) {
        if (!payload.isObject()) throw new IllegalArgumentException("Integration payload must be an object");
        var listeners = eventRegistry.forEvent(envelope);
        for (var listener : listeners) eventJson.decode(payload, listener.record());
        return listeners;
    }

    private static void afterCommit(Runnable runnable) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    runnable.run();
                }
            });
        } else runnable.run();
    }

    public record Event(EventEnvelope envelope, JsonNode payload) {}

    private static final class KeyOrder {
        private String last;

        private KeyOrder(String last) {
            this.last = last;
        }
    }
}
