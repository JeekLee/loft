package com.jeeklee.loft.shared.support.event;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("loft.events")
public record EventProperties(
        Duration pollInterval,
        Duration lease,
        Duration initialBackoff,
        Duration maxBackoff,
        int maxAttempts,
        int workers,
        int capacity,
        int batchSize,
        Duration eventRetention,
        Duration receiptRetention) {
    public EventProperties {
        pollInterval = pollInterval == null ? Duration.ofMillis(250) : pollInterval;
        lease = lease == null ? Duration.ofSeconds(30) : lease;
        initialBackoff = initialBackoff == null ? Duration.ofSeconds(1) : initialBackoff;
        maxBackoff = maxBackoff == null ? Duration.ofMinutes(5) : maxBackoff;
        maxAttempts = maxAttempts == 0 ? 12 : maxAttempts;
        workers = workers == 0 ? 2 : workers;
        capacity = capacity == 0 ? 256 : capacity;
        batchSize = batchSize == 0 ? 100 : batchSize;
        eventRetention = eventRetention == null ? Duration.ofDays(7) : eventRetention;
        receiptRetention = receiptRetention == null ? Duration.ofDays(30) : receiptRetention;
        if (pollInterval.isNegative()
                || pollInterval.isZero()
                || lease.isNegative()
                || lease.isZero()
                || initialBackoff.isNegative()
                || initialBackoff.isZero()
                || maxBackoff.compareTo(initialBackoff) < 0
                || maxAttempts < 1
                || workers < 1
                || capacity < 1
                || batchSize < 1
                || eventRetention.isNegative()
                || receiptRetention.compareTo(eventRetention) <= 0)
            throw new IllegalArgumentException("Invalid integration event configuration");
    }

    public static EventProperties defaults() {
        return new EventProperties(
                Duration.ofMillis(250),
                Duration.ofSeconds(30),
                Duration.ofSeconds(1),
                Duration.ofMinutes(5),
                12,
                2,
                256,
                100,
                Duration.ofDays(7),
                Duration.ofDays(30));
    }
}
