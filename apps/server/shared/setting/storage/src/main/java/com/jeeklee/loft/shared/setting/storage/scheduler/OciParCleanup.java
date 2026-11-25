package com.jeeklee.loft.shared.setting.storage.scheduler;

import com.jeeklee.loft.shared.setting.storage.oci.OciObjectStore;
import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import lombok.RequiredArgsConstructor;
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
@RequiredArgsConstructor
public class OciParCleanup implements InitializingBean, DisposableBean {

    private final OciObjectStore ociObjectStore;
    private final BooleanSupplier booleanSupplier;
    private final Duration firstDelay;
    private final Duration interval;
    private final ScheduledExecutorService scheduledExecutorService = Executors.newSingleThreadScheduledExecutor(
            Thread.ofVirtual().name("oci-par-cleanup").factory());

    private @Nullable ScheduledFuture<?> schedule;

    @Override
    public void afterPropertiesSet() {
        schedule = scheduledExecutorService.scheduleWithFixedDelay(
                this::run, firstDelay.toMillis(), interval.toMillis(), TimeUnit.MILLISECONDS);
    }

    public void run() {
        if (!booleanSupplier.getAsBoolean()) {
            log.debug("OCI store not used yet; skipping the read PAR cleanup");
            return;
        }
        try {
            int deleted = ociObjectStore.deleteExpiredPars();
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
        scheduledExecutorService.shutdownNow();
    }
}
