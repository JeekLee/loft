package com.jeeklee.loft.world.api.event;

import com.jeeklee.loft.shared.support.event.InProcessIntegrationEvents;
import com.jeeklee.loft.world.application.port.WorldWireDelivery;
import com.jeeklee.loft.world.application.service.WorldFacade;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.stereotype.Component;

/** Name/JSON conversion on the existing actor-baseline and world-occupancy paths; no outbox or new executor. */
@Component
@RequiredArgsConstructor
public class LegacyAudienceEvents implements InitializingBean {
    private final WorldFacade worldFacade;
    private final WorldWireDelivery worldWireDelivery;
    private final InProcessIntegrationEvents inProcessIntegrationEvents;

    public record Baseline(
            String user, String connection, @Nullable String channel, long generation, long epoch) {}

    public record Occupancy(@Nullable String studioId, boolean occupied) {}

    @Override
    public void afterPropertiesSet() {
        worldWireDelivery.onBaseline((user, connection) -> {
            var fence = worldWireDelivery.fence(connection);
            if (fence == null) return;
            String channel = worldFacade
                    .spaceOf(user)
                    .map(at -> at.studioId() == null ? "hall" : "studio:" + at.studioId())
                    .orElse(null);
            inProcessIntegrationEvents.publish(
                    "world.baseline-queued",
                    new Baseline(user, connection, channel, fence.generation(), fence.epoch()));
        });
        worldFacade.onOccupancy((at, occupied) -> inProcessIntegrationEvents.publish(
                "world.space-occupancy-changed", new Occupancy(at.studioId(), occupied)));
    }
}
