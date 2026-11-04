package com.jeeklee.loft.upload.infrastructure.storage;

import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.InitializingBean;

/**
 * Daily removal of expired read PARs ({@link OciObjectStore#deleteExpiredPars()}). The first run is {@code
 * firstDelay} after start (10 min), not a day: the server is redeployed more often than daily, and a run that only came
 * a day after each start would never happen. Expired PARs read nothing; this only keeps the bucket's PAR list short.
 *
 * <p>Nothing is asked of OCI while the store has never been used in this process ({@code used} false), so a host
 * without an instance principal (the pre-merge compose check) stays quiet. A failed run is one WARN line (review P3
 * M3); the next run tries again.
 */
@Slf4j
class OciParCleanup implements InitializingBean, DisposableBean {

    private final OciObjectStore store;
    private final BooleanSupplier used;
    private final Duration firstDelay;
    private final Duration interval;
    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(
            Thread.ofVirtual().name("oci-par-cleanup").factory());

    private @Nullable ScheduledFuture<?> schedule;

    OciParCleanup(OciObjectStore store, BooleanSupplier used, Duration firstDelay, Duration interval) {
        this.store = store;
        this.used = used;
        this.firstDelay = firstDelay;
        this.interval = interval;
    }

    @Override
    public void afterPropertiesSet() {
        schedule = executor.scheduleWithFixedDelay(
                this::run, firstDelay.toMillis(), interval.toMillis(), TimeUnit.MILLISECONDS);
    }

    void run() {
        if (!used.getAsBoolean()) {
            log.debug("OCI store not used yet; skipping the read PAR cleanup");
            return;
        }
        try {
            int deleted = store.deleteExpiredPars();
            log.info("Deleted {} expired read PAR(s)", deleted);
        } catch (RuntimeException e) {
            log.warn("Could not clean up expired read PARs (next run tries again): {}", e.toString());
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
