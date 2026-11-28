// Adapted from ActualBaseBootstrapReviewTest in the independent re-review evidence.
package com.jeeklee.loft.world.infrastructure.listener;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.studio.application.event.StudioLockChanged;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import com.jeeklee.loft.world.application.dto.WorldCommand;
import com.jeeklee.loft.world.application.port.StudioDirectory;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.studio.*;
import com.jeeklee.loft.world.infrastructure.lifecycle.StudioWorldFeed;
import com.jeeklee.loft.world.infrastructure.lifecycle.WorldDirectoryBootstrap;
import com.jeeklee.loft.world.infrastructure.runtime.WorldRuntime;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.SmartLifecycle;

class BootstrapRetryTimingTest {
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void fullLoadDoesNotPostponeTheFirstDeltaRetryDeadline(boolean base) throws Exception {
        String id = "0190a3b2-0000-7000-8000-0000000000aa";
        var now = new AtomicLong();
        var pending = new ArrayDeque<Runnable>();
        var due = new CopyOnWriteArrayList<Long>();
        var retries = new CopyOnWriteArrayList<Runnable>();
        class Queue implements java.util.concurrent.Executor {
            boolean draining;

            public void execute(Runnable task) {
                pending.add(task);
                if (draining) return;
                draining = true;
                try {
                    while (!pending.isEmpty()) pending.remove().run();
                } finally {
                    draining = false;
                }
            }

            void schedule(Duration delay, Runnable task) {
                due.add(now.get() + delay.toMillis());
                retries.add(task);
            }
        }
        var queue = new Queue();
        var commands = new CopyOnWriteArrayList<WorldCommand>();
        var host = mock(WorldRuntime.class);
        doAnswer(call -> {
                    commands.add(call.getArgument(0));
                    return null;
                })
                .when(host)
                .tell(any());
        var owner = new ParticipantId("0190a3b2-0000-7000-8000-0000000000bb");
        var unlocked =
                new StudioEntry(new StudioInfo(id, "old", owner, false, new FloorId("2"), 1, StudioKind.ALLOCATED), 0);
        var locked =
                new StudioEntry(new StudioInfo(id, "new", owner, true, new FloorId("2"), 1, StudioKind.ALLOCATED), 1);
        var snapshot = new StudioDirectory.Loaded(List.of(unlocked), List.of(new FloorId("2")));
        var committed = new AtomicReference<Consumer<StudioLockChanged>>();
        var directory = mock(StudioDirectory.class);
        when(directory.load()).thenAnswer(call -> {
            committed.get().accept(new StudioLockChanged(new StudioId(id), true, 1));
            now.set(500); // The snapshot read finishes 500 ms after the event.
            return snapshot;
        });
        when(directory.find(id))
                .thenThrow(new IllegalStateException("first reread fails"))
                .thenReturn(Optional.of(locked));
        SmartLifecycle lifecycle;
        if (base) {
            var feed = new BaseStudioWorldFeedReviewFixture(host, directory);
            var relay = new BaseStudioEventRelayReviewFixture(
                    directory,
                    feed,
                    new BaseStudioEventRelayReviewFixture.RelayThreads(
                            new BaseStudioEventRelayReviewFixture.Sync() {
                                public void execute(Runnable task) {
                                    queue.execute(task);
                                }

                                public void schedule(Duration delay, Runnable task) {
                                    queue.schedule(delay, task);
                                }
                            },
                            null));
            lifecycle = feed;
            committed.set(relay::onLockChanged);
        } else {
            var feed = new StudioWorldFeed(host);
            var relay = new StudioEventRelay(
                    directory,
                    feed,
                    new StudioEventRelay.RelayThreads(
                            new StudioEventRelay.Sync() {
                                public void execute(Runnable task) {
                                    queue.execute(task);
                                }

                                public void schedule(Duration delay, Runnable task) {
                                    queue.schedule(delay, task);
                                }
                            },
                            null));
            lifecycle = new WorldDirectoryBootstrap(directory, feed);
            committed.set(event -> relay.refresh(event.studioIdValue()));
        }
        var startup = Executors.newSingleThreadExecutor();
        Future<?> ready = null;
        if (base) lifecycle.start();
        else {
            ready = startup.submit(lifecycle::start);
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while ((retries.isEmpty() || commands.isEmpty()) && System.nanoTime() < deadline) Thread.onSpinWait();
            assertThat(lifecycle.isRunning()).isFalse();
        }
        if (base) assertThat(lifecycle.isRunning()).isTrue();
        assertThat(now.get()).isEqualTo(500);
        assertThat(commands).containsExactly(new WorldCommand.LoadDirectory(snapshot.studios(), snapshot.floors()));
        assertThat(due).containsExactly(1000L);
        now.set(1000);
        if (due.getFirst() <= now.get()) retries.getFirst().run();
        if (ready != null) {
            ready.get(5, TimeUnit.SECONDS);
            assertThat(lifecycle.isRunning()).isTrue();
        }
        assertThat(commands.getLast()).isEqualTo(new WorldCommand.StudioChanged(locked));
        lifecycle.stop();
        startup.shutdownNow();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void fullLoadAndFailedDeltasRemainConcurrentBeforeReadiness(boolean base) throws Exception {
        String id = "0190a3b2-0000-7000-8000-0000000000aa";
        var reading = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var retryScheduled = new CountDownLatch(1);
        var delays = new CopyOnWriteArrayList<Duration>();
        var retries = new CopyOnWriteArrayList<Runnable>();
        var commands = new CopyOnWriteArrayList<WorldCommand>();
        var host = mock(WorldRuntime.class);
        doAnswer(call -> {
                    commands.add(call.getArgument(0));
                    return null;
                })
                .when(host)
                .tell(any());
        var snapshot = new StudioDirectory.Loaded(
                List.of(new StudioEntry(
                        new StudioInfo(
                                id,
                                "old",
                                new ParticipantId("0190a3b2-0000-7000-8000-0000000000bb"),
                                false,
                                new FloorId("2"),
                                1,
                                StudioKind.ALLOCATED),
                        0)),
                List.of(new FloorId("2")));
        var locked = new StudioEntry(
                new StudioInfo(
                        id,
                        "locked",
                        snapshot.studios().getFirst().info().owner(),
                        true,
                        new FloorId("2"),
                        1,
                        StudioKind.ALLOCATED),
                1);
        var directory = mock(StudioDirectory.class);
        when(directory.load()).thenAnswer(call -> {
            reading.countDown();
            assertThat(release.await(5, TimeUnit.SECONDS)).isTrue();
            return snapshot;
        });
        when(directory.find(id)).thenThrow(new IllegalStateException("transient database failure"));
        try (var sync = Executors.newSingleThreadExecutor();
                var lifecycleThread = Executors.newSingleThreadExecutor()) {
            SmartLifecycle lifecycle;
            Consumer<StudioLockChanged> committed;
            if (base) {
                var feed = new BaseStudioWorldFeedReviewFixture(host, directory);
                var relay = new BaseStudioEventRelayReviewFixture(
                        directory,
                        feed,
                        new BaseStudioEventRelayReviewFixture.RelayThreads(
                                new BaseStudioEventRelayReviewFixture.Sync() {
                                    public void execute(Runnable task) {
                                        sync.execute(task);
                                    }

                                    public void schedule(Duration delay, Runnable task) {
                                        delays.add(delay);
                                        retryScheduled.countDown();
                                    }
                                },
                                null));
                lifecycle = feed;
                committed = relay::onLockChanged;
            } else {
                var feed = new StudioWorldFeed(host);
                var relay = new StudioEventRelay(
                        directory,
                        feed,
                        new StudioEventRelay.RelayThreads(
                                new StudioEventRelay.Sync() {
                                    public void execute(Runnable task) {
                                        sync.execute(task);
                                    }

                                    public void schedule(Duration delay, Runnable task) {
                                        delays.add(delay);
                                        retries.add(task);
                                        retryScheduled.countDown();
                                    }
                                },
                                null));
                lifecycle = new WorldDirectoryBootstrap(directory, feed);
                committed = event -> relay.refresh(event.studioIdValue());
            }
            var ready = lifecycleThread.submit(lifecycle::start);
            try {
                assertThat(reading.await(5, TimeUnit.SECONDS)).isTrue();
                committed.accept(new StudioLockChanged(new StudioId(id), true, 1));
                assertThat(retryScheduled.await(5, TimeUnit.SECONDS)).isTrue();
            } finally {
                release.countDown();
            }
            if (!base) {
                assertThat(lifecycle.isRunning()).isFalse();
                assertThat(ready.isDone()).isFalse();
                doReturn(Optional.of(locked)).when(directory).find(id);
                retries.getFirst().run();
            }
            ready.get(5, TimeUnit.SECONDS);
            sync.submit(() -> {}).get(5, TimeUnit.SECONDS);
            assertThat(lifecycle.isRunning()).isTrue();
            if (base)
                assertThat(commands)
                        .containsExactly(new WorldCommand.LoadDirectory(snapshot.studios(), snapshot.floors()));
            else
                assertThat(commands)
                        .containsExactly(
                                new WorldCommand.LoadDirectory(snapshot.studios(), snapshot.floors()),
                                new WorldCommand.StudioChanged(locked));
            assertThat(delays).containsExactly(Duration.ofSeconds(1));
            lifecycle.stop();
        }
    }
}
