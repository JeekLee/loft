package com.jeeklee.loft.studio.api.e2e;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Fallback;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Isolated gathering time control; playback, world and message policy retain the primary system Clock. */
@Component("studioEventClock")
@Fallback
@Profile("e2e")
public final class E2eStudioEventClock extends Clock {
    private final AtomicLong offset = new AtomicLong();
    private final ObjectProvider<Clock> clocks;

    public E2eStudioEventClock(ObjectProvider<Clock> clocks) {
        this.clocks = clocks;
    }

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
        return Clock.offset(clocks.getObject().withZone(zone), java.time.Duration.ofMillis(offset.get()));
    }

    @Override
    public Instant instant() {
        return clocks.getObject().instant().plusMillis(offset.get());
    }
}
