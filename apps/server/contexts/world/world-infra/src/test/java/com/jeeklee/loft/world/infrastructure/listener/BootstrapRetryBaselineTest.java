package com.jeeklee.loft.world.infrastructure.listener;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.studio.application.event.StudioLockChanged;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import com.jeeklee.loft.world.application.port.StudioDirectory;
import com.jeeklee.loft.world.application.port.StudioFeed;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.studio.StudioEntry;
import com.jeeklee.loft.world.domain.model.studio.StudioInfo;
import com.jeeklee.loft.world.domain.model.studio.StudioKind;
import com.jeeklee.loft.world.infrastructure.lifecycle.WorldDirectoryBootstrap;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

class BootstrapRetryBaselineTest {
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void failedDeltaReadinessGapIsPreExisting(boolean base) {
        String id = "0190a3b2-0000-7000-8000-0000000000aa";
        var pending = new ArrayDeque<Runnable>();
        var retries = new ArrayList<Runnable>();
        StudioEventRelay.Sync sync = new StudioEventRelay.Sync() {
            private boolean draining;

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

            public void schedule(Duration delay, Runnable task) {
                retries.add(task);
            }
        };
        var directory = mock(StudioDirectory.class);
        var feed = mock(StudioFeed.class, CALLS_REAL_METHODS);
        var relay = new AtomicReference<StudioEventRelay>();
        var unlocked = new StudioEntry(
                new StudioInfo(
                        id,
                        "old",
                        new ParticipantId("0190a3b2-0000-7000-8000-0000000000bb"),
                        false,
                        new FloorId("2"),
                        1,
                        StudioKind.ALLOCATED),
                0);
        var snapshot = new StudioDirectory.Loaded(List.of(unlocked), List.of(new FloorId("2")));
        when(directory.load()).thenAnswer(invocation -> {
            relay.get().onLockChanged(new StudioLockChanged(new StudioId(id), true, 1));
            return snapshot;
        });
        when(directory.find(id)).thenThrow(new IllegalStateException("transient database failure"));
        relay.set(new StudioEventRelay(directory, feed, new StudioEventRelay.RelayThreads(sync, null)));
        if (base) {
            // Exact c7994b80 StudioWorldFeed.start sequence: load, reload, running=true; no relay/retry barrier.
            feed.reload(directory.load());
        } else {
            var bootstrap = new WorldDirectoryBootstrap(directory, feed);
            bootstrap.start();
            assertThat(bootstrap.isRunning()).isTrue();
        }
        verify(feed).reload(snapshot);
        verify(feed, never()).changed(any());
        assertThat(retries).hasSize(1);
    }
}
