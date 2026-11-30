package com.jeeklee.loft.studio.infrastructure.external.realtime;

import com.jeeklee.loft.shared.support.event.InProcessIntegrationEvents;
import com.jeeklee.loft.studio.application.port.StudioEventPusher;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Called by the existing after-commit synchronization, or the existing e2e clock hook. */
@Component
@RequiredArgsConstructor
public class StudioGatheringChanges implements StudioEventPusher {
    private final InProcessIntegrationEvents inProcessIntegrationEvents;

    public record Gatherings(boolean changed) {}

    @Override
    public void changed() {
        inProcessIntegrationEvents.publish("studio.gatherings-changed", new Gatherings(true));
    }
}
