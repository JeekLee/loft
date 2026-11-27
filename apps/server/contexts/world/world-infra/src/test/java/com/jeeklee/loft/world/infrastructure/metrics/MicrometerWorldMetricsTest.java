package com.jeeklee.loft.world.infrastructure.metrics;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.world.application.dto.WorldCommand;
import io.micrometer.core.instrument.MockClock;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleConfig;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class MicrometerWorldMetricsTest {

    private final MockClock clock = new MockClock();
    private final SimpleMeterRegistry registry = new SimpleMeterRegistry(SimpleConfig.DEFAULT, clock);
    private final MicrometerWorldMetrics metrics = new MicrometerWorldMetrics(registry);

    @Test
    void registersATimerPerCommandKindUpFrontSoTheActorThreadNeverRegisters() {
        for (Class<?> kind : WorldCommand.class.getPermittedSubclasses()) {
            assertThat(registry.find("loft.world.command")
                            .tag("command", kind.getSimpleName())
                            .timer())
                    .as(kind.getSimpleName())
                    .isNotNull();
        }
    }

    @Test
    void timesCommandsByKindOnTheRegistryClock() {
        var sample = metrics.start(new WorldCommand.Tick());
        clock.add(Duration.ofMillis(3));
        sample.stop();
        metrics.start(new WorldCommand.PeriodicCheck()).stop();

        Timer tick = registry.get("loft.world.command").tag("command", "Tick").timer();
        assertThat(tick.count()).isEqualTo(1);
        assertThat(tick.totalTime(TimeUnit.MILLISECONDS)).isEqualTo(3.0);
        assertThat(registry.get("loft.world.command")
                        .tag("command", "PeriodicCheck")
                        .timer()
                        .count())
                .isEqualTo(1);
    }
}
