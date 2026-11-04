package com.jeeklee.loft.upload.infrastructure.storage;

import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.InitializingBean;

/**
 * Daily removal of expired read PARs ({@link OciObjectStore#deleteExpiredPars()}). The first run is {@code
 * firstDelay} after start (10 min), not a day: the server is redeployed more often than daily, and a run that only came
 * a day after each start would never happen. Expired PARs read nothing; this only keeps the bucket's PAR list short.
 */
@Slf4j
class OciParCleanup implements InitializingBean, DisposableBean {

    private final OciObjectStore store;
    private final Duration firstDelay;
    private final Duration interval;
    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(
            Thread.ofVirtual().name("oci-par-cleanup").factory());

    private @Nullable ScheduledFuture<?> schedule;

    OciParCleanup(OciObjectStore store, Duration firstDelay, Duration interval) {
        this.store = store;
        this.firstDelay = firstDelay;
        this.interval = interval;
    }

    @Override
    public void afterPropertiesSet() {
        schedule = executor.scheduleWithFixedDelay(
                this::run, firstDelay.toMillis(), interval.toMillis(), TimeUnit.MILLISECONDS);
    }

    void run() {
        try {
            int deleted = store.deleteExpiredPars();
            log.info("Deleted {} expired read PAR(s)", deleted);
        } catch (RuntimeException e) {
            log.error("Could not clean up expired read PARs", e);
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
