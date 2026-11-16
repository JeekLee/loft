package com.jeeklee.loft.playback.infrastructure.world;

import com.jeeklee.loft.playback.application.event.PerformEnded;
import com.jeeklee.loft.playback.application.event.PerformStarted;
import com.jeeklee.loft.playback.domain.model.ItemId;
import com.jeeklee.loft.playback.domain.model.MemberId;
import java.time.Clock;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * Publishes {@link PerformStarted}/{@link PerformEnded} off the channel lock (M22 R16). {@code PlaybackEngine} calls
 * {@link WorldPerformStages} under its channel lock, so this only reads the clock and enqueues; one dedicated platform
 * thread publishes in call order (a start always precedes the end of the same item). Listeners run on that thread: a
 * slow one delays later alerts, never playback, and an exception is logged and dropped.
 */
@Component
class PerformEventPublisher implements DisposableBean {
    static final String THREAD_NAME = "playback-perform-events";
    private static final System.Logger LOG = System.getLogger(PerformEventPublisher.class.getName());

    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, THREAD_NAME);
        thread.setDaemon(true);
        return thread;
    });

    PerformEventPublisher(ApplicationEventPublisher events, Clock clock) {
        this.events = events;
        this.clock = clock;
    }

    void started(String studioId, ItemId item, MemberId performer) {
        submit(new PerformStarted(studioId, item, performer, clock.instant()));
    }

    void ended(String studioId, ItemId item) {
        submit(new PerformEnded(studioId, item, clock.instant()));
    }

    private void submit(Object event) {
        try {
            executor.execute(() -> {
                try {
                    events.publishEvent(event);
                } catch (RuntimeException e) {
                    LOG.log(System.Logger.Level.WARNING, "A perform event listener failed", e);
                }
            });
        } catch (RejectedExecutionException e) {
            LOG.log(System.Logger.Level.DEBUG, "Perform event dropped during shutdown");
        }
    }

    /** Waits until everything enqueued so far has been published (tests). */
    void drain() throws InterruptedException, ExecutionException {
        executor.submit(() -> {}).get();
    }

    boolean awaitTermination(long timeout, TimeUnit unit) throws InterruptedException {
        return executor.awaitTermination(timeout, unit);
    }

    /** Publishes what is already queued (bounded), then drops later calls. */
    void close() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) executor.shutdownNow();
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void destroy() {
        close();
    }
}
