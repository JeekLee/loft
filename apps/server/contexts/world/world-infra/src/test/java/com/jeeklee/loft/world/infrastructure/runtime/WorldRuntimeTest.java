package com.jeeklee.loft.world.infrastructure.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.jeeklee.loft.world.application.dto.*;
import com.jeeklee.loft.world.application.port.*;
import com.jeeklee.loft.world.domain.event.WorldReply;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import com.jeeklee.loft.world.domain.model.floor.*;
import com.jeeklee.loft.world.domain.model.presence.ConnectionId;
import com.jeeklee.loft.world.infrastructure.config.WorldProperties;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class WorldRuntimeTest {
    @Test
    void shutdownDiscardsQueuedCommandsAndLateCallbacksWithoutRevivingTheMailbox() throws Exception {
        var entered = new CountDownLatch(1);
        var thread = new AtomicReference<String>();
        var blocked = new CountDownLatch(1);
        WorldMetrics metrics = command -> {
            thread.set(Thread.currentThread().getName());
            entered.countDown();
            try {
                blocked.await();
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            }
            return () -> {};
        };
        FloorMap map = new FloorMap(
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
        WorldOutbox outbox = new WorldOutbox() {
            public void reply(ConnectionId to, WorldReply reply) {}

            public void broadcast(FloorBroadcast broadcast) {}

            public void audibleSet(AudibleSet update) {}

            public void performState(PerformState state) {}

            public void stageChanged(StageChange change) {}
        };
        try (var io = Executors.newSingleThreadExecutor()) {
            var host = new WorldRuntime(new WorldRuntime.Inputs(
                    new WorldMaps(map, map, map),
                    new WorldProperties(50, Duration.ofMinutes(10), 200, 1000, 1, Duration.ofSeconds(10)),
                    outbox,
                    connection -> true,
                    io,
                    Clock.systemUTC(),
                    metrics,
                    StudioBans.UNAVAILABLE));
            host.afterPropertiesSet();
            host.start();
            try {
                host.tell(new WorldCommand.Tick());
                assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
                var answer = new CompletableFuture<
                        java.util.Map<com.jeeklee.loft.world.domain.model.common.ParticipantId, Whereabouts>>();
                host.tell(new WorldCommand.Locate(Set.of(), answer));
                assertThat(host.offer(new WorldCommand.Tick())).isFalse();
                host.stop();
                assertThat(host.isRunning()).isFalse();
                assertThat(host.queuedCommands()).isZero();
                assertThat(answer.isDone()).isFalse();
                assertThat(io.isShutdown()).isTrue();
                assertThat(thread.get()).startsWith("world-actor-");
                assertThat(host.getPhase()).isEqualTo(Integer.MAX_VALUE - 4096);
                assertThatCode(() -> host.tell(new WorldCommand.Tick())).doesNotThrowAnyException();
                assertThatCode(host::stop).doesNotThrowAnyException();
            } finally {
                blocked.countDown();
                host.stop();
            }
        }
    }
}
