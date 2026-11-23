package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.playback.application.event.PerformEnded;
import com.jeeklee.loft.playback.application.event.PerformStarted;
import com.jeeklee.loft.playback.domain.model.channel.ItemId;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import com.jeeklee.loft.world.application.port.StageChange;
import java.time.Clock;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

/**
 * Turns the world's stage changes into {@link PerformStarted}/{@link PerformEnded} (M22 R16, FWS; ADR-0031 "Which stage
 * the alerts follow"). The world reports a begin only when it accepted it and an end for every way it drops a stage
 * (playback's end, the performer leaving the room or being removed, a new item, a relayout without a booth), so the
 * alert follows the same stage the friends row reads. {@link #changed} runs on the world actor thread: it only
 * enqueues; one dedicated platform thread converts, reads the clock and publishes in actor order (a start always
 * precedes the end of the same item). Listeners run on that thread: a slow one delays later alerts, never the world
 * or playback, and an exception is logged and dropped.
 *
 * <p>Shutdown: {@link #stop()} runs in lifecycle phase {@link #PHASE}, after the web server stops and before the world
 * runtime and the context's beans (DataSource, listeners) are torn down, and publishes what is already queued (at most
 * 5 s); calls after that are dropped. Whatever is lost there is ended by the notification boot sweep.
 */
@Component
class PerformStageEvents implements SmartLifecycle, DisposableBean {
    /** Stops after the web server ({@code DEFAULT_PHASE - 2048}), before the world feed/runtime (-4000/-4096). */
    static final int PHASE = SmartLifecycle.DEFAULT_PHASE - 3000;

    static final String THREAD_NAME = "perform-stage-events";
    private static final System.Logger LOG = System.getLogger(PerformStageEvents.class.getName());

    private final ApplicationEventPublisher events;
    private final Clock clock;
    private volatile boolean running;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, THREAD_NAME);
        thread.setDaemon(true);
        return thread;
    });

    @Autowired
    PerformStageEvents(WorldRuntime world, ApplicationEventPublisher events, Clock clock) {
        this(events, clock);
        world.onStageChange(this::changed);
    }

    PerformStageEvents(ApplicationEventPublisher events, Clock clock) {
        this.events = events;
        this.clock = clock;
    }

    /** A stage began or ended in the world. Actor thread: enqueue only. */
    void changed(StageChange change) {
        try {
            executor.execute(() -> {
                try {
                    events.publishEvent(event(change));
                } catch (RuntimeException e) {
                    LOG.log(System.Logger.Level.WARNING, "A perform event listener failed", e);
                }
            });
        } catch (RejectedExecutionException e) {
            LOG.log(System.Logger.Level.DEBUG, "Perform event dropped during shutdown");
        }
    }

    private Object event(StageChange change) {
        ItemId item = new ItemId(change.itemId());
        return switch (change.kind()) {
            case BEGAN ->
                new PerformStarted(
                        change.studioId(), item, new MemberId(change.performer().value()), clock.instant());
            case ENDED -> new PerformEnded(change.studioId(), item, clock.instant());
        };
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
