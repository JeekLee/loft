package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.api.config.FeatureProperties;
import com.jeeklee.loft.world.application.actor.WorldActor;
import com.jeeklee.loft.world.application.actor.WorldSettings;
import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.application.port.AudienceDirectory;
import com.jeeklee.loft.world.application.port.FloorMaps;
import com.jeeklee.loft.world.application.port.OccupancyFeed;
import com.jeeklee.loft.world.application.port.RoomMembership;
import com.jeeklee.loft.world.application.port.WorldMaps;
import com.jeeklee.loft.world.application.port.WorldMetrics;
import com.jeeklee.loft.world.application.port.WorldScheduler;
import com.jeeklee.loft.world.domain.model.ConnectionId;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import io.micrometer.core.instrument.MeterRegistry;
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
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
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
public class WorldRuntime implements SmartLifecycle, com.jeeklee.loft.world.application.port.PerformStage {

    /** The actor's queue: unbounded for the actor's own tick and check, bounded for client commands by {@link #offer}. */
    private final LinkedBlockingQueue<Runnable> queue = new LinkedBlockingQueue<>();

    private final ExecutorService mailbox =
            new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, queue, daemon("world-actor"));
    private final ScheduledExecutorService ticker = Executors.newSingleThreadScheduledExecutor(daemon("world-ticker"));
    private final ExecutorService io = Executors.newCachedThreadPool(daemon("world-out"));
    /** Occupancy changes for playback (M5 P6), one at a time, never on the actor thread. */
    private final ExecutorService occupancy = Executors.newSingleThreadExecutor(daemon("world-occupancy"));

    private final WorldActor actor;
    private final WorldOutbound outbound;
    private final WorldMessages messages;
    private final int mailboxCapacity;
    private volatile boolean running;
    private volatile BiConsumer<ParticipantId, ConnectionId> joinRefusals = (user, connection) -> {};
    private volatile BiConsumer<ParticipantId, ConnectionId> baselines = (user, connection) -> {};

    @Autowired
    public WorldRuntime(
            FloorMaps floorMaps,
            WorldProperties properties,
            RealtimeConnections connections,
            Clock clock,
            MeterRegistry meters,
            FeatureProperties features,
            com.jeeklee.loft.world.application.port.StudioBans bans,
            @org.springframework.beans.factory.annotation.Value("${loft.features.studio-designs:false}")
                    boolean studioDesigns) {
        this(
                floorMaps.load(),
                properties,
                connections::send,
                socket -> connections.close(socket, CloseStatus.SESSION_NOT_RELIABLE),
                clock,
                new MicrometerWorldMetrics(meters),
                features.studios(),
                features.voice(),
                features.perform(),
                bans,
                studioDesigns);
    }

    /** The same wiring without metrics (tests). */
    WorldRuntime(
            WorldMaps maps,
            WorldProperties properties,
            WorldOutbound.Sender sender,
            Consumer<WebSocketSession> closeSlow,
            Clock clock) {
        this(maps, properties, sender, closeSlow, clock, WorldMetrics.NONE);
    }

    /**
     * The same wiring without Spring or sockets (tests): {@code sender} writes to a socket (production: {@link
     * RealtimeConnections#send}), {@code closeSlow} closes a socket that stays stalled (production: 4500).
     */
    WorldRuntime(
            WorldMaps maps,
            WorldProperties properties,
            WorldOutbound.Sender sender,
            Consumer<WebSocketSession> closeSlow,
            Clock clock,
            WorldMetrics metrics) {
        this(maps, properties, sender, closeSlow, clock, metrics, false);
    }

    /** {@code voice}: {@code loft.features.voice}, whether audible sets reach clients (Ruling R17; tests). */
    WorldRuntime(
            WorldMaps maps,
            WorldProperties properties,
            WorldOutbound.Sender sender,
            Consumer<WebSocketSession> closeSlow,
            Clock clock,
            boolean voice) {
        this(maps, properties, sender, closeSlow, clock, WorldMetrics.NONE, false, voice);
    }

    /** {@code studios}: {@code loft.features.studios}, whether the FloorsChanged hint reaches clients (rule 11). */
    WorldRuntime(
            WorldMaps maps,
            WorldProperties properties,
            WorldOutbound.Sender sender,
            Consumer<WebSocketSession> closeSlow,
            Clock clock,
            WorldMetrics metrics,
            boolean studios) {
        this(maps, properties, sender, closeSlow, clock, metrics, studios, false);
    }

    /** {@code studios}, {@code voice}: {@code loft.features.studios}, {@code loft.features.voice}. */
    WorldRuntime(
            WorldMaps maps,
            WorldProperties properties,
            WorldOutbound.Sender sender,
            Consumer<WebSocketSession> closeSlow,
            Clock clock,
            WorldMetrics metrics,
            boolean studios,
            boolean voice) {
        this(maps, properties, sender, closeSlow, clock, metrics, studios, voice, false);
    }

    WorldRuntime(
            WorldMaps maps,
            WorldProperties properties,
            WorldOutbound.Sender sender,
            Consumer<WebSocketSession> closeSlow,
            Clock clock,
            WorldMetrics metrics,
            boolean studios,
            boolean voice,
            boolean perform) {
        this(
                maps,
                properties,
                sender,
                closeSlow,
                clock,
                metrics,
                studios,
                voice,
                perform,
                com.jeeklee.loft.world.application.port.StudioBans.UNAVAILABLE);
    }

    WorldRuntime(
            WorldMaps maps,
            WorldProperties properties,
            WorldOutbound.Sender sender,
            Consumer<WebSocketSession> closeSlow,
            Clock clock,
            WorldMetrics metrics,
            boolean studios,
            boolean voice,
            boolean perform,
            com.jeeklee.loft.world.application.port.StudioBans bans) {
        this(maps, properties, sender, closeSlow, clock, metrics, studios, voice, perform, bans, false);
    }

    WorldRuntime(
            WorldMaps maps,
            WorldProperties properties,
            WorldOutbound.Sender sender,
            Consumer<WebSocketSession> closeSlow,
            Clock clock,
            WorldMetrics metrics,
            boolean studios,
            boolean voice,
            boolean perform,
            com.jeeklee.loft.world.application.port.StudioBans bans,
            boolean studioDesigns) {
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
                },
                studios,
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
                studioDesigns);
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
}
