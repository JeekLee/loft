package com.jeeklee.loft.api.realtime;

import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketSession;

/**
 * Periodic check of every open socket (KI-006, M1 review m7): a socket whose HTTP session expired (30 days idle)
 * or whose account is gone is closed with {@link RealtimeConnections#UNAUTHENTICATED}. Logout and deletion already
 * close their sockets at once; this catches what emits no event — Spring Session JDBC does not announce expiry.
 *
 * <p>Runs every {@code loft.realtime.session-check-interval} (default 60s) on its own thread. The judgement is
 * {@link RealtimeLoginCheck} (injected {@link java.time.Clock}); tests call {@link #sweep()} directly. A lookup that
 * fails (database down) closes nothing: only a positive "gone" closes a socket.
 */
@Slf4j
@Component
public class RealtimeSessionSweep implements SmartLifecycle {

    private final RealtimeConnections connections;
    private final RealtimeLoginCheck loginCheck;
    private final Duration interval;
    private @Nullable ScheduledExecutorService scheduler;

    public RealtimeSessionSweep(
            RealtimeConnections connections, RealtimeLoginCheck loginCheck, RealtimeProperties properties) {
        this.connections = connections;
        this.loginCheck = loginCheck;
        this.interval = properties.sessionCheckInterval();
    }

    /** Checks every open socket once and closes those whose login is gone. Returns how many it closed. */
    public int sweep() {
        int closed = 0;
        for (WebSocketSession socket : connections.open()) {
            try {
                if (!loginCheck.isStillValid(socket)) {
                    log.info("Closing realtime session {}: its login expired or is gone", socket.getId());
                    connections.close(socket);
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
        long millis = interval.toMillis();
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
