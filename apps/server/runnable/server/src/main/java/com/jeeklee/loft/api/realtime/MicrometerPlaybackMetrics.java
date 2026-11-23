package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.playback.application.port.PlaybackMetrics;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Component;

/** TD-026. The boost gauge is the largest active channel boost; no user/item labels or unbounded meter series. */
@Component
final class MicrometerPlaybackMetrics implements PlaybackMetrics {
    private final MeterRegistry registry;
    private final Timer lockWait;
    private final Counter dropped;
    private final Timer lateness;
    private final Counter endFixes;
    private final Counter occupancyFixes;
    private final ConcurrentHashMap<ChannelId, Integer> boosts = new ConcurrentHashMap<>();

    MicrometerPlaybackMetrics(MeterRegistry registry) {
        this.registry = registry;
        lockWait = Timer.builder("loft.playback.channel.lock.wait")
                .publishPercentiles(.5, .95, .99)
                .register(registry);
        dropped = registry.counter("loft.playback.push.dropped");
        lateness = Timer.builder("loft.playback.advance.lateness")
                .publishPercentiles(.5, .95, .99)
                .description("Scheduled item end to processing time")
                .register(registry);
        endFixes = registry.counter("loft.playback.sweep.fixed", "kind", "end");
        occupancyFixes = registry.counter("loft.playback.sweep.fixed", "kind", "occupancy");
        registry.gauge(
                "loft.playback.delay.boost",
                boosts,
                values -> values.values().stream()
                        .mapToInt(Integer::intValue)
                        .max()
                        .orElse(0));
    }

    @Override
    public void advanceLateness(long millis) {
        lateness.record(Math.max(0, millis), TimeUnit.MILLISECONDS);
    }

    @Override
    public void boost(ChannelId channel, int millis) {
        if (millis == 0) {
            boosts.remove(channel);
        } else {
            boosts.put(channel, millis);
        }
    }

    @Override
    public void forget(ChannelId channel) {
        boosts.remove(channel);
    }

    @Override
    public void sweepFixed(String kind) {
        (kind.equals("end") ? endFixes : occupancyFixes).increment();
    }

    @Override
    public Runnable lockWait() {
        Timer.Sample sample = Timer.start(registry);
        return () -> sample.stop(lockWait);
    }

    @Override
    public void pushQueue(java.util.function.IntSupplier depth) {
        io.micrometer.core.instrument.Gauge.builder(
                        "loft.playback.push.queue", depth, java.util.function.IntSupplier::getAsInt)
                .strongReference(true)
                .register(registry);
    }

    @Override
    public void pushDropped() {
        dropped.increment();
    }
}
