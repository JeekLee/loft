package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.world.application.actor.WorldActor;
import com.jeeklee.loft.world.application.actor.WorldSettings;
import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.application.port.FloorMaps;
import com.jeeklee.loft.world.application.port.WorldScheduler;
import com.jeeklee.loft.world.domain.model.ConnectionId;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;

/**
 * The one world (R2: {@code "loft"}) and the threads around it:
 *
 * <ul>
 *   <li>{@code world-actor}: the actor's mailbox, one platform thread; every command runs there (ADR-0002).
 *   <li>{@code world-ticker}: fires the 20 Hz tick and the periodic check; it only enqueues commands.
 *   <li>{@code world-out-N}: drains each socket's outbound queue ({@link WorldOutbound}); the only threads that write
 *       world messages to sockets (R19: never the actor or the ticker). Platform threads, at most one per socket at a
 *       time, because a write blocked on a stalled client may hold a monitor in the container (W3) and would pin a
 *       virtual thread's carrier.
 * </ul>
 *
 * The floors are read from the maps when the bean is created: a broken map stops the server from starting.
 */
@Slf4j
@Component
@EnableConfigurationProperties(WorldProperties.class)
public class WorldRuntime implements SmartLifecycle {

    private final ExecutorService mailbox = Executors.newSingleThreadExecutor(daemon("world-actor"));
    private final ScheduledExecutorService ticker = Executors.newSingleThreadScheduledExecutor(daemon("world-ticker"));
    private final ExecutorService io = Executors.newCachedThreadPool(daemon("world-out"));
    private final WorldActor actor;
    private final WorldOutbound outbound;
    private final WorldMessages messages;
    private volatile boolean running;

    public WorldRuntime(FloorMaps floorMaps, WorldProperties properties, RealtimeConnections connections, Clock clock) {
        WorldSettings defaults = WorldSettings.defaults();
        WorldSettings settings = new WorldSettings(
                defaults.worldId(),
                defaults.entryFloor(),
                properties.capacity(),
                defaults.tickPeriod(),
                properties.grace(),
                defaults.checkPeriod(),
                defaults.movement(),
                defaults.chatPerSecond(),
                defaults.emotesPerSecond(),
                defaults.sitsPerSecond(),
                defaults.elevatorRidesPerSecond(),
                defaults.seatReachPx(),
                defaults.elevatorMarginPx());
        this.messages = new WorldMessages(settings.worldId());
        WorldActor[] self = new WorldActor[1];
        this.outbound = new WorldOutbound(
                messages,
                connections::send,
                io,
                properties.resyncDepth(),
                properties.closeDepth(),
                new WorldOutbound.Listener() {
                    @Override
                    public void resync(ParticipantId user, ConnectionId connection) {
                        self[0].tell(new WorldCommand.RequestSnapshot(user, connection));
                    }

                    @Override
                    public void overflow(WebSocketSession socket) {
                        connections.close(socket, CloseStatus.SESSION_NOT_RELIABLE);
                    }
                });
        this.actor = new WorldActor(settings, floorMaps.load(), outbound, outbound, this::schedule, clock, mailbox);
        self[0] = actor;
    }

    public WorldActor actor() {
        return actor;
    }

    public WorldOutbound outbound() {
        return outbound;
    }

    public WorldMessages messages() {
        return messages;
    }

    private WorldScheduler.Cancellable schedule(Duration period, Runnable action) {
        long nanos = period.toNanos();
        ScheduledFuture<?> future = ticker.scheduleAtFixedRate(
                () -> {
                    try {
                        action.run();
                    } catch (RuntimeException e) {
                        log.warn("World schedule failed", e); // a throw would cancel the schedule for good
                    }
                },
                nanos,
                nanos,
                TimeUnit.NANOSECONDS);
        return () -> future.cancel(false);
    }

    @Override
    public synchronized void start() {
        if (!running) {
            actor.start();
            running = true;
        }
    }

    @Override
    public synchronized void stop() {
        if (running) {
            actor.stop();
            running = false;
        }
        ticker.shutdownNow();
        mailbox.shutdownNow();
        io.shutdownNow();
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    private static ThreadFactory daemon(String name) {
        AtomicInteger counter = new AtomicInteger();
        return runnable -> {
            Thread thread = new Thread(runnable, name + "-" + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
    }
}
