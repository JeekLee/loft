package com.jeeklee.loft.shared.support.event;

import java.time.Duration;
import java.time.Instant;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;

@Component("integrationEventsHealthIndicator")
@lombok.RequiredArgsConstructor
public final class EventHealth implements HealthIndicator {
    private final EventStore eventStore;
    private final EventDispatcher eventDispatcher;
    private final BestEffortEvents bestEffortEvents;

    @Override
    public Health health() {
        if (!eventDispatcher.enabled())
            return Health.unknown().withDetail("dispatcherEnabled", false).build();
        Instant success = eventDispatcher.lastSuccess();
        boolean unavailable = success == null
                || eventDispatcher.databaseError()
                || Duration.between(success, Instant.now()).toMinutes() >= 1;
        var builder = unavailable ? Health.down() : Health.up();
        try {
            var backlog = eventStore.backlog();
            if (((Number) backlog.getOrDefault("unresolved_consumers", 0)).longValue() > 0) builder.down();
            else if (!unavailable
                    && (((Number) backlog.getOrDefault("failed", 0)).longValue() > 0
                            || ((Number) backlog.getOrDefault("oldest_pending_seconds", 0)).doubleValue() > 300))
                builder.status("DEGRADED");
            builder.withDetails(backlog);
        } catch (RuntimeException failure) {
            builder.down().withDetail("databaseError", true);
        }
        return builder.withDetail("lastSuccessfulPoll", success == null ? "never" : success.toString())
                .withDetail("pollerDatabaseError", eventDispatcher.databaseError())
                .withDetail("bestEffortQueue", bestEffortEvents.queued())
                .withDetail("bestEffortDrops", bestEffortEvents.dropped())
                .withDetail("bestEffortFailures", bestEffortEvents.failures())
                .build();
    }
}
