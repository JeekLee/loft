package com.jeeklee.loft.world.application.actor;

import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.application.port.FloorBroadcast;
import com.jeeklee.loft.world.application.port.WorldConnections;
import com.jeeklee.loft.world.application.port.WorldMetrics;
import com.jeeklee.loft.world.application.port.WorldOutbox;
import com.jeeklee.loft.world.application.port.WorldScheduler;
import com.jeeklee.loft.world.domain.event.FloorEvent;
import com.jeeklee.loft.world.domain.event.WorldReply;
import com.jeeklee.loft.world.domain.exception.WorldErrorCode;
import com.jeeklee.loft.world.domain.model.ChatText;
import com.jeeklee.loft.world.domain.model.ConnectionId;
import com.jeeklee.loft.world.domain.model.Facing;
import com.jeeklee.loft.world.domain.model.FloorId;
import com.jeeklee.loft.world.domain.model.FloorMap;
import com.jeeklee.loft.world.domain.model.FloorSnapshot;
import com.jeeklee.loft.world.domain.model.FloorSummary;
import com.jeeklee.loft.world.domain.model.LeaveReason;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import com.jeeklee.loft.world.domain.model.PositionUpdate;
import com.jeeklee.loft.world.domain.model.Presence;
import com.jeeklee.loft.world.domain.model.Seat;
import com.jeeklee.loft.world.domain.model.StudioSlot;
import com.jeeklee.loft.world.domain.model.WorldPoint;
import com.jeeklee.loft.world.domain.service.MoveBudget;
import com.jeeklee.loft.world.domain.service.MoveVerdict;
import com.jeeklee.loft.world.domain.service.MovementValidator;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;
import org.jspecify.annotations.Nullable;

/**
 * The world's single source of truth for who is where (ADR-0002): one actor per world, every command processed one
 * at a time on {@code mailbox}, a single-threaded executor in production and a same-thread executor in tests.
 * Nothing outside reads its state; everything it produces goes to the {@link WorldOutbox} port, which must only
 * enqueue.
 *
 * <p>Floor sequencing (ADR-0004, R16): every floor broadcast gets the floor's next seq and goes to every connected
 * member of the floor, the sender included. A connection entering a floor gets its Snapshot after its own
 * PresenceJoined was sequenced, so each floor seq either reaches it or is covered by {@code Snapshot.seq}. Speech
 * bubbles and emotes are broadcast only, never kept.
 */
public final class WorldActor {

    private static final System.Logger LOG = System.getLogger(WorldActor.class.getName());

    private final WorldSettings settings;
    private final WorldOutbox outbox;
    private final WorldConnections connections;
    private final WorldScheduler scheduler;
    private final Clock clock;
    private final Executor mailbox;
    private final MovementValidator validator;
    private final WorldMetrics metrics;

    // --- actor state: touched only by handle(), i.e. on the mailbox
    private final Map<FloorId, FloorState> floors = new LinkedHashMap<>();
    private final Map<ParticipantId, Member> members = new LinkedHashMap<>();
    private final List<WorldScheduler.Cancellable> scheduled = new ArrayList<>();
    /** Replies ({@link Addressed}) and broadcasts of the command being handled, sent when it finishes. */
    private final List<Object> pending = new ArrayList<>();

    private final FloorState entryFloor;

    public WorldActor(
            WorldSettings settings,
            List<FloorMap> floorMaps,
            WorldOutbox outbox,
            WorldConnections connections,
            WorldScheduler scheduler,
            Clock clock,
            Executor mailbox) {
        this(settings, floorMaps, outbox, connections, scheduler, clock, mailbox, WorldMetrics.NONE);
    }

    public WorldActor(
            WorldSettings settings,
            List<FloorMap> floorMaps,
            WorldOutbox outbox,
            WorldConnections connections,
            WorldScheduler scheduler,
            Clock clock,
            Executor mailbox,
            WorldMetrics metrics) {
        this.metrics = metrics;
        this.settings = settings;
        this.outbox = outbox;
        this.connections = connections;
        this.scheduler = scheduler;
        this.clock = clock;
        this.mailbox = mailbox;
        this.validator = new MovementValidator();
        floorMaps.stream()
                .sorted(Comparator.comparingInt(m -> m.info().number()))
                .forEach(map -> {
                    if (floors.put(map.id(), new FloorState(map)) != null) {
                        throw new IllegalArgumentException("Duplicate floor " + map.id());
                    }
                });
        FloorState entry = floors.get(settings.entryFloor());
        if (entry == null) {
            throw new IllegalArgumentException("Entry floor " + settings.entryFloor() + " has no map");
        }
        this.entryFloor = entry;
    }

    public String worldId() {
        return settings.worldId();
    }

    /** Starts the 20 Hz tick and the periodic check. Call once. */
    public void start() {
        scheduled.add(scheduler.scheduleAtFixedRate(settings.tickPeriod(), () -> tell(new WorldCommand.Tick())));
        scheduled.add(
                scheduler.scheduleAtFixedRate(settings.checkPeriod(), () -> tell(new WorldCommand.PeriodicCheck())));
    }

    /** Stops the scheduled tick and check. The mailbox executor belongs to the caller. */
    public void stop() {
        scheduled.forEach(WorldScheduler.Cancellable::cancel);
        scheduled.clear();
    }

    /** Enqueues {@code command}; safe from any thread. */
    public void tell(WorldCommand command) {
        mailbox.execute(() -> handle(command));
    }

    /**
     * Runs one command all-or-nothing towards the outbox: handlers validate first, then change state, and every reply
     * and broadcast is held in {@link #pending} until the handler has finished; only then does the outbox see them.
     * If a handler throws, nothing of it is sent (a broadcast seq it took is lost, which clients repair with a
     * snapshot). The outbox itself must not throw (it only enqueues).
     */
    private void handle(WorldCommand command) {
        WorldMetrics.Sample sample = metrics.start(command);
        try {
            dispatch(command);
            for (Object out : pending) {
                if (out instanceof FloorBroadcast broadcast) {
                    outbox.broadcast(broadcast);
                } else if (out instanceof Addressed(ConnectionId to, WorldReply reply)) {
                    outbox.reply(to, reply);
                }
            }
        } catch (RuntimeException e) {
            // One bad command must not stop the world.
            LOG.log(
                    System.Logger.Level.ERROR,
                    "World command failed: " + command.getClass().getSimpleName(),
                    e);
        } finally {
            pending.clear();
            sample.stop();
        }
    }

    private void dispatch(WorldCommand command) {
        Instant now = clock.instant();
        switch (command) {
            case WorldCommand.Join c -> join(c, now);
            case WorldCommand.Disconnect c -> disconnect(c, now);
            case WorldCommand.Leave c -> leave(c);
            case WorldCommand.Move c -> move(c, now);
            case WorldCommand.UseElevator c -> useElevator(c, now);
            case WorldCommand.SendChat c -> sendChat(c, now);
            case WorldCommand.SendEmote c -> sendEmote(c, now);
            case WorldCommand.Sit c -> sit(c, now);
            case WorldCommand.Stand c -> stand(c, now);
            case WorldCommand.RequestSnapshot c -> requestSnapshot(c);
            case WorldCommand.ListFloors c -> listFloors(c);
            case WorldCommand.UpdateProfile c -> updateProfile(c);
            case WorldCommand.Tick c -> tick();
            case WorldCommand.PeriodicCheck c -> periodicCheck(now);
        }
    }

    // --- commands

    private void join(WorldCommand.Join c, Instant now) {
        Member existing = members.get(c.userId());
        if (existing != null) {
            // Same connection: re-send. New connection: reconnect within the grace, or a second tab that replaced
            // the first (the adapter closes the old socket). Either way the same presence carries on.
            existing.connection = c.connection();
            existing.disconnectedAt = null;
            existing.budget = MoveBudget.empty(now);
            if (!existing.presence.profile().equals(c.profile())) {
                existing.presence = existing.presence.withProfile(c.profile());
                broadcast(floorOf(existing), new FloorEvent.PresenceUpdated(c.userId(), c.profile()));
            }
            reply(c.connection(), new WorldReply.Snapshot(snapshot(floorOf(existing), c.userId())));
            return;
        }
        if (members.size() >= settings.capacity()) {
            reply(c.connection(), new WorldReply.Rejected(WorldErrorCode.WORLD_FULL));
            return;
        }
        FloorState floor = entryFloor;
        Presence presence = new Presence(c.userId(), c.profile(), freeSpawn(floor), Facing.DOWN, false, null);
        Member member = new Member(presence, floor, c.connection(), now);
        members.put(c.userId(), member);
        floor.members.put(c.userId(), member);
        broadcast(floor, new FloorEvent.PresenceJoined(presence));
        reply(c.connection(), new WorldReply.Snapshot(snapshot(floor, c.userId())));
    }

    private void disconnect(WorldCommand.Disconnect c, Instant now) {
        Member member = members.get(c.userId());
        if (member == null || !c.connection().equals(member.connection)) {
            return; // unknown, or a connection that was already replaced
        }
        startGrace(member, now);
    }

    private void leave(WorldCommand.Leave c) {
        Member member = members.get(c.userId());
        if (member != null) {
            remove(member, LeaveReason.REMOVED);
        }
    }

    private void move(WorldCommand.Move c, Instant now) {
        Member member = caller(c.userId(), c.connection());
        if (member == null) {
            return;
        }
        Presence current = member.presence;
        FloorState floor = floorOf(member);
        MoveBudget budget = member.budget.refilledAt(now, settings.movement());
        member.budget = budget;
        boolean fromSeat = current.seated() || atSeatPoint(floor, current.position());
        MoveVerdict verdict = validator.check(floor.map, current.position(), c.position(), budget, fromSeat);
        if (verdict != MoveVerdict.ACCEPTED) {
            reply(
                    c.connection(),
                    new WorldReply.PositionCorrection(current.position(), current.facing(), c.inputSeq()));
            return;
        }
        member.budget = budget.spend(current.position().distanceTo(c.position()));
        Facing facing = c.facing() != null ? c.facing() : current.facing();
        Presence moved = current.standing().movedTo(c.position(), facing, c.moving());
        member.presence = moved;
        if (current.seated()) {
            broadcast(floor, new FloorEvent.SitState(c.userId(), null));
        }
        if (!moved.equals(current.standing())) {
            floor.dirty.add(member); // a re-sent identical move changes nothing and is not batched
        }
    }

    private void useElevator(WorldCommand.UseElevator c, Instant now) {
        Member member = caller(c.userId(), c.connection());
        if (member == null) {
            return;
        }
        FloorState from = floorOf(member);
        FloorState to = floors.get(c.floor());
        if (to == null) {
            reply(c.connection(), new WorldReply.Rejected(WorldErrorCode.UNKNOWN_FLOOR));
            return;
        }
        if (to == from) {
            reply(c.connection(), new WorldReply.Rejected(WorldErrorCode.ALREADY_ON_FLOOR));
            return;
        }
        if (!from.map.nearElevator(member.presence.position(), settings.elevatorMarginPx())) {
            reply(c.connection(), new WorldReply.Rejected(WorldErrorCode.NOT_AT_ELEVATOR));
            return;
        }
        if (!member.elevatorLimit.tryAcquire(now)) {
            reply(c.connection(), new WorldReply.Rejected(WorldErrorCode.RATE_LIMITED));
            return;
        }
        // Old floor: the mover is still a member, so it hears its own leave and the floor seq stays continuous.
        broadcast(from, new FloorEvent.PresenceLeft(c.userId(), LeaveReason.FLOOR_CHANGED));
        from.members.remove(c.userId());
        from.dirty.remove(member);
        member.presence = member.presence.arrivedAt(freeSpawn(to));
        member.floor = to;
        member.budget = MoveBudget.empty(now);
        to.members.put(c.userId(), member);
        broadcast(to, new FloorEvent.PresenceJoined(member.presence));
        reply(c.connection(), new WorldReply.FloorChanged(from.map.id(), to.map.id(), snapshot(to, c.userId())));
    }

    private void sendChat(WorldCommand.SendChat c, Instant now) {
        Member member = caller(c.userId(), c.connection());
        if (member == null) {
            return;
        }
        ChatText text = ChatText.parse(c.text()).orElse(null);
        if (text == null) {
            reply(c.connection(), new WorldReply.Rejected(WorldErrorCode.INVALID_CHAT));
            return;
        }
        if (!member.chatLimit.tryAcquire(now)) {
            reply(c.connection(), new WorldReply.Rejected(WorldErrorCode.RATE_LIMITED));
            return;
        }
        broadcast(floorOf(member), new FloorEvent.ChatBubble(c.userId(), text, now));
    }

    private void sendEmote(WorldCommand.SendEmote c, Instant now) {
        Member member = caller(c.userId(), c.connection());
        if (member == null) {
            return;
        }
        if (!member.emoteLimit.tryAcquire(now)) {
            reply(c.connection(), new WorldReply.Rejected(WorldErrorCode.RATE_LIMITED));
            return;
        }
        broadcast(floorOf(member), new FloorEvent.EmoteShown(c.userId(), c.kind()));
    }

    private void sit(WorldCommand.Sit c, Instant now) {
        Member member = caller(c.userId(), c.connection());
        if (member == null) {
            return;
        }
        FloorState floor = floorOf(member);
        Seat seat = floor.map.seat(c.seatId()).orElse(null);
        if (seat == null) {
            reply(c.connection(), new WorldReply.Rejected(WorldErrorCode.UNKNOWN_SEAT));
            return;
        }
        if (seat.id().equals(member.presence.seatId())) {
            return; // already sitting there
        }
        if (member.presence.position().distanceTo(seat.point()) > settings.seatReachPx()) {
            reply(c.connection(), new WorldReply.Rejected(WorldErrorCode.SEAT_TOO_FAR));
            return;
        }
        if (seatTaken(floor, seat.id())) {
            reply(c.connection(), new WorldReply.Rejected(WorldErrorCode.SEAT_TAKEN));
            return;
        }
        if (!member.sitLimit.tryAcquire(now)) {
            reply(c.connection(), new WorldReply.Rejected(WorldErrorCode.RATE_LIMITED));
            return;
        }
        // The client knows the seat's point and facing from the same map, so SitState alone carries the change.
        member.presence = member.presence.seatedOn(seat);
        member.budget = MoveBudget.empty(now);
        floor.dirty.remove(member);
        broadcast(floor, new FloorEvent.SitState(c.userId(), seat.id()));
    }

    private void stand(WorldCommand.Stand c, Instant now) {
        Member member = caller(c.userId(), c.connection());
        if (member == null || !member.presence.seated()) {
            return;
        }
        if (!member.sitLimit.tryAcquire(now)) {
            reply(c.connection(), new WorldReply.Rejected(WorldErrorCode.RATE_LIMITED));
            return;
        }
        member.presence = member.presence.standing();
        broadcast(floorOf(member), new FloorEvent.SitState(c.userId(), null));
    }

    private void requestSnapshot(WorldCommand.RequestSnapshot c) {
        Member member = caller(c.userId(), c.connection());
        if (member != null) {
            reply(c.connection(), new WorldReply.Snapshot(snapshot(floorOf(member), c.userId())));
        }
    }

    private void listFloors(WorldCommand.ListFloors c) {
        List<FloorSummary> list = new ArrayList<>();
        for (FloorState floor : floors.values()) {
            list.add(new FloorSummary(
                    floor.map.info(),
                    floor.members.size(),
                    Collections.nCopies(floor.map.studioSlots(), StudioSlot.empty())));
        }
        reply(c.connection(), new WorldReply.FloorList(list));
    }

    private void updateProfile(WorldCommand.UpdateProfile c) {
        Member member = members.get(c.userId());
        if (member == null || member.presence.profile().equals(c.profile())) {
            return;
        }
        member.presence = member.presence.withProfile(c.profile());
        broadcast(floorOf(member), new FloorEvent.PresenceUpdated(c.userId(), c.profile()));
    }

    private void tick() {
        for (FloorState floor : floors.values()) {
            if (floor.dirty.isEmpty()) {
                continue;
            }
            List<PositionUpdate> positions = new ArrayList<>();
            for (Member member : floor.dirty) {
                Presence p = member.presence;
                positions.add(new PositionUpdate(p.userId(), p.position(), p.facing(), p.moving()));
            }
            floor.dirty.clear();
            broadcast(floor, new FloorEvent.PositionsBatch(positions));
        }
    }

    /**
     * Repairs what events alone could miss: a connection that died without a Disconnect starts its grace, and an
     * expired grace leaves. Capacity needs no repair: the only way in ({@link #join}) checks it.
     */
    private void periodicCheck(Instant now) {
        for (Member member : List.copyOf(members.values())) {
            ConnectionId connection = member.connection;
            if (connection != null && !connections.isOpen(connection)) {
                startGrace(member, now);
            }
            Instant since = member.disconnectedAt;
            if (since != null
                    && !Duration.between(since, now).minus(settings.grace()).isNegative()) {
                remove(member, LeaveReason.DISCONNECTED);
            }
        }
    }

    // --- helpers

    /** The member behind a client command, or null after replying WLD-002 (not joined on this connection). */
    private @Nullable Member caller(ParticipantId userId, ConnectionId connection) {
        Member member = members.get(userId);
        if (member == null || !connection.equals(member.connection)) {
            reply(connection, new WorldReply.Rejected(WorldErrorCode.NOT_JOINED));
            return null;
        }
        return member;
    }

    private void startGrace(Member member, Instant now) {
        member.connection = null;
        member.disconnectedAt = now;
        if (member.presence.moving()) {
            member.presence = member.presence.stopped();
            member.floor.dirty.add(member);
        }
    }

    private void remove(Member member, LeaveReason reason) {
        ParticipantId userId = member.presence.userId();
        FloorState floor = floorOf(member);
        floor.members.remove(userId);
        floor.dirty.remove(member);
        members.remove(userId);
        broadcast(floor, new FloorEvent.PresenceLeft(userId, reason));
    }

    private static FloorState floorOf(Member member) {
        return member.floor;
    }

    private static boolean atSeatPoint(FloorState floor, WorldPoint position) {
        return floor.map.seats().stream().anyMatch(seat -> seat.point().equals(position));
    }

    private boolean seatTaken(FloorState floor, String seatId) {
        return floor.members.values().stream().anyMatch(m -> seatId.equals(m.presence.seatId()));
    }

    /** First spawn nobody stands on (within half a tile); when all are taken, spread by the floor's head count. */
    private WorldPoint freeSpawn(FloorState floor) {
        List<WorldPoint> spawns = floor.map.spawns();
        double radius = floor.map.tileSize() / 2.0;
        for (WorldPoint spawn : spawns) {
            boolean taken = floor.members.values().stream()
                    .anyMatch(m -> m.presence.position().distanceTo(spawn) < radius);
            if (!taken) {
                return spawn;
            }
        }
        return spawns.get(floor.members.size() % spawns.size());
    }

    private FloorSnapshot snapshot(FloorState floor, ParticipantId self) {
        List<Presence> presences = new ArrayList<>();
        for (Member member : floor.members.values()) {
            presences.add(member.presence);
        }
        return new FloorSnapshot(floor.seq, self, floor.map.info(), presences);
    }

    private void broadcast(FloorState floor, FloorEvent event) {
        floor.seq++;
        List<ConnectionId> recipients = new ArrayList<>();
        for (Member member : floor.members.values()) {
            ConnectionId connection = member.connection;
            if (connection != null) {
                recipients.add(connection);
            }
        }
        pending.add(new FloorBroadcast(floor.map.id(), floor.seq, event, recipients));
    }

    private void reply(ConnectionId connection, WorldReply reply) {
        pending.add(new Addressed(connection, reply));
    }

    private record Addressed(ConnectionId to, WorldReply reply) {}

    /** Per-floor state: its seq, members in arrival order, and who moved since the last tick. */
    private static final class FloorState {
        final FloorMap map;
        long seq;
        final Map<ParticipantId, Member> members = new LinkedHashMap<>();
        final Set<Member> dirty = new LinkedHashSet<>();

        FloorState(FloorMap map) {
            this.map = map;
        }
    }

    /** One person in the world: the presence others see plus what only the actor needs. */
    private final class Member {
        Presence presence;
        FloorState floor;
        /** Null while in the disconnect grace. */
        @Nullable
        ConnectionId connection;

        @Nullable
        Instant disconnectedAt;

        /** Distance this member may still move (token bucket, R28); emptied whenever the server places the avatar. */
        MoveBudget budget;

        final SlidingWindowRateLimiter chatLimit;
        final SlidingWindowRateLimiter emoteLimit;
        /** Sit and stand together (each broadcasts a SitState). */
        final SlidingWindowRateLimiter sitLimit;

        final SlidingWindowRateLimiter elevatorLimit;

        Member(Presence presence, FloorState floor, ConnectionId connection, Instant now) {
            this.presence = presence;
            this.floor = floor;
            this.connection = connection;
            this.budget = MoveBudget.empty(now);
            this.chatLimit = new SlidingWindowRateLimiter(settings.chatPerSecond(), Duration.ofSeconds(1));
            this.emoteLimit = new SlidingWindowRateLimiter(settings.emotesPerSecond(), Duration.ofSeconds(1));
            this.sitLimit = new SlidingWindowRateLimiter(settings.sitsPerSecond(), Duration.ofSeconds(1));
            this.elevatorLimit = new SlidingWindowRateLimiter(settings.elevatorRidesPerSecond(), Duration.ofSeconds(1));
        }
    }
}
