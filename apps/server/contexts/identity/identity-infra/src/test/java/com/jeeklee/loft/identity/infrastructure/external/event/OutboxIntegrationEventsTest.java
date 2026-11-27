package com.jeeklee.loft.identity.infrastructure.external.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.identity.application.event.AccountDeleted;
import com.jeeklee.loft.shared.support.event.EventEnvelope;
import com.jeeklee.loft.shared.support.event.IntegrationEventPublisher;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class OutboxIntegrationEventsTest {
    @Test
    void publishesTheCatalogSchemaDurablyWithTheUserOrderingKey() throws Exception {
        var publisher = mock(IntegrationEventPublisher.class);
        var mapper = new ObjectMapper();
        var adapter = new OutboxIntegrationEvents(publisher, mapper);
        adapter.publish(new AccountDeleted("user-1", 1795737600000L));
        var envelope = ArgumentCaptor.forClass(EventEnvelope.class);
        var payload = ArgumentCaptor.forClass(JsonNode.class);
        verify(publisher).publish(envelope.capture(), payload.capture());
        assertThat(envelope.getValue().name()).isEqualTo("identity.account-deleted");
        assertThat(envelope.getValue().schemaVersion()).isEqualTo(1);
        assertThat(envelope.getValue().orderingKey()).isEqualTo("user:user-1");
        assertThat(envelope.getValue().occurredAt()).isEqualTo(Instant.ofEpochMilli(1795737600000L));
        assertThat(payload.getValue())
                .isEqualTo(mapper.readTree("{\"userId\":\"user-1\",\"deletedAt\":1795737600000}"));
        verifyNoMoreInteractions(publisher);
    }
}
