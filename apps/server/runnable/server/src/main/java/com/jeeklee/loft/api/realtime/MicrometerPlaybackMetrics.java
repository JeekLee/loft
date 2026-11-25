package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.playback.application.port.PlaybackMetrics;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** TD-026. The boost gauge is the largest active channel boost; no user/item labels or unbounded meter series. */
@Component
// Meter handles are initialized before this bean is published (ARCHITECTURE_EXCEPTIONS: lifecycle-state).
@RequiredArgsConstructor(onConstructor_ = @SuppressWarnings("NullAway.Init"))
final class MicrometerPlaybackMetrics implements org.springframework.beans.factory.InitializingBean, PlaybackMetrics {
    private final MeterRegistry meterRegistry;
    private Timer lockWait;
    private Counter dropped;
    private Timer lateness;
    private Counter endFixes;
    private Counter occupancyFixes;
    private final ConcurrentHashMap<ChannelId, Integer> concurrentHashMap = new ConcurrentHashMap<>();

    @Override
    public void advanceLateness(long millis) {
        lateness.record(Math.max(0, millis), TimeUnit.MILLISECONDS);
    }

    @Override
    public void boost(ChannelId channel, int millis) {
        if (millis == 0) {
            concurrentHashMap.remove(channel);
        } else {
            concurrentHashMap.put(channel, millis);
        }
    }

    @Override
    public void forget(ChannelId channel) {
        concurrentHashMap.remove(channel);
    }

    @Override
    public void sweepFixed(String kind) {
        (kind.equals("end") ? endFixes : occupancyFixes).increment();
    }

    @Override
    public Runnable lockWait() {
        Timer.Sample sample = Timer.start(meterRegistry);
        return () -> sample.stop(lockWait);
    }

    @Override
    public void pushQueue(java.util.function.IntSupplier depth) {
        io.micrometer.core.instrument.Gauge.builder(
                        "loft.playback.push.queue", depth, java.util.function.IntSupplier::getAsInt)
                .strongReference(true)
                .register(meterRegistry);
    }

    @Override
    public void pushDropped() {
        dropped.increment();
    }

    @Override
    public void afterPropertiesSet() {

        lockWait = Timer.builder("loft.playback.channel.lock.wait")
                .publishPercentiles(.5, .95, .99)
                .register(meterRegistry);
        dropped = meterRegistry.counter("loft.playback.push.dropped");
        lateness = Timer.builder("loft.playback.advance.lateness")
                .publishPercentiles(.5, .95, .99)
                .description("Scheduled item end to processing time")
                .register(meterRegistry);
        endFixes = meterRegistry.counter("loft.playback.sweep.fixed", "kind", "end");
        occupancyFixes = meterRegistry.counter("loft.playback.sweep.fixed", "kind", "occupancy");
        meterRegistry.gauge(
                "loft.playback.delay.boost",
                concurrentHashMap,
                values -> values.values().stream()
                        .mapToInt(Integer::intValue)
                        .max()
                        .orElse(0));
    }
}
