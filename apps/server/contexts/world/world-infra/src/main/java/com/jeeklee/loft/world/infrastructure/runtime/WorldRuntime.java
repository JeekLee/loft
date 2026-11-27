package com.jeeklee.loft.world.infrastructure.runtime;

import com.jeeklee.loft.world.application.actor.WorldActor;
import com.jeeklee.loft.world.application.dto.WorldCommand;
import com.jeeklee.loft.world.application.dto.WorldMaps;
import com.jeeklee.loft.world.application.dto.WorldSettings;
import com.jeeklee.loft.world.application.port.AudienceDirectory;
import com.jeeklee.loft.world.application.port.OccupancyFeed;
import com.jeeklee.loft.world.application.port.RoomMembership;
import com.jeeklee.loft.world.application.port.WorldConnections;
import com.jeeklee.loft.world.application.port.WorldExecution;
import com.jeeklee.loft.world.application.port.WorldMetrics;
import com.jeeklee.loft.world.application.port.WorldOutbox;
import com.jeeklee.loft.world.application.port.WorldScheduler;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.infrastructure.config.WorldProperties;
import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

/**
 * The one world (R2: {@code "loft"}) and the threads around it:
 *
 * <ul>
 *   <li>{@code world-actor}: the actor's mailbox, one platform thread; every command runs there (ADR-0002).
 *   <li>{@code world-ticker}: fires the 20 Hz tick and the periodic check; it only enqueues commands.
 *   <li>{@code world-occupancy}: hands room and hall occupancy changes to playback (M5 P6), off the actor.
 * </ul>
 *
 * The floors are read from the maps when the bean is created: a broken map stops the server from starting.
 */
@Slf4j
@Component
@EnableConfigurationProperties(WorldProperties.class)
// Owned actor state is initialized by Spring before publication (ARCHITECTURE_EXCEPTIONS: lifecycle-state).
@RequiredArgsConstructor(onConstructor_ = @SuppressWarnings("NullAway.Init"))
public class WorldRuntime
        implements org.springframework.beans.factory.InitializingBean,
                SmartLifecycle,
                WorldExecution,
                com.jeeklee.loft.world.application.port.PerformStage,
                com.jeeklee.loft.world.application.port.StudioSigns {

    /** The actor's queue: unbounded for the actor's own tick and check, bounded for client commands by {@link #offer}. */
    private final LinkedBlockingQueue<Runnable> queue = new LinkedBlockingQueue<>();

    private final ExecutorService mailbox =
            new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, queue, daemon("world-actor"));
    private final ScheduledExecutorService ticker = Executors.newSingleThreadScheduledExecutor(daemon("world-ticker"));
    /** Occupancy changes for playback (M5 P6), one at a time, never on the actor thread. */
    private final ExecutorService occupancy = Executors.newSingleThreadExecutor(daemon("world-occupancy"));

    private WorldActor actor;
    private int mailboxCapacity;
    private volatile boolean running;

    /** The same wiring without metrics (tests). */
    @Override
    public void set(String studioId, com.jeeklee.loft.world.domain.model.studio.NeonSign sign) {
        tell(new WorldCommand.SetStudioSign(studioId, sign));
    }

    @Override
    public void begin(String studioId, String itemId, ParticipantId performer) {
        tell(new WorldCommand.BeginStage(studioId, itemId, performer));
    }

    @Override
    public void end(String studioId, String itemId) {
        tell(new WorldCommand.EndStage(studioId, itemId));
    }

    /**
     * Hands {@code command} to the actor. After shutdown (sockets still closing, a drain finishing) the mailbox is
     * gone: the command is dropped quietly, the world it was for no longer exists.
     */
    @Override
    public void tell(WorldCommand command) {
        try {
            actor.tell(command);
        } catch (RejectedExecutionException e) {
            log.debug("World stopped; dropped {}", command.getClass().getSimpleName());
        }
    }

    /**
     * Hands a command that came from a client to the actor, unless {@code mailboxCapacity} commands are already waiting
     * (Ruling R34): then it is refused and the caller closes the socket it came from (1013). The actor's own tick and
     * periodic check never come through here (the actor's scheduler tells them directly), so a full mailbox never sheds
     * them; nor do the adapter's own commands ({@link #tell}: disconnects, leaves, profile updates, resync requests),
     * which are bounded by the sockets and identity events behind them. The check and the enqueue are not atomic, so a
     * few concurrent offers may pass the limit by one each: the bound is soft, it only has to stop unbounded growth.
     */
    @Override
    public boolean offer(WorldCommand command) {
        if (queue.size() >= mailboxCapacity) {
            return false;
        }
        tell(command);
        return true;
    }

    /** Lifecycle-only FIFO barrier: readiness must follow application of the queued bootstrap projection. */
    public void awaitBootstrapApplied() {
        try {
            mailbox.submit(() -> {}).get();
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted awaiting world bootstrap application", failure);
        } catch (java.util.concurrent.ExecutionException failure) {
            throw new IllegalStateException("World bootstrap application failed", failure.getCause());
        }
    }

    /** Commands waiting for the actor (tests). */
    public int queuedCommands() {
        return queue.size();
    }

    /** Who is in each studio room and in the hall (M5 P6), from the actor's published copy; safe from any thread. */
    @Override
    public AudienceDirectory audience() {
        return actor.audience();
    }

    /** When a room or the hall empties or fills (M5 P6); listeners run on {@code world-occupancy}. */
    @Override
    public OccupancyFeed occupancy() {
        return actor.occupancy();
    }

    /** The world's id ({@code Scope.world_id}). */
    @Override
    public String worldId() {
        return actor.worldId();
    }

    /** Which studio room each participant is in (M4), from the actor's published copy; safe from any thread. */
    @Override
    public RoomMembership roomMembership() {
        return actor.roomMembership();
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
        inputs.outboundExecutor().shutdownNow();
        occupancy.shutdownNow();
    }

    /**
     * Starts before and stops after the web server (Boot's web server lifecycle runs at {@code DEFAULT_PHASE - 2048}),
     * so the world exists while sockets can open, and the closes of a graceful shutdown still reach a running actor.
     */
    @Override
    public int getPhase() {
        return SmartLifecycle.DEFAULT_PHASE - 4096;
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    /** Production delivery pool, shared with real-host wiring tests. Socket writes use platform daemon threads. */
    public static ExecutorService outboundExecutor() {
        return Executors.newCachedThreadPool(daemon("world-out"));
    }

    private static ThreadFactory daemon(String name) {
        AtomicInteger counter = new AtomicInteger();
        return runnable -> {
            Thread thread = new Thread(runnable, name + "-" + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
    }

    private final Inputs inputs;

    public record Inputs(
            WorldMaps maps,
            WorldProperties properties,
            WorldOutbox outbox,
            WorldConnections connections,
            ExecutorService outboundExecutor,
            Clock clock,
            WorldMetrics metrics,
            com.jeeklee.loft.world.application.port.StudioBans bans) {}

    @Override
    public void afterPropertiesSet() {
        var maps = inputs.maps();
        var properties = inputs.properties();

        var clock = inputs.clock();
        var metrics = inputs.metrics();
        var bans = inputs.bans();
        this.mailboxCapacity = properties.mailboxCapacity();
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
                defaults.elevatorMarginPx(),
                defaults.hearing(),
                defaults.audibleEveryTicks(),
                properties.leaveGrace());
        // Floors 2 and up and the studios come from the studio directory (StudioWorldFeed, at start; R2: the
        // migration seeds floor 2, so it always exists).
        this.actor = new WorldActor(
                settings,
                maps,
                inputs.outbox(),
                inputs.connections(),
                this::schedule,
                clock,
                mailbox,
                metrics,
                occupancy,
                bans);
    }
}
