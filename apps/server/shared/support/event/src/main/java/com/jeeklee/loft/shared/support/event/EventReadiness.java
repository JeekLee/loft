package com.jeeklee.loft.shared.support.event;

import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;

/** Poison backlog degrades the detailed contributor but does not fail readiness. */
@Component("integrationEventsReadinessHealthIndicator")
@lombok.RequiredArgsConstructor
public final class EventReadiness implements HealthIndicator {
    private final EventHealth eventHealth;

    @Override
    public Health health() {
        Health health = eventHealth.health();
        return health.getStatus().equals(org.springframework.boot.actuate.health.Status.DOWN)
                ? Health.down().build()
                : Health.up().build();
    }
}
