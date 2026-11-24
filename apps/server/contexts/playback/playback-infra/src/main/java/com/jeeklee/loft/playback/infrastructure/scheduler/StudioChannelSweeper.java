package com.jeeklee.loft.playback.infrastructure.scheduler;

import com.jeeklee.loft.playback.application.service.StudioChannelReconciler;
import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Runs {@link StudioChannelReconciler#reconcile()} every {@code loft.playback.studio-reconcile-interval} (default 10
 * minutes) on its own thread (TD-024): leftover queues of revoked or returned studios whose after-commit clear failed.
 */
@Component
class StudioChannelSweeper implements InitializingBean, DisposableBean {

    private static final System.Logger LOG = System.getLogger(StudioChannelSweeper.class.getName());

    private final StudioChannelReconciler reconciler;
    private final Duration interval;
    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(
            Thread.ofVirtual().name("playback-studio-reconcile").factory());

    private @Nullable ScheduledFuture<?> schedule;

    StudioChannelSweeper(
            StudioChannelReconciler reconciler,
            @Value("${loft.playback.studio-reconcile-interval:10m}") Duration interval) {
        this.reconciler = reconciler;
        this.interval = interval;
    }

    @Override
    public void afterPropertiesSet() {
        schedule = executor.scheduleWithFixedDelay(
                this::sweep, interval.toMillis(), interval.toMillis(), TimeUnit.MILLISECONDS);
    }

    void sweep() {
        try {
            reconciler.reconcile();
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.ERROR, "Could not reconcile studio queues", e);
        }
    }

    @Override
    public void destroy() {
        if (schedule != null) {
            schedule.cancel(false);
        }
        executor.shutdownNow();
    }
}
