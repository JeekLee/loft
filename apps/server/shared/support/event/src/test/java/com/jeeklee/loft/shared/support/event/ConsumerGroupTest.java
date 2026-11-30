package com.jeeklee.loft.shared.support.event;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.mock;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;

class ConsumerGroupTest {
    public record Fact(String id) {}

    public static class Group {
        @IntegrationEventListener(value = "send", consumer = "inbox.send", group = "inbox")
        public void sent(Fact fact, DeliveryContext context) {}

        @IntegrationEventListener(value = "read", consumer = "inbox.read", group = "inbox")
        public void read(Fact fact, DeliveryContext context) {}
    }

    public static class DuplicateName {
        @IntegrationEventListener(value = "send", consumer = "inbox.other-send", group = "inbox")
        public void sent(Fact fact, DeliveryContext context) {}
    }

    public static class ReassignedId {
        @IntegrationEventListener(value = "send", consumer = "inbox.send", group = "another")
        public void sent(Fact fact, DeliveryContext context) {}
    }

    @Test
    void multipleNamesShareStableGroupButSubscriptionsAndIdsAreUnique() {
        var registry = new EventRegistry(mock(ApplicationContext.class), new EventJson(new ObjectMapper()));
        registry.register(new Group());
        assertThat(registry.all()).hasSize(2).allMatch(l -> l.group().equals("inbox"));
        assertThat(registry.forEvent(
                        new EventEnvelope(UUID.randomUUID(), "read", 1, Instant.EPOCH, "conversation", null)))
                .singleElement()
                .satisfies(l -> assertThat(l.consumer()).isEqualTo("inbox.read"));
        assertThatThrownBy(() -> registry.register(new DuplicateName()))
                .hasMessageContaining("Duplicate event subscription");
        assertThatThrownBy(() -> registry.register(new ReassignedId()))
                .hasMessageContaining("Duplicate integration consumer");
    }
}
