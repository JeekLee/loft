package com.jeeklee.loft.shared.support.event;

/** Technical metadata; pass only primitive identifiers across application ports. */
public record DeliveryContext(EventEnvelope envelope, int attempt) {
    public java.util.UUID eventId() {
        return envelope.eventId();
    }

    public String name() {
        return envelope.name();
    }

    public int schemaVersion() {
        return envelope.schemaVersion();
    }
}
