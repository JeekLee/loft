package com.jeeklee.loft.shared.support.event;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

@Component
@lombok.RequiredArgsConstructor
public final class EventMetrics {
    private final MeterRegistry meterRegistry;
    private final java.util.concurrent.ConcurrentMap<String, java.util.concurrent.atomic.AtomicLong> gauges =
            new java.util.concurrent.ConcurrentHashMap<>();

    public void gauge(String metric, String name, String consumer, String status, long value) {
        String id = metric + ":" + name + ":" + consumer + ":" + status;
        gauges.computeIfAbsent(id, ignored -> {
                    var gauge = new java.util.concurrent.atomic.AtomicLong();
                    meterRegistry.gauge(
                            "loft.events." + metric,
                            io.micrometer.core.instrument.Tags.of("name", name, "consumer", consumer, "status", status),
                            gauge);
                    return gauge;
                })
                .set(value);
    }

    public void count(String metric, String name, String consumer, String status) {
        meterRegistry
                .counter("loft.events." + metric, "name", name, "consumer", consumer, "status", status)
                .increment();
    }

    public void time(String metric, String name, String consumer, String status, long nanos) {
        meterRegistry
                .timer("loft.events." + metric, "name", name, "consumer", consumer, "status", status)
                .record(nanos, java.util.concurrent.TimeUnit.NANOSECONDS);
    }
}
