package com.jeeklee.loft.shared.support.event;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Name/JSON bridge for existing synchronous Spring after-commit paths; no persistence, retries or new threads. */
@Component
@RequiredArgsConstructor
public class InProcessIntegrationEvents {
    private final EventRegistry eventRegistry;
    private final ObjectMapper objectMapper;
    private final java.time.Clock clock;

    public void publish(String name, Object fact) {
        var envelope = new EventEnvelope(UUID.randomUUID(), name, 1, clock.instant(), null, null);
        var payload = objectMapper.valueToTree(fact);
        var context = new DeliveryContext(envelope, 1);
        for (var listener : eventRegistry.forEvent(envelope)) eventRegistry.invoke(listener, payload, context);
    }
}
