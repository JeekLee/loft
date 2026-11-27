package com.jeeklee.loft.shared.support.event;

import java.time.Instant;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationListener;
import org.springframework.context.event.ContextRefreshedEvent;
import org.springframework.stereotype.Component;

@Component
@lombok.RequiredArgsConstructor
public final class EventDispatcher implements ApplicationListener<ContextRefreshedEvent>, DisposableBean {
    private final EventStore eventStore;
    private final EventProperties eventProperties;

    @Value("${loft.events.dispatcher-enabled:true}")
    private final boolean enabled;

    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().name("integration-outbox-", 0).factory());
    private final AtomicBoolean started = new AtomicBoolean();
    private final AtomicBoolean wakeQueued = new AtomicBoolean();
    private volatile @Nullable Instant lastSuccess;
    private volatile boolean databaseError;
    private final java.util.concurrent.atomic.AtomicInteger active = new java.util.concurrent.atomic.AtomicInteger();
    private final java.util.concurrent.ExecutorService workers = Executors.newCachedThreadPool(
            Thread.ofPlatform().name("integration-delivery-", 0).factory());

    @Override
    public void onApplicationEvent(ContextRefreshedEvent event) {
        if (!enabled || !started.compareAndSet(false, true)) return;
        eventStore.registerConsumers();
        var unusedPoll = executor.scheduleWithFixedDelay(
                this::poll, 0, eventProperties.pollInterval().toMillis(), TimeUnit.MILLISECONDS);
        var unusedCleanup = executor.scheduleWithFixedDelay(this::cleanup, 1, 60, TimeUnit.MINUTES);
    }

    public void wakeup() {
        if (!started.get() || executor.isShutdown() || !wakeQueued.compareAndSet(false, true)) return;
        try {
            executor.execute(() -> {
                wakeQueued.set(false);
                poll();
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            wakeQueued.set(false);
        }
    }

    private void poll() {
        try {
            int available = eventProperties.workers() - active.get();
            if (available > 0)
                for (var claim : eventStore.claim(Math.min(available, eventProperties.batchSize()))) {
                    active.incrementAndGet();
                    workers.execute(() -> {
                        try {
                            eventStore.deliver(claim);
                        } finally {
                            active.decrementAndGet();
                            wakeup();
                        }
                    });
                }
            lastSuccess = Instant.now();
            databaseError = false;
        } catch (RuntimeException failure) {
            databaseError = true;
            org.slf4j.LoggerFactory.getLogger(EventDispatcher.class)
                    .warn("Integration poll error={}", failure.getClass().getSimpleName());
        }
    }

    private void cleanup() {
        try {
            eventStore.cleanup();
        } catch (RuntimeException failure) {
            databaseError = true;
        }
    }

    public @Nullable Instant lastSuccess() {
        return lastSuccess;
    }

    boolean enabled() {
        return enabled;
    }

    public boolean databaseError() {
        return databaseError;
    }

    @Override
    public void destroy() {
        executor.shutdownNow();
        workers.shutdownNow();
    }
}
