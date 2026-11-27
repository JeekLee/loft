package com.jeeklee.loft.shared.support.event;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public record EventEnvelope(
        UUID eventId,
        String name,
        int schemaVersion,
        Instant occurredAt,
        @Nullable String orderingKey,
        @Nullable String correlationId) {
    public EventEnvelope {
        Objects.requireNonNull(eventId);
        Objects.requireNonNull(occurredAt);
        if (name.isBlank()
                || name.length() > 160
                || schemaVersion < 1
                || (orderingKey != null && (orderingKey.isBlank() || orderingKey.length() > 240))
                || (correlationId != null && correlationId.length() > 128)) {
            throw new IllegalArgumentException("Invalid integration event envelope");
        }
    }
}
