package com.jeeklee.loft.identity.infrastructure.external.event;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.identity.application.event.AccountDeleted;
import com.jeeklee.loft.identity.application.port.IntegrationEvents;
import com.jeeklee.loft.shared.support.event.EventEnvelope;
import com.jeeklee.loft.shared.support.event.IntegrationEventPublisher;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class OutboxIntegrationEvents implements IntegrationEvents {
    private final IntegrationEventPublisher integrationEventPublisher;
    private final ObjectMapper objectMapper;

    @Override
    public void publish(AccountDeleted fact) {
        integrationEventPublisher.publish(
                new EventEnvelope(
                        UUID.randomUUID(),
                        AccountDeleted.NAME,
                        1,
                        Instant.ofEpochMilli(fact.deletedAt()),
                        "user:" + fact.userId(),
                        null),
                objectMapper.valueToTree(fact));
    }
}
