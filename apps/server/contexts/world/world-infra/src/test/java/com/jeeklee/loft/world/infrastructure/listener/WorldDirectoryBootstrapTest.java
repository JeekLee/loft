package com.jeeklee.loft.world.infrastructure.listener;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.studio.application.event.StudioRenamed;
import com.jeeklee.loft.studio.domain.model.common.StudioName;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import com.jeeklee.loft.world.application.port.StudioDirectory;
import com.jeeklee.loft.world.application.port.StudioFeed;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.studio.StudioEntry;
import com.jeeklee.loft.world.domain.model.studio.StudioInfo;
import com.jeeklee.loft.world.domain.model.studio.StudioKind;
import com.jeeklee.loft.world.infrastructure.lifecycle.WorldDirectoryBootstrap;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class WorldDirectoryBootstrapTest {
    private static final String ID = "0190a3b2-0000-7000-8000-0000000000aa";

    @Test
    void deltasRunConcurrentlyWithTheFullLoadAsOnBase() throws Exception {
        try (var sync = Executors.newSingleThreadExecutor();
                var lifecycle = Executors.newSingleThreadExecutor()) {
            var reading = new CountDownLatch(1);
            var release = new CountDownLatch(1);
            var current = new AtomicReference<>(entry("before"));
            var calls = new CopyOnWriteArrayList<String>();
            StudioDirectory directory = new StudioDirectory() {
                public Loaded load() {
                    StudioEntry snapshot = current.get();
                    reading.countDown();
                    await(release);
                    return new Loaded(List.of(snapshot), List.of(new FloorId("2")));
                }

                public Optional<StudioEntry> find(String id) {
                    return Optional.of(current.get());
                }
            };
            StudioFeed feed = new StudioFeed() {
                public void changed(StudioEntry studio) {
                    calls.add("changed " + studio.info().name());
                }

                public void closed(String id) {
                    calls.add("closed");
                }

                public void floorAdded(FloorId floor) {
                    calls.add("floor");
                }

                public void reload(StudioDirectory.Loaded loaded) {
                    calls.add("load " + loaded.studios().getFirst().info().name());
                }
            };
            var relay = new StudioEventRelay(directory, feed, threads(sync));
            var bootstrap = new WorldDirectoryBootstrap(directory, feed);
            var ready = CompletableFuture.runAsync(bootstrap::start, lifecycle);
            try {
                assertThat(reading.await(5, TimeUnit.SECONDS)).isTrue();
                assertThat(bootstrap.isRunning()).isFalse();
                assertThat(ready.isDone()).isFalse();
                current.set(entry("after"));
                relay.onRenamed(new StudioRenamed(
                        new StudioId(ID),
                        com.jeeklee.loft.studio.domain.model.studio.FloorSlot.of(2, 1),
                        new StudioName("before"),
                        new StudioName("after")));
                sync.submit(() -> {}).get(5, TimeUnit.SECONDS);
                assertThat(calls).containsExactly("changed after");
                assertThat(ready.isDone()).isFalse();
            } finally {
                release.countDown();
            }
            ready.get(5, TimeUnit.SECONDS);
            assertThat(calls).containsExactly("changed after", "load before");
            sync.submit(() -> {}).get(5, TimeUnit.SECONDS);
            assertThat(calls).containsExactly("changed after", "load before");
            assertThat(bootstrap.isRunning()).isTrue();
            assertThat(bootstrap.getPhase()).isEqualTo(Integer.MAX_VALUE - 4000);
            bootstrap.stop();
            assertThat(bootstrap.isRunning()).isFalse();
        }
    }

    @Test
    void aFailedFullLoadDoesNotOpenReadiness() {
        try (var sync = Executors.newSingleThreadExecutor()) {
            StudioDirectory directory = new StudioDirectory() {
                public Loaded load() {
                    throw new IllegalStateException("directory unavailable");
                }

                public Optional<StudioEntry> find(String id) {
                    return Optional.empty();
                }
            };
            StudioFeed feed = new StudioFeed() {
                public void changed(StudioEntry studio) {}

                public void closed(String id) {}

                public void floorAdded(FloorId floor) {}

                public void reload(StudioDirectory.Loaded loaded) {
                    throw new AssertionError("no partial load");
                }
            };
            var bootstrap = new WorldDirectoryBootstrap(directory, feed);
            assertThatThrownBy(bootstrap::start)
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("directory unavailable");
            assertThat(bootstrap.isRunning()).isFalse();
        }
    }

    private static StudioEventRelay.RelayThreads threads(java.util.concurrent.Executor executor) {
        return new StudioEventRelay.RelayThreads(
                new StudioEventRelay.Sync() {
                    public void execute(Runnable action) {
                        executor.execute(action);
                    }

                    public void schedule(Duration delay, Runnable action) {
                        throw new AssertionError("no retry needed");
                    }
                },
                null);
    }

    private static StudioEntry entry(String name) {
        return new StudioEntry(new StudioInfo(ID, name, null, false, new FloorId("2"), 1, StudioKind.PUBLIC), 0);
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(5, TimeUnit.SECONDS)) throw new AssertionError("load was not released");
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new AssertionError(failure);
        }
    }
}
