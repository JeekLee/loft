package com.jeeklee.loft.gathering.api.e2e;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Isolated gathering time control; playback, world and message policy retain the primary system Clock. */
@Component("gatheringClock")
@Profile("e2e")
public final class E2eGatheringClock extends Clock {
    private final AtomicLong offset = new AtomicLong();

    public void advance(long millis) {
        if (millis < 0) throw new IllegalArgumentException("forward-only advance required");
        offset.updateAndGet(value -> Math.addExact(value, millis));
    }

    public void reset() {
        offset.set(0);
    }

    @Override
    public ZoneId getZone() {
        return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return Clock.offset(Clock.system(zone), java.time.Duration.ofMillis(offset.get()));
    }

    @Override
    public Instant instant() {
        return Instant.now().plusMillis(offset.get());
    }
}
