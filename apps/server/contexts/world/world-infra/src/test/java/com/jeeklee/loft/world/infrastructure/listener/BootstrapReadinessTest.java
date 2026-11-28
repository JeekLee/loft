package com.jeeklee.loft.world.infrastructure.listener;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.world.application.dto.WorldCommand;
import com.jeeklee.loft.world.application.port.StudioDirectory;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.studio.*;
import com.jeeklee.loft.world.infrastructure.lifecycle.*;
import com.jeeklee.loft.world.infrastructure.runtime.WorldRuntime;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class BootstrapReadinessTest {
    @org.junit.jupiter.api.Test
    void aDeltaThatSucceedsDuringLoadIsAppliedAfterTheSnapshot() {
        String id = "0190a3b2-0000-7000-8000-0000000000aa";
        var unlocked = new StudioEntry(
                new StudioInfo(id, "studio", null, false, new FloorId("2"), 1, StudioKind.ALLOCATED), 0);
        var locked =
                new StudioEntry(new StudioInfo(id, "studio", null, true, new FloorId("2"), 1, StudioKind.ALLOCATED), 1);
        var directory = mock(StudioDirectory.class);
        var host = mock(WorldRuntime.class);
        var feed = new StudioWorldFeed(host);
        var relay = new StudioEventRelay(
                directory,
                feed,
                new StudioEventRelay.RelayThreads(
                        new StudioEventRelay.Sync() {
                            @Override
                            public void execute(Runnable task) {
                                task.run();
                            }

                            @Override
                            public void schedule(Duration delay, Runnable task) {
                                throw new AssertionError("No retry needed");
                            }
                        },
                        null));
        when(directory.find(id)).thenReturn(Optional.of(locked));
        when(directory.load()).thenAnswer(call -> {
            relay.refresh(id);
            verifyNoInteractions(host);
            return new StudioDirectory.Loaded(List.of(unlocked), List.of(new FloorId("2")));
        });
        var bootstrap = new WorldDirectoryBootstrap(directory, feed);
        bootstrap.start();
        assertThat(bootstrap.isRunning()).isTrue();
        var order = inOrder(host);
        order.verify(host).tell(new WorldCommand.LoadDirectory(List.of(unlocked), List.of(new FloorId("2"))));
        order.verify(host).tell(new WorldCommand.StudioChanged(locked));
        order.verify(host).awaitBootstrapApplied();
        order.verifyNoMoreInteractions();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void coveredRetryMustSucceedBeforeReadiness(boolean exhaust) throws Exception {
        String id = "0190a3b2-0000-7000-8000-0000000000aa";
        var unlocked = new StudioEntry(
                new StudioInfo(id, "studio", null, false, new FloorId("2"), 1, StudioKind.ALLOCATED), 0);
        var locked =
                new StudioEntry(new StudioInfo(id, "studio", null, true, new FloorId("2"), 1, StudioKind.ALLOCATED), 1);
        var directory = mock(StudioDirectory.class);
        var host = mock(WorldRuntime.class);
        var commands = new CopyOnWriteArrayList<WorldCommand>();
        var snapshotQueued = new CountDownLatch(1);
        doAnswer(call -> {
                    WorldCommand command = call.getArgument(0);
                    commands.add(command);
                    if (command instanceof WorldCommand.LoadDirectory) snapshotQueued.countDown();
                    return null;
                })
                .when(host)
                .tell(any());
        var feed = new StudioWorldFeed(host);
        var retries = new LinkedBlockingQueue<Runnable>();
        var delays = new CopyOnWriteArrayList<Duration>();
        var relay = new StudioEventRelay(
                directory,
                feed,
                new StudioEventRelay.RelayThreads(
                        new StudioEventRelay.Sync() {
                            public void execute(Runnable task) {
                                task.run();
                            }

                            public void schedule(Duration delay, Runnable task) {
                                delays.add(delay);
                                retries.add(task);
                            }
                        },
                        null));
        when(directory.load()).thenAnswer(call -> {
            relay.refresh(id);
            return new StudioDirectory.Loaded(List.of(unlocked), List.of(new FloorId("2")));
        });
        when(directory.find(id)).thenThrow(new IllegalStateException("reread unavailable"));
        var bootstrap = new WorldDirectoryBootstrap(directory, feed);
        try (var executor = Executors.newSingleThreadExecutor()) {
            var ready = executor.submit(bootstrap::start);
            try {
                assertThat(snapshotQueued.await(5, TimeUnit.SECONDS)).isTrue();
                assertThat(bootstrap.isRunning()).isFalse();
                assertThat(ready.isDone()).isFalse();
                assertThat(commands)
                        .containsExactly(new WorldCommand.LoadDirectory(List.of(unlocked), List.of(new FloorId("2"))));
                if (!exhaust) doReturn(Optional.of(locked)).when(directory).find(id);
                int count = exhaust ? StudioEventRelay.RETRY_DELAYS.size() : 1;
                for (int i = 0; i < count; i++) {
                    Runnable retry = retries.poll(5, TimeUnit.SECONDS);
                    assertThat(retry).isNotNull();
                    retry.run();
                }
                if (exhaust) {
                    assertThatThrownBy(() -> ready.get(5, TimeUnit.SECONDS))
                            .isInstanceOf(ExecutionException.class)
                            .hasRootCauseMessage("reread unavailable");
                    assertThat(bootstrap.isRunning()).isFalse();
                    assertThat(delays).containsExactlyElementsOf(StudioEventRelay.RETRY_DELAYS);
                    verify(directory, times(6)).find(id);
                    assertThat(commands).hasSize(1);
                } else {
                    ready.get(5, TimeUnit.SECONDS);
                    assertThat(bootstrap.isRunning()).isTrue();
                    assertThat(commands)
                            .containsExactly(
                                    new WorldCommand.LoadDirectory(List.of(unlocked), List.of(new FloorId("2"))),
                                    new WorldCommand.StudioChanged(locked));
                    assertThat(delays).containsExactly(Duration.ofSeconds(1));
                }
            } finally {
                ready.cancel(true);
            }
        }
    }
}
