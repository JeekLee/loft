package com.jeeklee.loft.playback.infrastructure.metrics;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class MicrometerPlaybackMetricsTest {
    @Test
    void latenessAndBoundedBoostSeriesAndSweepRecoveriesAreObservable() {
        var registry = new SimpleMeterRegistry();
        try {
            var metrics = new MicrometerPlaybackMetrics(registry);
            metrics.afterPropertiesSet();
            var a = ChannelId.studio("public-1");
            var b = ChannelId.studio("public-2");
            metrics.advanceLateness(73);
            metrics.advanceLateness(0);
            var timer = registry.get("loft.playback.advance.lateness").timer();
            assertThat(timer.count()).isEqualTo(2);
            assertThat(timer.totalTime(TimeUnit.MILLISECONDS)).isEqualTo(73);
            metrics.boost(a, 100);
            metrics.boost(b, 300);
            var gauge = registry.get("loft.playback.delay.boost").gauge();
            assertThat(gauge.value()).isEqualTo(300);
            metrics.forget(b);
            assertThat(gauge.value()).isEqualTo(100);
            metrics.boost(a, 0);
            assertThat(gauge.value()).isZero();
            var sample = metrics.lockWait();
            sample.run();
            assertThat(registry.get("loft.playback.channel.lock.wait").timer().count())
                    .isEqualTo(1);
            var depth = new java.util.concurrent.atomic.AtomicInteger(7);
            metrics.pushQueue(depth::get);
            metrics.pushDropped();
            assertThat(registry.get("loft.playback.push.queue").gauge().value()).isEqualTo(7);
            assertThat(registry.get("loft.playback.push.dropped").counter().count())
                    .isEqualTo(1);
            metrics.sweepFixed("end");
            metrics.sweepFixed("occupancy");
            assertThat(registry.get("loft.playback.sweep.fixed")
                            .tag("kind", "end")
                            .counter()
                            .count())
                    .isEqualTo(1);
            assertThat(registry.get("loft.playback.sweep.fixed")
                            .tag("kind", "occupancy")
                            .counter()
                            .count())
                    .isEqualTo(1);
        } finally {
            registry.close();
        }
    }
}
