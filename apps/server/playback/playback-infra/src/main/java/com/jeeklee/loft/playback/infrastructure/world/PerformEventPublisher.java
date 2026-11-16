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
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

/**
 * Publishes {@link PerformStarted}/{@link PerformEnded} off the channel lock (M22 R16). {@code PlaybackEngine} calls
 * {@link WorldPerformStages} under its channel lock, so this only reads the clock and enqueues; one dedicated platform
 * thread publishes in call order (a start always precedes the end of the same item). Listeners run on that thread: a
 * slow one delays later alerts, never playback, and an exception is logged and dropped.
 *
 * <p>Shutdown: {@link #stop()} runs in lifecycle phase {@link #PHASE}, after the web server stops and before the world
 * runtime and the context's beans (DataSource, listeners) are torn down, and publishes what is already queued (at most
 * 5 s); calls after that are dropped. Whatever is lost there is ended by the notification boot sweep.
 */
@Component
class PerformEventPublisher implements SmartLifecycle, DisposableBean {
    /** Stops after the web server ({@code DEFAULT_PHASE - 2048}), before the world feed/runtime (-4000/-4096). */
    static final int PHASE = SmartLifecycle.DEFAULT_PHASE - 3000;

    static final String THREAD_NAME = "playback-perform-events";
    private static final System.Logger LOG = System.getLogger(PerformEventPublisher.class.getName());

    private final ApplicationEventPublisher events;
    private final Clock clock;
    private volatile boolean running;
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
    public void start() {
        running = true;
    }

    @Override
    public void stop() {
        close();
        running = false;
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public int getPhase() {
        return PHASE;
    }

    /** Idempotent backstop when the context never started (tests). */
    @Override
    public void destroy() {
        close();
    }
}
