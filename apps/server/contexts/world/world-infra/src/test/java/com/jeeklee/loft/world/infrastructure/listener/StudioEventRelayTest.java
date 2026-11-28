package com.jeeklee.loft.world.infrastructure.listener;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.world.application.port.StudioDirectory;
import com.jeeklee.loft.world.application.port.StudioFeed;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.studio.StudioEntry;
import com.jeeklee.loft.world.domain.model.studio.StudioInfo;
import com.jeeklee.loft.world.domain.model.studio.StudioKind;
import java.lang.reflect.Method;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Committed studio events → the world's studio feed (M4 S5). State changes are re-read from the directory when they
 * run, so the last one told always carries the newest committed state; ends and floors go straight through.
 */
class StudioEventRelayTest {

    private static final String OWNER = "0190a3b2-0000-7000-8000-000000000001";
    private static final String STUDIO = "0190a3b2-0000-7000-8000-0000000000aa";

    private final Map<String, StudioEntry> active = new HashMap<>();
    private final List<String> fed = new ArrayList<>();
    private final List<Runnable> queued = new ArrayList<>();
    /** Delayed tasks (retries, reconciles) with their delay; {@link #runLater} moves them onto the queue. */
    private final List<Map.Entry<Duration, Runnable>> later = new ArrayList<>();

    private final StudioEventRelay.Sync queue = new StudioEventRelay.Sync() {
        @Override
        public void execute(Runnable task) {
            queued.add(task);
        }

        @Override
        public void schedule(Duration delay, Runnable task) {
            later.add(Map.entry(delay, task));
        }
    };

    private final StudioDirectory directory = new StudioDirectory() {
        @Override
        public Loaded load() {
            return new Loaded(List.copyOf(active.values()), List.of(new FloorId("2")));
        }

        @Override
        public Optional<StudioEntry> find(String studioId) {
            return Optional.ofNullable(active.get(studioId));
        }
    };

    private final StudioFeed feed = new StudioFeed() {
        @Override
        public void changed(StudioEntry studio) {
            fed.add("changed " + studio.info().name() + " locked="
                    + studio.info().locked() + " v" + studio.lockVersion());
        }

        @Override
        public void closed(String studioId) {
            fed.add("closed " + studioId);
        }

        @Override
        public void floorAdded(FloorId floor) {
            fed.add("floor " + floor.value());
        }

        @Override
        public void reload(StudioDirectory.Loaded loaded) {
            fed.add("reload " + loaded.studios().size() + " studio(s), floors "
                    + loaded.floors().stream().map(FloorId::value).toList());
        }
    };

    private final StudioEventRelay relay =
            new StudioEventRelay(directory, feed, new StudioEventRelay.RelayThreads(queue, null));

    @Test
    void anAnnouncementChangeUsesTheQueuedDirectoryReread() {
        relay.refresh(STUDIO);
        assertThat(fed).isEmpty();
        active.put(STUDIO, entry("공지방", false, 0));
        runQueued();
        assertThat(fed).containsExactly("changed 공지방 locked=false v0");
    }

    @Test
    void aDesignChangeUsesTheSameQueuedDirectoryPush() {
        relay.refresh(STUDIO);
        assertThat(fed).isEmpty();
        active.put(STUDIO, entry("디자인방", false, 0));
        runQueued();
        assertThat(fed).containsExactly("changed 디자인방 locked=false v0");
    }

    @Test
    void anAllocationRenameOrLockChangeTellsTheStudioAsItIsWhenTheTaskRuns() {
        relay.refresh(STUDIO);
        relay.refresh(STUDIO);
        relay.refresh(STUDIO);
        assertThat(fed).isEmpty(); // nothing on the committing thread

        active.put(STUDIO, entry("새 이름", true, 1)); // the newest committed state
        runQueued();

        assertThat(fed)
                .containsExactly(
                        "changed 새 이름 locked=true v1", "changed 새 이름 locked=true v1", "changed 새 이름 locked=true v1");
    }

    @Test
    void aChangeOfAStudioThatHasEndedMeanwhileClosesIt() {
        relay.refresh(STUDIO);
        runQueued(); // revoked before the task ran: no longer active

        assertThat(fed).containsExactly("closed " + STUDIO);
    }

    @Test
    void aRevokeClosesTheStudio() {
        relay.closed(STUDIO);
        runQueued();

        assertThat(fed).containsExactly("closed " + STUDIO);
    }

    @Test
    void aReturnClosesTheStudio() {
        relay.closed(STUDIO);
        runQueued();

        assertThat(fed).containsExactly("closed " + STUDIO);
    }

    @Test
    void aNewFloorIsAdded() {
        relay.floorAdded("3");
        runQueued();

        assertThat(fed).containsExactly("floor 3");
    }

    @Test
    void aFailingTaskDoesNotStopTheOnesAfterIt() {
        StudioEventRelay failing = new StudioEventRelay(
                new StudioDirectory() {
                    @Override
                    public Loaded load() {
                        throw new IllegalStateException("database down");
                    }

                    @Override
                    public Optional<StudioEntry> find(String studioId) {
                        throw new IllegalStateException("database down");
                    }
                },
                feed,
                new StudioEventRelay.RelayThreads(queue, null));
        failing.refresh(STUDIO);
        failing.floorAdded("3");
        runQueued();

        assertThat(fed).containsExactly("floor 3");
    }

    @Test
    void aFailedReReadIsRetriedWithBackoffSoALockIsNeverLeftUnapplied() {
        AtomicInteger failures = new AtomicInteger(2);
        StudioEventRelay flaky = new StudioEventRelay(
                new StudioDirectory() {
                    @Override
                    public Loaded load() {
                        return directory.load();
                    }

                    @Override
                    public Optional<StudioEntry> find(String studioId) {
                        if (failures.getAndDecrement() > 0) {
                            throw new IllegalStateException("pool exhausted");
                        }
                        return directory.find(studioId);
                    }
                },
                feed,
                new StudioEventRelay.RelayThreads(queue, null));
        active.put(STUDIO, entry("루나의 방", true, 1));
        flaky.refresh(STUDIO);

        runQueued(); // first read fails
        assertThat(fed).isEmpty();
        assertThat(retryDelays()).containsExactly(Duration.ofSeconds(1));
        runLater(); // second read fails
        assertThat(retryDelays()).containsExactly(Duration.ofSeconds(2));
        runLater(); // third read succeeds

        assertThat(fed).containsExactly("changed 루나의 방 locked=true v1");
        assertThat(later).isEmpty();
    }

    @Test
    void retriesStopAfterTheLastAttemptAndTheReconcileRepairsTheStudio() {
        StudioEventRelay down = new StudioEventRelay(
                new StudioDirectory() {
                    @Override
                    public Loaded load() {
                        return directory.load();
                    }

                    @Override
                    public Optional<StudioEntry> find(String studioId) {
                        throw new IllegalStateException("database down");
                    }
                },
                feed,
                new StudioEventRelay.RelayThreads(queue, null));
        down.refresh(STUDIO);
        runQueued();
        List<Duration> delays = new ArrayList<>();
        while (!later.isEmpty()) {
            delays.addAll(retryDelays());
            runLater();
        }

        assertThat(delays)
                .containsExactly(
                        Duration.ofSeconds(1),
                        Duration.ofSeconds(2),
                        Duration.ofSeconds(4),
                        Duration.ofSeconds(8),
                        Duration.ofSeconds(16));
        assertThat(fed).isEmpty();
    }

    @Test
    void theWholeDirectoryIsReconciledPeriodicallyOnTheSyncThread() {
        active.put(STUDIO, entry("루나의 방", true, 1));

        relay.reconcile();
        assertThat(fed).isEmpty(); // queued behind earlier changes, never run on the caller
        runQueued();

        assertThat(fed).containsExactly("reload 1 studio(s), floors [2]");
        assertThat(StudioEventRelay.RECONCILE_EVERY).isEqualTo(Duration.ofMinutes(5));
    }

    @Test
    void everyListenerAlsoRunsWithoutATransaction() {
        // An event published outside a transaction would otherwise be dropped silently (S5 M6); the relay re-reads,
        // so running it at once is safe.
        List<Method> listeners = new ArrayList<>();
        for (Method method : com.jeeklee.loft.studio.api.event.LegacyDirectoryEvents.class.getMethods()) {
            TransactionalEventListener listener = method.getAnnotation(TransactionalEventListener.class);
            if (listener != null) {
                listeners.add(method);
                assertThat(listener.fallbackExecution()).as(method.getName()).isTrue();
            }
        }
        assertThat(listeners).hasSize(9);
    }

    private List<Duration> retryDelays() {
        return later.stream().map(Map.Entry::getKey).toList();
    }

    private void runLater() {
        List<Runnable> tasks = later.stream().map(Map.Entry::getValue).toList();
        later.clear();
        tasks.forEach(Runnable::run);
        runQueued();
    }

    private void runQueued() {
        List<Runnable> tasks = List.copyOf(queued);
        queued.clear();
        tasks.forEach(Runnable::run);
    }

    private static StudioEntry entry(String name, boolean locked, long lockVersion) {
        return new StudioEntry(
                new StudioInfo(
                        STUDIO, name, new ParticipantId(OWNER), locked, new FloorId("2"), 1, StudioKind.ALLOCATED),
                lockVersion);
    }
}
