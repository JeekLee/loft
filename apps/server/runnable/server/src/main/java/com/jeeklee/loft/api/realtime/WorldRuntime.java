package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.api.config.FeatureProperties;
import com.jeeklee.loft.world.application.actor.WorldActor;
import com.jeeklee.loft.world.application.dto.WorldCommand;
import com.jeeklee.loft.world.application.dto.WorldMaps;
import com.jeeklee.loft.world.application.dto.WorldSettings;
import com.jeeklee.loft.world.application.port.AudienceDirectory;
import com.jeeklee.loft.world.application.port.OccupancyFeed;
import com.jeeklee.loft.world.application.port.RoomMembership;
import com.jeeklee.loft.world.application.port.WorldMetrics;
import com.jeeklee.loft.world.application.port.WorldScheduler;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.presence.ConnectionId;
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
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketSession;

/**
 * The one world (R2: {@code "loft"}) and the threads around it:
 *
 * <ul>
 *   <li>{@code world-actor}: the actor's mailbox, one platform thread; every command runs there (ADR-0002).
 *   <li>{@code world-ticker}: fires the 20 Hz tick and the periodic check; it only enqueues commands.
 *   <li>{@code world-occupancy}: hands room and hall occupancy changes to playback (M5 P6), off the actor.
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
@EnableConfigurationProperties({WorldProperties.class, FeatureProperties.class})
// Owned actor state is initialized by Spring before publication (ARCHITECTURE_EXCEPTIONS: lifecycle-state).
@RequiredArgsConstructor(onConstructor_ = @SuppressWarnings("NullAway.Init"))
public class WorldRuntime
        implements org.springframework.beans.factory.InitializingBean,
                SmartLifecycle,
                com.jeeklee.loft.world.application.port.PerformStage,
                com.jeeklee.loft.world.application.port.StudioSigns {

    /** The actor's queue: unbounded for the actor's own tick and check, bounded for client commands by {@link #offer}. */
    private final LinkedBlockingQueue<Runnable> queue = new LinkedBlockingQueue<>();

    private final ExecutorService mailbox =
            new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, queue, daemon("world-actor"));
    private final ScheduledExecutorService ticker = Executors.newSingleThreadScheduledExecutor(daemon("world-ticker"));
    private final ExecutorService io = Executors.newCachedThreadPool(daemon("world-out"));
    /** Occupancy changes for playback (M5 P6), one at a time, never on the actor thread. */
    private final ExecutorService occupancy = Executors.newSingleThreadExecutor(daemon("world-occupancy"));

    private WorldActor actor;
    private WorldOutbound outbound;
    private WorldMessages messages;
    private int mailboxCapacity;
    private volatile boolean running;
    private volatile BiConsumer<ParticipantId, ConnectionId> joinRefusals = (user, connection) -> {};
    private volatile BiConsumer<ParticipantId, ConnectionId> baselines = (user, connection) -> {};
    private volatile Consumer<com.jeeklee.loft.world.application.dto.StageChange> stageChanges = change -> {};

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
    public boolean offer(WorldCommand command) {
        if (queue.size() >= mailboxCapacity) {
            return false;
        }
        tell(command);
        return true;
    }

    /** Commands waiting for the actor (tests). */
    int queuedCommands() {
        return queue.size();
    }

    /** Who to tell when the actor refuses a join for capacity (called on the actor thread: must only record). */
    public void onJoinRefused(BiConsumer<ParticipantId, ConnectionId> handler) {
        this.joinRefusals = handler;
    }

    /**
     * Who to tell right after a baseline was queued for a connection (M5 P6). Called on the actor thread: must only
     * record or hand off.
     */
    public void onBaseline(BiConsumer<ParticipantId, ConnectionId> handler) {
        this.baselines = handler;
    }

    /**
     * Who to tell when a stage begins or ends in the world (M22 FWS, {@link PerformStageEvents}). Called on the actor
     * thread: must only hand off.
     */
    public void onStageChange(Consumer<com.jeeklee.loft.world.application.dto.StageChange> handler) {
        this.stageChanges = handler;
    }

    /** Who is in each studio room and in the hall (M5 P6), from the actor's published copy; safe from any thread. */
    public AudienceDirectory audience() {
        return actor.audience();
    }

    /** When a room or the hall empties or fills (M5 P6); listeners run on {@code world-occupancy}. */
    public OccupancyFeed occupancy() {
        return actor.occupancy();
    }

    /** The world's id ({@code Scope.world_id}). */
    public String worldId() {
        return actor.worldId();
    }

    public WorldOutbound outbound() {
        return outbound;
    }

    public WorldMessages messages() {
        return messages;
    }

    /** Which studio room each participant is in (M4), from the actor's published copy; safe from any thread. */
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
        io.shutdownNow();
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

    private static ThreadFactory daemon(String name) {
        AtomicInteger counter = new AtomicInteger();
        return runnable -> {
            Thread thread = new Thread(runnable, name + "-" + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
    }

    private final Inputs inputs;

    record Inputs(
            WorldMaps maps,
            WorldProperties properties,
            WorldOutbound.Sender sender,
            Consumer<WebSocketSession> closeSlow,
            Clock clock,
            WorldMetrics metrics,
            boolean voice,
            boolean perform,
            com.jeeklee.loft.world.application.port.StudioBans bans,
            boolean studioNeon) {}

    @Override
    public void afterPropertiesSet() {
        var maps = inputs.maps();
        var properties = inputs.properties();
        var sender = inputs.sender();
        var closeSlow = inputs.closeSlow();
        var clock = inputs.clock();
        var metrics = inputs.metrics();
        var voice = inputs.voice();
        var perform = inputs.perform();
        var bans = inputs.bans();
        var studioNeon = inputs.studioNeon();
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
        this.messages = new WorldMessages(settings.worldId(), settings.hearing());
        this.outbound = new WorldOutbound(
                messages,
                sender,
                io,
                properties.resyncDepth(),
                properties.closeDepth(),
                new WorldOutbound.Listener() {
                    @Override
                    public void resync(ParticipantId user, ConnectionId connection) {
                        tell(new WorldCommand.RequestSnapshot(user, connection));
                    }

                    @Override
                    public void overflow(WebSocketSession socket) {
                        closeSlow.accept(socket);
                    }

                    @Override
                    public void joinRefused(ParticipantId user, ConnectionId connection) {
                        joinRefusals.accept(user, connection);
                    }

                    @Override
                    public void baseline(ParticipantId user, ConnectionId connection) {
                        baselines.accept(user, connection);
                    }

                    @Override
                    public void stageChanged(com.jeeklee.loft.world.application.dto.StageChange change) {
                        stageChanges.accept(change);
                    }
                },
                voice);
        // Floors 2 and up and the studios come from the studio directory (StudioWorldFeed, at start; R2: the
        // migration seeds floor 2, so it always exists).
        this.actor = new WorldActor(
                settings,
                maps,
                outbound,
                outbound,
                this::schedule,
                clock,
                mailbox,
                metrics,
                occupancy,
                perform,
                bans,
                studioNeon);
    }
}
