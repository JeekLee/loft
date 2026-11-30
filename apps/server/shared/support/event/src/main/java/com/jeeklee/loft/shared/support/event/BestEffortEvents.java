package com.jeeklee.loft.shared.support.event;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.beans.factory.DisposableBean;

/** A global bound includes running, queued and per-key waiting events. No disk/restart replay. */
public final class BestEffortEvents implements DisposableBean, org.springframework.context.SmartLifecycle {
    private volatile boolean running;
    private boolean stopping;
    private final EventRegistry eventRegistry;
    private final EventMetrics eventMetrics;
    private final EventProperties eventProperties;
    private final ThreadPoolExecutor executor;
    private final Map<String, ArrayDeque<Runnable>> keys = new HashMap<>();
    private final AtomicLong dropped = new AtomicLong();
    private final AtomicLong failures = new AtomicLong();
    private int outstanding;

    public BestEffortEvents(EventRegistry eventRegistry, EventMetrics eventMetrics, EventProperties eventProperties) {
        this.eventRegistry = eventRegistry;
        this.eventMetrics = eventMetrics;
        this.eventProperties = eventProperties;
        executor = new ThreadPoolExecutor(
                eventProperties.workers(),
                eventProperties.workers(),
                0,
                TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(eventProperties.capacity()),
                Thread.ofPlatform().name("integration-best-effort-", 0).factory(),
                new ThreadPoolExecutor.AbortPolicy());
    }

    public synchronized boolean enqueue(EventEnvelope envelope, JsonNode payload) {
        return enqueue(envelope, payload, eventProperties.maxAttempts());
    }
    /** Loss-tolerant facts whose listeners must not be retried or replayed. */
    public synchronized boolean enqueueOnce(EventEnvelope envelope, JsonNode payload) {
        return enqueue(envelope, payload, 1);
    }

    private boolean enqueue(EventEnvelope envelope, JsonNode payload, int maxAttempts) {
        if (outstanding >= eventProperties.capacity() || executor.isShutdown() || stopping) {
            drop(envelope, "OVERFLOW");
            return false;
        }
        outstanding++;
        String key = envelope.orderingKey() == null ? envelope.eventId().toString() : envelope.orderingKey();
        ArrayDeque<Runnable> queue = keys.computeIfAbsent(key, ignored -> new ArrayDeque<>());
        queue.addLast(() -> {
            try {
                deliver(envelope, payload, maxAttempts);
            } finally {
                finish(key);
            }
        });
        if (queue.size() == 1) submit(key);
        return true;
    }

    private synchronized void submit(String key) {
        ArrayDeque<Runnable> queue = keys.get(key);
        if (queue == null || queue.isEmpty()) return;
        try {
            executor.execute(queue.getFirst());
        } catch (java.util.concurrent.RejectedExecutionException rejected) {
            outstanding -= queue.size();
            dropped.addAndGet(queue.size());
            keys.remove(key);
        }
    }

    private synchronized void finish(String key) {
        ArrayDeque<Runnable> queue = keys.get(key);
        if (queue == null) return;
        queue.removeFirst();
        outstanding--;
        notifyAll();
        if (queue.isEmpty()) keys.remove(key);
        else submit(key);
    }

    private void deliver(EventEnvelope envelope, JsonNode payload, int maxAttempts) {
        Set<String> completed = new HashSet<>();
        for (var listener : eventRegistry.forEvent(envelope)) {
            if (!completed.containsAll(listener.after())) {
                drop(envelope, "PREREQUISITE_FAILED");
                continue;
            }
            boolean success = false;
            EventBackoff backoff = new EventBackoff(eventProperties);
            for (int attempt = 1; attempt <= maxAttempts; attempt++) {
                try {
                    eventRegistry.invoke(listener, payload, new DeliveryContext(envelope, attempt));
                    success = true;
                    completed.add(listener.consumer());
                    eventMetrics.count("delivered", envelope.name(), listener.consumer(), "BEST_EFFORT");
                    break;
                } catch (RuntimeException failure) {
                    failures.incrementAndGet();
                    eventMetrics.count("failure", envelope.name(), listener.consumer(), "BEST_EFFORT");
                    if (attempt < maxAttempts) {
                        try {
                            TimeUnit.MILLISECONDS.sleep(backoff.delay(attempt).toMillis());
                        } catch (InterruptedException interrupted) {
                            Thread.currentThread().interrupt();
                            break;
                        }
                    }
                }
            }
            if (!success) drop(envelope, "FAILED");
        }
    }

    private void drop(EventEnvelope envelope, String status) {
        dropped.incrementAndGet();
        eventMetrics.count("drop", envelope.name(), "all", status);
    }

    public synchronized int queued() {
        return outstanding;
    }

    public long dropped() {
        return dropped.get();
    }

    public long failures() {
        return failures.get();
    }

    @Override
    public void destroy() {
        stop();
    }

    @Override
    public void start() {
        running = true;
    }

    @Override
    public boolean isRunning() {
        return running;
    }
    /** After web shutdown, before world runtime and dependent beans. Drain accepted facts for at most 5 s. */
    @Override
    public int getPhase() {
        return DEFAULT_PHASE - 3000;
    }

    @Override
    public void stop() {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        synchronized (this) {
            running = false;
            stopping = true;
        }
        try {
            synchronized (this) {
                while (outstanding > 0 && System.nanoTime() < deadline)
                    TimeUnit.NANOSECONDS.timedWait(this, Math.max(1, deadline - System.nanoTime()));
            }
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
        }
        executor.shutdownNow();
    }
}
