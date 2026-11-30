package com.jeeklee.loft.shared.support.event;

import static org.assertj.core.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticApplicationContext;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class InProcessIntegrationEventsTest {
    public record Producer(String userId, String ignored) {}

    public record User(String userId) {}

    public static class Consumer {
        final List<String> calls = new ArrayList<>();
        Thread thread;
        DeliveryContext context;

        @IntegrationEventListener(value = "fixture.changed", consumer = "fixture.consumer")
        public void changed(User user, DeliveryContext metadata) {
            calls.add(user.userId());
            thread = Thread.currentThread();
            context = metadata;
        }
    }

    public static class FailingConsumer {
        final RuntimeException failure = new IllegalStateException("in-transaction consumer failed");

        @IntegrationEventListener(value = "fixture.changed", consumer = "fixture.failed")
        public void changed(User user, DeliveryContext metadata) {
            throw failure;
        }
    }

    @Test
    void inTransactionPublicationStillPropagatesAndStopsBeforeTheNextConsumer() {
        try (var application = new StaticApplicationContext()) {
            var mapper = new ObjectMapper();
            var registry = new EventRegistry(application, new EventJson(mapper));
            var failing = new FailingConsumer();
            var next = new Consumer();
            registry.register(failing);
            registry.register(next);
            var events = new InProcessIntegrationEvents(registry, mapper, Clock.systemUTC());
            TransactionSynchronizationManager.setActualTransactionActive(true);
            TransactionSynchronizationManager.initSynchronization();
            try {
                assertThatThrownBy(() -> events.publish("fixture.changed", new Producer("user", "unused")))
                        .isInstanceOf(IllegalStateException.class)
                        .hasCauseReference(failing.failure);
                assertThat(next.calls).isEmpty();
                assertThat(TransactionSynchronizationManager.getSynchronizations())
                        .isEmpty();
            } finally {
                TransactionSynchronizationManager.clearSynchronization();
                TransactionSynchronizationManager.setActualTransactionActive(false);
            }
        }
    }

    @Test
    void deliversTheConsumerSubsetOnceBeforeReturningOnTheSameThread() {
        try (var application = new StaticApplicationContext()) {
            var mapper = new ObjectMapper();
            var registry = new EventRegistry(application, new EventJson(mapper));
            var consumer = new Consumer();
            registry.register(consumer);
            var now = Instant.parse("2026-11-28T00:00:00Z");
            var events = new InProcessIntegrationEvents(registry, mapper, Clock.fixed(now, ZoneOffset.UTC));
            events.publish("fixture.changed", new Producer("user", "unused"));
            assertThat(consumer.calls).containsExactly("user");
            assertThat(consumer.thread).isSameAs(Thread.currentThread());
            assertThat(consumer.context.name()).isEqualTo("fixture.changed");
            assertThat(consumer.context.envelope().occurredAt()).isEqualTo(now);
        }
    }
}
