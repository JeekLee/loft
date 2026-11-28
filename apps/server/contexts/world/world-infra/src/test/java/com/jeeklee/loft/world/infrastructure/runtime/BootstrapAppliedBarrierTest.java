package com.jeeklee.loft.world.infrastructure.runtime;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.mock;

import com.jeeklee.loft.world.application.dto.*;
import com.jeeklee.loft.world.application.port.*;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import com.jeeklee.loft.world.domain.model.floor.*;
import com.jeeklee.loft.world.infrastructure.config.WorldProperties;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;

class BootstrapAppliedBarrierTest {
    @Test
    void bootstrapCannotAcknowledgeUntilEarlierActorCommandsHaveCompleted() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        WorldMetrics metrics = command -> {
            if (command instanceof WorldCommand.Locate) {
                entered.countDown();
                try {
                    release.await();
                } catch (InterruptedException failure) {
                    Thread.currentThread().interrupt();
                }
            }
            return () -> {};
        };
        var map = new FloorMap(
                new FloorInfo(new FloorId("1"), 1, "test"),
                10,
                8,
                32,
                List.of(),
                List.of(new WorldPoint(48, 48)),
                List.of(),
                List.of(),
                List.of(),
                0);
        try (var io = Executors.newSingleThreadExecutor();
                var lifecycle = Executors.newSingleThreadExecutor()) {
            var host = new WorldRuntime(new WorldRuntime.Inputs(
                    new WorldMaps(map, map, map),
                    new WorldProperties(50, Duration.ofMinutes(10), 200, 1000, 10_000, Duration.ofSeconds(10)),
                    mock(WorldOutbox.class),
                    connection -> true,
                    io,
                    Clock.systemUTC(),
                    metrics,
                    StudioBans.UNAVAILABLE));
            host.afterPropertiesSet();
            host.start();
            var answer =
                    new CompletableFuture<Map<com.jeeklee.loft.world.domain.model.common.ParticipantId, Whereabouts>>();
            Future<?> applied = null;
            try {
                host.tell(new WorldCommand.Locate(Set.of(), answer));
                assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
                applied = lifecycle.submit(host::awaitBootstrapApplied);
                Future<?> waiting = applied;
                assertThatThrownBy(() -> waiting.get(100, TimeUnit.MILLISECONDS))
                        .isInstanceOf(TimeoutException.class);
                assertThat(answer.isDone()).isFalse();
                release.countDown();
                applied.get(5, TimeUnit.SECONDS);
                assertThat(answer.isDone()).isTrue();
            } finally {
                release.countDown();
                if (applied != null) applied.cancel(true);
                host.stop();
            }
        }
    }
}
