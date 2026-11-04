package com.jeeklee.loft.world.infrastructure.studio;

import com.jeeklee.loft.studio.application.event.FloorAdded;
import com.jeeklee.loft.studio.application.event.StudioAllocated;
import com.jeeklee.loft.studio.application.event.StudioApplicationApproved;
import com.jeeklee.loft.studio.application.event.StudioApplicationRejected;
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
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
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
 * <p>A failing task (database down) is logged and skipped; the next change of that studio repairs it.
 */
@Component
public class StudioEventRelay implements DisposableBean {

    private static final System.Logger LOG = System.getLogger(StudioEventRelay.class.getName());

    private final StudioDirectory directory;
    private final StudioFeed feed;
    private final Executor sync;
    private final @Nullable ExecutorService ownSync;

    @Autowired
    public StudioEventRelay(StudioDirectory directory, StudioFeed feed) {
        this(directory, feed, Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "world-studio-sync");
            thread.setDaemon(true);
            return thread;
        }));
    }

    /** With the executor the tasks run on, in submission order (tests run them by hand). */
    StudioEventRelay(StudioDirectory directory, StudioFeed feed, Executor sync) {
        this.directory = directory;
        this.feed = feed;
        this.sync = sync;
        this.ownSync = sync instanceof ExecutorService service ? service : null;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onAllocated(StudioAllocated event) {
        refresh(event.studioId());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onRenamed(StudioRenamed event) {
        refresh(event.studioId());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onLockChanged(StudioLockChanged event) {
        refresh(event.studioId());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onRevoked(StudioRevoked event) {
        // M5: clear the studio's play queue here as well (revoke).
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

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onReturned(StudioReturned event) {
        // M5: clear the studio's play queue here as well (return).
        run("returned", () -> feed.closed(event.studioId().value()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onFloorAdded(FloorAdded event) {
        run(
                "floor added",
                () -> feed.floorAdded(new FloorId(String.valueOf(event.floor().value()))));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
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

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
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

    private void refresh(StudioId studioId) {
        String id = studioId.value();
        run("changed", () -> directory.find(id).ifPresentOrElse(feed::changed, () -> feed.closed(id)));
    }

    private void notice(MemberId member, StudioNotice notice) {
        run("notice", () -> feed.notice(new ParticipantId(member.value()), notice));
    }

    private void run(String what, Runnable task) {
        try {
            sync.execute(() -> {
                try {
                    task.run();
                } catch (RuntimeException e) {
                    LOG.log(
                            System.Logger.Level.WARNING,
                            "Studio sync failed (" + what + "); the next change of that studio repairs it",
                            e);
                }
            });
        } catch (RejectedExecutionException e) {
            LOG.log(System.Logger.Level.DEBUG, "Studio sync stopped; dropped " + what);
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
