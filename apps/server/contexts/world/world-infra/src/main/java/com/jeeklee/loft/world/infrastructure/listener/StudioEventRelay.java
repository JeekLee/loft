package com.jeeklee.loft.world.infrastructure.listener;

import com.jeeklee.loft.studio.application.event.FloorAdded;
import com.jeeklee.loft.studio.application.event.StudioAllocated;
import com.jeeklee.loft.studio.application.event.StudioDoorChanged;
import com.jeeklee.loft.studio.application.event.StudioLockChanged;
import com.jeeklee.loft.studio.application.event.StudioRenamed;
import com.jeeklee.loft.studio.application.event.StudioReturned;
import com.jeeklee.loft.studio.application.event.StudioRevoked;
import com.jeeklee.loft.world.application.port.StudioDirectory;
import com.jeeklee.loft.world.application.port.StudioFeed;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.DisposableBean;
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
 * do not go stale and go through as they are.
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
@RequiredArgsConstructor
public class StudioEventRelay implements org.springframework.beans.factory.InitializingBean, DisposableBean {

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
    public interface Sync {
        void execute(Runnable task);

        void schedule(Duration delay, Runnable task);
    }

    private final StudioDirectory studioDirectory;
    private final StudioFeed studioFeed;
    private final RelayThreads relayThreads;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onAllocated(StudioAllocated event) {
        refresh(event.studioIdValue());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onAnnouncementsChanged(com.jeeklee.loft.studio.application.event.StudioAnnouncementsChanged event) {
        refresh(event.studioIdValue());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onDesignChanged(com.jeeklee.loft.studio.application.event.StudioDesignChanged event) {
        refresh(event.studioIdValue());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onDoorChanged(StudioDoorChanged event) {
        refresh(event.studioIdValue());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onRenamed(StudioRenamed event) {
        refresh(event.studioIdValue());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onLockChanged(StudioLockChanged event) {
        refresh(event.studioIdValue());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onRevoked(StudioRevoked event) {
        run("revoked", () -> studioFeed.closed(event.studioIdValue()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onReturned(StudioReturned event) {
        run("returned", () -> studioFeed.closed(event.studioIdValue()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onFloorAdded(FloorAdded event) {
        run("floor added", () -> studioFeed.floorAdded(new FloorId(String.valueOf(event.floorValue()))));
    }

    /**
     * The relay queue position is the bootstrap watermark. The full read and every delta/reconcile run on
     * this same thread: a read started before the watermark cannot overwrite the bootstrap afterwards.
     * Waiting happens on the lifecycle thread, never on the actor. Full-load failure prevents readiness;
     * failed deltas retain the base's asynchronous retries and can complete after readiness.
     */
    public void bootstrap() {
        var ready = new java.util.concurrent.CompletableFuture<Void>();
        relayThreads.sync().execute(() -> {
            try {
                StudioDirectory.Loaded loaded = studioDirectory.load();
                studioFeed.reload(loaded);
                LOG.log(
                        System.Logger.Level.INFO,
                        "Studio directory loaded: floors "
                                + loaded.floors().stream().map(FloorId::value).toList()
                                + ", " + loaded.studios().size() + " studio(s)");
                // Initial delta attempts precede this barrier; their delayed retries follow the base policy.
                relayThreads.sync().execute(() -> ready.complete(null));
            } catch (RuntimeException failure) {
                ready.completeExceptionally(failure);
            }
        });
        ready.join();
    }

    /** Queues a re-read of the whole directory behind the changes already queued (the periodic reconcile). */
    void reconcile() {
        run("reconcile", this::reconcileNow);
    }

    private void reconcileNow() {
        try {
            studioFeed.reload(studioDirectory.load());
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "Studio reconcile failed; the next one retries", e);
        }
    }

    private void refresh(String id) {
        sync(() -> reread(id, 0));
    }

    /** Re-reads the studio and tells it as it is now; a failed read is retried (M1), then left to the reconcile. */
    private void reread(String id, int attempt) {
        try {
            studioDirectory.find(id).ifPresentOrElse(studioFeed::changed, () -> studioFeed.closed(id));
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
            relayThreads.sync().execute(task);
        } catch (RejectedExecutionException e) {
            LOG.log(System.Logger.Level.DEBUG, "Studio sync stopped; dropped a task");
        }
    }

    private void schedule(Duration delay, Runnable task) {
        try {
            relayThreads.sync().schedule(delay, task);
        } catch (RejectedExecutionException e) {
            LOG.log(System.Logger.Level.DEBUG, "Studio sync stopped; dropped a retry");
        }
    }

    @Override
    public void destroy() {
        if (relayThreads.owner() != null) {
            relayThreads.owner().shutdownNow();
        }
    }

    public record RelayThreads(Sync sync, @Nullable ScheduledExecutorService owner) {}

    @Override
    public void afterPropertiesSet() {
        if (relayThreads.owner() != null) {
            long every = RECONCILE_EVERY.toMillis();
            ScheduledFuture<?> unused = relayThreads
                    .owner()
                    .scheduleWithFixedDelay(this::reconcileNow, every, every, TimeUnit.MILLISECONDS);
        }
    }
}
