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
