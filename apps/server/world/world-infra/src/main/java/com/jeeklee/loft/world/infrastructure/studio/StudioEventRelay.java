package com.jeeklee.loft.world.infrastructure.studio;

import com.jeeklee.loft.studio.application.event.FloorAdded;
import com.jeeklee.loft.studio.application.event.StudioAllocated;
import com.jeeklee.loft.studio.application.event.StudioApplicationApproved;
import com.jeeklee.loft.studio.application.event.StudioApplicationRejected;
import com.jeeklee.loft.studio.application.event.StudioDoorChanged;
import com.jeeklee.loft.studio.application.event.StudioLockChanged;
import com.jeeklee.loft.studio.application.event.StudioRenamed;
import com.jeeklee.loft.studio.application.event.StudioReturned;
import com.jeeklee.loft.studio.application.event.StudioRevoked;
import com.jeeklee.loft.studio.domain.model.FloorSlot;
import com.jeeklee.loft.studio.domain.model.MemberId;
import com.jeeklee.loft.studio.domain.model.StudioId;
import com.jeeklee.loft.world.application.port.StudioDirectory;
import com.jeeklee.loft.world.application.port.StudioFeed;
import com.jeeklee.loft.world.application.port.StudioNotice;
import com.jeeklee.loft.world.domain.model.FloorId;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * The studio BC's committed events → the world's {@link StudioFeed} (M4 S5, ADR-0003: AFTER_COMMIT, no outbox).
 *
 * <p><b>One at a time, newest state last.</b> Listeners only enqueue onto one {@code world-studio-sync} thread. A
 * change (allocation, rename, lock) is not told from the event's payload: when its turn comes, the studio is re-read
 * from the directory and told as it is then ({@code changed}), or {@code closed} if it has ended. The tasks run one
 * after another, and each read sees at least every commit whose event was queued before it, so two changes committed
 * close together (lock, then unlock) can never leave the older state in the world. Ends and new floors are facts that
 * do not go stale and go through as they are. Notices go to the applicant or former owner.
 *
 * <p><b>Failures (final review M1).</b> A failed re-read (pool exhausted, database blip) must not leave a lock
 * unapplied, so it is retried on the same thread after {@link #RETRY_DELAYS} (each retry re-reads, so it still tells
 * the newest state). After the last attempt the periodic {@linkplain #reconcile() reconcile} repairs it: every {@link
 * #RECONCILE_EVERY} the whole directory is re-read on the same thread and told as a {@link StudioFeed#reload} (the
 * world leaves unchanged studios alone). Other tasks only enqueue in memory and are not retried.
 *
 * <p>Every listener also runs for an event published outside a transaction ({@code fallbackExecution}, S5 M6): the
 * relay re-reads, so running it at once is safe, and such an event would otherwise be dropped silently.
 */
@Component
public class StudioEventRelay implements DisposableBean {

    private static final System.Logger LOG = System.getLogger(StudioEventRelay.class.getName());

    /** Delays before the retries of a failed re-read (five retries, about half a minute in all). */
    static final List<Duration> RETRY_DELAYS = List.of(
            Duration.ofSeconds(1),
            Duration.ofSeconds(2),
            Duration.ofSeconds(4),
            Duration.ofSeconds(8),
            Duration.ofSeconds(16));

    /** How often the whole directory is re-read and reloaded into the world. */
    static final Duration RECONCILE_EVERY = Duration.ofMinutes(5);

    /** The one thread tasks run on: {@code execute} in submission order, {@code schedule} after a delay. */
    interface Sync {
        void execute(Runnable task);

        void schedule(Duration delay, Runnable task);
    }

    private final StudioDirectory directory;
    private final StudioFeed feed;
    private final Sync sync;
    private final @Nullable ScheduledExecutorService ownSync;

    @Autowired
    public StudioEventRelay(StudioDirectory directory, StudioFeed feed) {
        this(directory, feed, Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "world-studio-sync");
            thread.setDaemon(true);
            return thread;
        }));
    }

    private StudioEventRelay(StudioDirectory directory, StudioFeed feed, ScheduledExecutorService executor) {
        this(directory, feed, executor, new Sync() {
            @Override
            public void execute(Runnable task) {
                executor.execute(task);
            }

            @Override
            public void schedule(Duration delay, Runnable task) {
                // Failures are handled inside the task (logged); nothing waits on the future.
                ScheduledFuture<?> unused = executor.schedule(task, delay.toMillis(), TimeUnit.MILLISECONDS);
            }
        });
        long every = RECONCILE_EVERY.toMillis();
        // reconcileNow never throws (a throw would cancel the schedule); runs until destroy() shuts the thread down.
        ScheduledFuture<?> unused =
                executor.scheduleWithFixedDelay(this::reconcileNow, every, every, TimeUnit.MILLISECONDS);
    }

    /** With the thread the tasks run on (tests run them by hand). */
    StudioEventRelay(StudioDirectory directory, StudioFeed feed, Sync sync) {
        this(directory, feed, null, sync);
    }

    private StudioEventRelay(
            StudioDirectory directory, StudioFeed feed, @Nullable ScheduledExecutorService ownSync, Sync sync) {
        this.directory = directory;
        this.feed = feed;
        this.sync = sync;
        this.ownSync = ownSync;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onAllocated(StudioAllocated event) {
        refresh(event.studioId());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onAnnouncementsChanged(com.jeeklee.loft.studio.application.event.StudioAnnouncementsChanged event) {
        refresh(event.studioId());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onDesignChanged(com.jeeklee.loft.studio.application.event.StudioDesignChanged event) {
        refresh(event.studioId());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onDoorChanged(StudioDoorChanged event) {
        refresh(event.studioId());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onRenamed(StudioRenamed event) {
        refresh(event.studioId());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onLockChanged(StudioLockChanged event) {
        refresh(event.studioId());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onRevoked(StudioRevoked event) {
        run("revoked", () -> feed.closed(event.studioId().value()));
        notice(
                event.ownerId(),
                new StudioNotice(
                        event.noticeId().value(),
                        StudioNotice.Kind.REVOKED,
                        event.name().value(),
                        event.reason().value(),
                        floor(event.location()),
                        slot(event.location())));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onReturned(StudioReturned event) {
        run("returned", () -> feed.closed(event.studioId().value()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onFloorAdded(FloorAdded event) {
        run(
                "floor added",
                () -> feed.floorAdded(new FloorId(String.valueOf(event.floor().value()))));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onApproved(StudioApplicationApproved event) {
        notice(
                event.applicantId(),
                new StudioNotice(
                        event.noticeId().value(),
                        StudioNotice.Kind.APPROVED,
                        event.name().value(),
                        null,
                        floor(event.location()),
                        slot(event.location())));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onRejected(StudioApplicationRejected event) {
        notice(
                event.applicantId(),
                new StudioNotice(
                        event.noticeId().value(),
                        StudioNotice.Kind.REJECTED,
                        event.name().value(),
                        event.reason().value(),
                        0,
                        0));
    }

    /** Queues a re-read of the whole directory behind the changes already queued (the periodic reconcile). */
    void reconcile() {
        run("reconcile", this::reconcileNow);
    }

    private void reconcileNow() {
        try {
            feed.reload(directory.load());
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "Studio reconcile failed; the next one retries", e);
        }
    }

    private void refresh(StudioId studioId) {
        String id = studioId.value();
        sync(() -> reread(id, 0));
    }

    /** Re-reads the studio and tells it as it is now; a failed read is retried (M1), then left to the reconcile. */
    private void reread(String id, int attempt) {
        try {
            directory.find(id).ifPresentOrElse(feed::changed, () -> feed.closed(id));
        } catch (RuntimeException e) {
            if (attempt < RETRY_DELAYS.size()) {
                Duration delay = RETRY_DELAYS.get(attempt);
                LOG.log(System.Logger.Level.WARNING, "Studio re-read failed; retrying in " + delay, e);
                schedule(delay, () -> reread(id, attempt + 1));
            } else {
                LOG.log(
                        System.Logger.Level.ERROR,
                        "Studio re-read failed " + (attempt + 1) + " times; the reconcile (every " + RECONCILE_EVERY
                                + ") repairs it",
                        e);
            }
        }
    }

    private void notice(MemberId member, StudioNotice notice) {
        run("notice", () -> feed.notice(new ParticipantId(member.value()), notice));
    }

    private void run(String what, Runnable task) {
        sync(() -> {
            try {
                task.run();
            } catch (RuntimeException e) {
                LOG.log(
                        System.Logger.Level.WARNING,
                        "Studio sync failed (" + what + "); the reconcile repairs the directory",
                        e);
            }
        });
    }

    private void sync(Runnable task) {
        try {
            sync.execute(task);
        } catch (RejectedExecutionException e) {
            LOG.log(System.Logger.Level.DEBUG, "Studio sync stopped; dropped a task");
        }
    }

    private void schedule(Duration delay, Runnable task) {
        try {
            sync.schedule(delay, task);
        } catch (RejectedExecutionException e) {
            LOG.log(System.Logger.Level.DEBUG, "Studio sync stopped; dropped a retry");
        }
    }

    private static int floor(FloorSlot location) {
        return location.floor().value();
    }

    private static int slot(FloorSlot location) {
        return location.slot().value();
    }

    @Override
    public void destroy() {
        if (ownSync != null) {
            ownSync.shutdownNow();
        }
    }
}
