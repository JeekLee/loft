package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.application.port.WorldMetrics;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The world actor's command timer {@code loft.world.command} (tag {@code command} = the command's kind, e.g.
 * {@code Tick}), with p50/p95/p99 published. Under the {@code dev} profile it is readable at
 * {@code /actuator/metrics/loft.world.command?tag=command:Tick} (and {@code .percentile} with {@code phi}); the load
 * smoke reads it (docs/load-smoke.md). Time comes from the registry's clock, never from the actor.
 */
final class MicrometerWorldMetrics implements WorldMetrics {

    static final String NAME = "loft.world.command";

    private final MeterRegistry registry;
    private final Map<Class<?>, Timer> timers = new ConcurrentHashMap<>();

    MicrometerWorldMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    @Override
    public Sample start(WorldCommand command) {
        Timer timer = timers.computeIfAbsent(command.getClass(), this::timerFor);
        Timer.Sample sample = Timer.start(registry);
        return () -> sample.stop(timer);
    }

    private Timer timerFor(Class<?> kind) {
        return Timer.builder(NAME)
                .description("Time the world actor spends on one command, its sends to the outbound queues included")
                .tag("command", kind.getSimpleName())
                .publishPercentiles(0.5, 0.95, 0.99)
                .register(registry);
    }
}
