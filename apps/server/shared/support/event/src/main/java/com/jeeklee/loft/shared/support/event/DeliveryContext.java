package com.jeeklee.loft.shared.support.event;

/** Technical metadata; pass only primitive identifiers across application ports. */
public record DeliveryContext(
        EventEnvelope envelope,
        int attempt,
        @org.jspecify.annotations.Nullable String producerTransactionId,
        @org.jspecify.annotations.Nullable String producerSnapshot) {
    public DeliveryContext(EventEnvelope envelope, int attempt) {
        this(envelope, attempt, null, null);
    }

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
