package com.jeeklee.loft.shared.support.realtime;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketSession;

/** Periodic backup for verified ACCESS expiry; timer/frame guards enforce the exact deadline without storage lookups. */
@Slf4j
@Component
@RequiredArgsConstructor
public class RealtimeSessionSweep implements SmartLifecycle {

    private final RealtimeConnections realtimeConnections;
    private final RealtimeLoginValidator realtimeLoginValidator;
    private final RealtimeProperties realtimeProperties;
    private @Nullable ScheduledExecutorService scheduler;

    /** Checks every open socket once and closes those whose login is gone. Returns how many it closed. */
    public int sweep() {
        int closed = 0;
        for (WebSocketSession socket : realtimeConnections.open()) {
            try {
                if (!realtimeLoginValidator.isStillValid(socket)) {
                    log.info("Closing realtime session {}: its login expired or is gone", socket.getId());
                    realtimeConnections.close(socket, AuthSocketExpiry.AUTH_EXPIRED);
                    closed++;
                }
            } catch (RuntimeException e) {
                log.warn("Could not re-check realtime session {}", socket.getId(), e);
            }
        }
        return closed;
    }

    @Override
    public synchronized void start() {
        if (scheduler != null) {
            return;
        }
        ScheduledExecutorService started = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "realtime-session-sweep");
            thread.setDaemon(true);
            return thread;
        });
        long millis = realtimeProperties.sessionCheckInterval().toMillis();
        // Never completes normally; sweepQuietly keeps a throw from cancelling it. stop() shuts the executor down.
        ScheduledFuture<?> unused =
                started.scheduleWithFixedDelay(this::sweepQuietly, millis, millis, TimeUnit.MILLISECONDS);
        scheduler = started;
    }

    @Override
    public synchronized void stop() {
        if (scheduler != null) {
            scheduler.shutdownNow();
            scheduler = null;
        }
    }

    @Override
    public synchronized boolean isRunning() {
        return scheduler != null;
    }

    /** A throw would cancel the schedule for good. */
    private void sweepQuietly() {
        try {
            sweep();
        } catch (RuntimeException e) {
            log.warn("Realtime session sweep failed", e);
        }
    }
}
