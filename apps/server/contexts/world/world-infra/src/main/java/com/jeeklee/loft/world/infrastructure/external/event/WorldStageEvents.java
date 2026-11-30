package com.jeeklee.loft.world.infrastructure.external.event;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.shared.support.event.BestEffortEvents;
import com.jeeklee.loft.shared.support.event.EventEnvelope;
import com.jeeklee.loft.world.application.event.StageFact;
import com.jeeklee.loft.world.application.port.StageIntegrationEvents;
import java.time.Clock;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Memory-only path: no outbox, retries, durable stage journal or restart replay. */
@Component
@RequiredArgsConstructor
public class WorldStageEvents implements StageIntegrationEvents {
    private final BestEffortEvents bestEffortEvents;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    @Override
    public void publishBestEffort(String name, StageFact fact) {
        bestEffortEvents.enqueueOnce(
                new EventEnvelope(UUID.randomUUID(), name, 1, clock.instant(), "stage:" + fact.studioId(), null),
                objectMapper.valueToTree(fact));
    }
}
