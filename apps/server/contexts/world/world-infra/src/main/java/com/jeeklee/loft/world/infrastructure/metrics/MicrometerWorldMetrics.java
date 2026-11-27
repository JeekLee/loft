package com.jeeklee.loft.world.infrastructure.metrics;

import com.jeeklee.loft.world.application.dto.WorldCommand;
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
 *
 * <p>One timer per kind of the sealed {@link WorldCommand} is registered here, up front: registering takes the
 * registry's meter lock (which an actuator scrape also takes), so the actor thread only looks a timer up and records.
 * The published percentiles and {@code MAX} cover Micrometer's decaying window (about 2 minutes), not the server's
 * whole life; the time is the command's handling only, not its wait in the mailbox.
 */
public final class MicrometerWorldMetrics implements WorldMetrics {

    static final String NAME = "loft.world.command";

    private final MeterRegistry registry;
    private final Map<Class<?>, Timer> timers = new ConcurrentHashMap<>();

    public MicrometerWorldMetrics(MeterRegistry registry) {
        this.registry = registry;
        for (Class<?> kind : WorldCommand.class.getPermittedSubclasses()) {
            timers.put(kind, timerFor(kind));
        }
    }

    @Override
    public Sample start(WorldCommand command) {
        // Always registered by the constructor (sealed); computeIfAbsent only guards a kind added without a rebuild.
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
