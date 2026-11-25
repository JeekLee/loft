package com.jeeklee.loft.shared.setting.storage.scheduler;

import com.jeeklee.loft.shared.setting.storage.ImageObjects;
import com.jeeklee.loft.shared.setting.storage.ObjectRemovals;
import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Retries removals the object store refused (deleted uploads, replaced covers): runs {@link
 * ObjectRemovals#removeQueuedObjects()} every {@code loft.upload.removal-sweep-interval} (default 10 minutes) on its own
 * thread. Reconciles abandoned image write intents first; queued objects are deleted only after their owning transaction commits.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class ObjectRemovalSweeper implements InitializingBean, DisposableBean {

    private final ObjectRemovals objectRemovals;
    private final ImageObjects imageObjects;

    @Value("${loft.upload.removal-sweep-interval:10m}")
    private final Duration interval;

    private final ScheduledExecutorService scheduledExecutorService = Executors.newSingleThreadScheduledExecutor(
            Thread.ofVirtual().name("upload-removal-sweep").factory());

    private @Nullable ScheduledFuture<?> schedule;

    @Override
    public void afterPropertiesSet() {
        schedule = scheduledExecutorService.scheduleWithFixedDelay(
                this::sweep, interval.toMillis(), interval.toMillis(), TimeUnit.MILLISECONDS);
    }

    void sweep() {
        try {
            imageObjects.reconcile();
            int removed = objectRemovals.removeQueuedObjects();
            if (removed > 0) {
                log.info("Removed {} queued upload object(s)", removed);
            }
        } catch (RuntimeException e) {
            log.error("Could not sweep queued upload objects", e);
        }
    }

    @Override
    public void destroy() {
        if (schedule != null) {
            schedule.cancel(false);
        }
        scheduledExecutorService.shutdownNow();
    }
}
