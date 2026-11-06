package com.jeeklee.loft.upload.infrastructure.cleanup;

import com.jeeklee.loft.upload.application.service.ImageObjects;
import com.jeeklee.loft.upload.application.service.UploadService;
import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Retries removals the object store refused (deleted uploads, replaced covers): runs {@link
 * UploadService#removeQueuedObjects()} every {@code loft.upload.removal-sweep-interval} (default 10 minutes) on its own
 * thread. Reconciles abandoned image write intents first; queued objects are deleted only after their owning transaction commits.
 */
@Slf4j
@Component
class ObjectRemovalSweeper implements InitializingBean, DisposableBean {

    private final UploadService uploads;
    private final ImageObjects images;
    private final Duration interval;
    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(
            Thread.ofVirtual().name("upload-removal-sweep").factory());

    private @Nullable ScheduledFuture<?> schedule;

    ObjectRemovalSweeper(
            UploadService uploads,
            ImageObjects images,
            @Value("${loft.upload.removal-sweep-interval:10m}") Duration interval) {
        this.uploads = uploads;
        this.images = images;
        this.interval = interval;
    }

    @Override
    public void afterPropertiesSet() {
        schedule = executor.scheduleWithFixedDelay(
                this::sweep, interval.toMillis(), interval.toMillis(), TimeUnit.MILLISECONDS);
    }

    void sweep() {
        try {
            images.reconcile();
            int removed = uploads.removeQueuedObjects();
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
        executor.shutdownNow();
    }
}
