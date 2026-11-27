package com.jeeklee.loft.shared.support.event;

import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;

public final class EventBackoff {
    private final EventProperties properties;

    public EventBackoff(EventProperties properties) {
        this.properties = properties;
    }

    public Duration ceiling(int attempt) {
        long initial = properties.initialBackoff().toMillis();
        long maximum = properties.maxBackoff().toMillis();
        long value = initial;
        for (int i = 1; i < attempt && value < maximum; i++) value = value > maximum / 2 ? maximum : value * 2;
        return Duration.ofMillis(Math.min(value, maximum));
    }

    public Duration delay(int attempt) {
        return Duration.ofMillis(
                ThreadLocalRandom.current().nextLong(ceiling(attempt).toMillis() + 1));
    }
}
