package com.jeeklee.loft.world.infrastructure.studio;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.studio.application.event.FloorAdded;
import com.jeeklee.loft.studio.application.event.StudioAllocated;
import com.jeeklee.loft.studio.application.event.StudioApplicationApproved;
import com.jeeklee.loft.studio.application.event.StudioApplicationRejected;
import com.jeeklee.loft.studio.application.event.StudioLockChanged;
import com.jeeklee.loft.studio.application.event.StudioRenamed;
import com.jeeklee.loft.studio.application.event.StudioReturned;
import com.jeeklee.loft.studio.application.event.StudioRevoked;
import com.jeeklee.loft.studio.domain.model.ApplicationId;
import com.jeeklee.loft.studio.domain.model.FloorNumber;
import com.jeeklee.loft.studio.domain.model.FloorSlot;
import com.jeeklee.loft.studio.domain.model.MemberId;
import com.jeeklee.loft.studio.domain.model.NoticeId;
import com.jeeklee.loft.studio.domain.model.Reason;
import com.jeeklee.loft.studio.domain.model.StudioId;
import com.jeeklee.loft.studio.domain.model.StudioName;
import com.jeeklee.loft.world.application.port.StudioDirectory;
import com.jeeklee.loft.world.application.port.StudioFeed;
import com.jeeklee.loft.world.application.port.StudioNotice;
import com.jeeklee.loft.world.domain.model.FloorId;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import com.jeeklee.loft.world.domain.model.StudioEntry;
import com.jeeklee.loft.world.domain.model.StudioInfo;
import com.jeeklee.loft.world.domain.model.StudioKind;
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
        public void notice(ParticipantId participant, StudioNotice notice) {
            fed.add("notice " + participant.value() + " " + notice);
        }

        @Override
        public void reload(StudioDirectory.Loaded loaded) {
            fed.add("reload " + loaded.studios().size() + " studio(s), floors "
                    + loaded.floors().stream().map(FloorId::value).toList());
        }
    };

    private final StudioEventRelay relay = new StudioEventRelay(directory, feed, queue);

    @Test
    void anAnnouncementChangeUsesTheQueuedDirectoryReread() {
        relay.onAnnouncementsChanged(
                new com.jeeklee.loft.studio.application.event.StudioAnnouncementsChanged(new StudioId(STUDIO)));
        assertThat(fed).isEmpty();
        active.put(STUDIO, entry("공지방", false, 0));
        runQueued();
        assertThat(fed).containsExactly("changed 공지방 locked=false v0");
    }

    @Test
    void aDesignChangeUsesTheSameQueuedDirectoryPush() {
        relay.onDesignChanged(new com.jeeklee.loft.studio.application.event.StudioDesignChanged(new StudioId(STUDIO)));
        assertThat(fed).isEmpty();
        active.put(STUDIO, entry("디자인방", false, 0));
        runQueued();
        assertThat(fed).containsExactly("changed 디자인방 locked=false v0");
    }

    @Test
    void anAllocationRenameOrLockChangeTellsTheStudioAsItIsWhenTheTaskRuns() {
        relay.onAllocated(new StudioAllocated(
                new StudioId(STUDIO), new MemberId(OWNER), FloorSlot.of(2, 1), StudioName.of("첫 이름")));
        relay.onRenamed(new StudioRenamed(
                new StudioId(STUDIO), FloorSlot.of(2, 1), StudioName.of("첫 이름"), StudioName.of("새 이름")));
        relay.onLockChanged(new StudioLockChanged(new StudioId(STUDIO), true, 1));
        assertThat(fed).isEmpty(); // nothing on the committing thread

        active.put(STUDIO, entry("새 이름", true, 1)); // the newest committed state
        runQueued();

        assertThat(fed)
                .containsExactly(
                        "changed 새 이름 locked=true v1", "changed 새 이름 locked=true v1", "changed 새 이름 locked=true v1");
    }

    @Test
    void aChangeOfAStudioThatHasEndedMeanwhileClosesIt() {
        relay.onRenamed(new StudioRenamed(
                new StudioId(STUDIO), FloorSlot.of(2, 1), StudioName.of("첫 이름"), StudioName.of("새 이름")));
        runQueued(); // revoked before the task ran: no longer active

        assertThat(fed).containsExactly("closed " + STUDIO);
    }

    @Test
    void aRevokeClosesTheStudioAndNotifiesTheFormerOwner() {
        relay.onRevoked(new StudioRevoked(
                new StudioId(STUDIO),
                new MemberId(OWNER),
                FloorSlot.of(3, 4),
                StudioName.of("루나의 방"),
                Reason.of("규칙 위반"),
                new NoticeId("0190a3b2-0000-7000-8000-0000000000c1")));
        runQueued();

        assertThat(fed)
                .containsExactly(
                        "closed " + STUDIO,
                        "notice " + OWNER + " "
                                + new StudioNotice(
                                        "0190a3b2-0000-7000-8000-0000000000c1",
                                        StudioNotice.Kind.REVOKED,
                                        "루나의 방",
                                        "규칙 위반",
                                        3,
                                        4));
    }

    @Test
    void aReturnClosesTheStudio() {
        relay.onReturned(new StudioReturned(
                new StudioId(STUDIO), new MemberId(OWNER), FloorSlot.of(2, 1), StudioName.of("루나의 방")));
        runQueued();

        assertThat(fed).containsExactly("closed " + STUDIO);
    }

    @Test
    void aNewFloorIsAdded() {
        relay.onFloorAdded(new FloorAdded(new FloorNumber(3)));
        runQueued();

        assertThat(fed).containsExactly("floor 3");
    }

    @Test
    void approvalsAndRejectionsNotifyTheApplicant() {
        relay.onApproved(new StudioApplicationApproved(
                new ApplicationId("0190a3b2-0000-7000-8000-0000000000b1"),
                new MemberId(OWNER),
                new StudioId(STUDIO),
                FloorSlot.of(3, 1),
                StudioName.of("루나의 방"),
                new NoticeId("0190a3b2-0000-7000-8000-0000000000c2")));
        relay.onRejected(new StudioApplicationRejected(
                new ApplicationId("0190a3b2-0000-7000-8000-0000000000b2"),
                new MemberId(OWNER),
                StudioName.of("다른 방"),
                Reason.of("이름이 부적절해요"),
                new NoticeId("0190a3b2-0000-7000-8000-0000000000c3")));
        runQueued();

        assertThat(fed)
                .containsExactly(
                        "notice " + OWNER + " "
                                + new StudioNotice(
                                        "0190a3b2-0000-7000-8000-0000000000c2",
                                        StudioNotice.Kind.APPROVED,
                                        "루나의 방",
                                        null,
                                        3,
                                        1),
                        "notice " + OWNER + " "
                                + new StudioNotice(
                                        "0190a3b2-0000-7000-8000-0000000000c3",
                                        StudioNotice.Kind.REJECTED,
                                        "다른 방",
                                        "이름이 부적절해요",
                                        0,
                                        0));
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
                queue);
        failing.onAllocated(new StudioAllocated(
                new StudioId(STUDIO), new MemberId(OWNER), FloorSlot.of(2, 1), StudioName.of("첫 이름")));
        failing.onFloorAdded(new FloorAdded(new FloorNumber(3)));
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
                queue);
        active.put(STUDIO, entry("루나의 방", true, 1));
        flaky.onLockChanged(new StudioLockChanged(new StudioId(STUDIO), true, 1));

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
                queue);
        down.onLockChanged(new StudioLockChanged(new StudioId(STUDIO), true, 1));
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
        for (Method method : StudioEventRelay.class.getMethods()) {
            TransactionalEventListener listener = method.getAnnotation(TransactionalEventListener.class);
            if (listener != null) {
                listeners.add(method);
                assertThat(listener.fallbackExecution()).as(method.getName()).isTrue();
            }
        }
        assertThat(listeners).hasSize(11);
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
