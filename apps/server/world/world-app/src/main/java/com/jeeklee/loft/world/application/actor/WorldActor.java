package com.jeeklee.loft.world.application.actor;

import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.application.port.AudibleSet;
import com.jeeklee.loft.world.application.port.FloorBroadcast;
import com.jeeklee.loft.world.application.port.RoomId;
import com.jeeklee.loft.world.application.port.RoomMembership;
import com.jeeklee.loft.world.application.port.WorldConnections;
import com.jeeklee.loft.world.application.port.WorldMetrics;
import com.jeeklee.loft.world.application.port.WorldOutbox;
import com.jeeklee.loft.world.application.port.WorldScheduler;
import com.jeeklee.loft.world.domain.event.FloorEvent;
import com.jeeklee.loft.world.domain.event.WorldReply;
import com.jeeklee.loft.world.domain.exception.WorldErrorCode;
import com.jeeklee.loft.world.domain.model.BlockedPairs;
import com.jeeklee.loft.world.domain.model.ChatText;
import com.jeeklee.loft.world.domain.model.ConnectionId;
import com.jeeklee.loft.world.domain.model.Facing;
import com.jeeklee.loft.world.domain.model.FloorId;
import com.jeeklee.loft.world.domain.model.FloorMap;
import com.jeeklee.loft.world.domain.model.FloorSnapshot;
import com.jeeklee.loft.world.domain.model.FloorSummary;
import com.jeeklee.loft.world.domain.model.Hearer;
import com.jeeklee.loft.world.domain.model.HearingPair;
import com.jeeklee.loft.world.domain.model.LeaveReason;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import com.jeeklee.loft.world.domain.model.PositionUpdate;
import com.jeeklee.loft.world.domain.model.Presence;
import com.jeeklee.loft.world.domain.model.Seat;
import com.jeeklee.loft.world.domain.model.StudioSlot;
import com.jeeklee.loft.world.domain.model.WorldPoint;
import com.jeeklee.loft.world.domain.service.HearingRule;
import com.jeeklee.loft.world.domain.service.MoveBudget;
import com.jeeklee.loft.world.domain.service.MoveVerdict;
import com.jeeklee.loft.world.domain.service.MovementValidator;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.stream.Collectors;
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
 * bubbles and emotes are broadcast only, never kept, and take no floor seq (Ruling R3): they go out with seq 0 and
 * skip everyone in a blocked pair with the sender.
 *
 * <p>Hearing (Rulings R1/R2/R4/R18/R19): the actor holds who blocked whom and, every {@code audibleEveryTicks}-th
 * tick, recomputes the connected pairs of floors where positions, presence, connection, floor or room membership or
 * blocks changed, sending an {@link AudibleSet} only to listeners whose set changed (or who need a fresh one after
 * joining, reconnecting, riding the elevator or asking for a snapshot). The hysteresis is kept per unordered pair, so
 * the relation is symmetric; someone whose socket closed is in no pair until they reconnect, starting fresh.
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
    private final HearingRule hearing;
    private final WorldMetrics metrics;

    // --- actor state: touched only by handle(), i.e. on the mailbox
    private final Map<FloorId, FloorState> floors = new LinkedHashMap<>();
    private final Map<ParticipantId, Member> members = new LinkedHashMap<>();
    private final List<WorldScheduler.Cancellable> scheduled = new ArrayList<>();
    /** Replies ({@link Addressed}), broadcasts and audible sets of the command being handled, sent when it finishes. */
    private final List<Object> pending = new ArrayList<>();
    /** Who each user blocked (directed, as moderation stores it); a pair is blocked if either side blocked. */
    private final Map<ParticipantId, Set<ParticipantId>> blocksBy = new HashMap<>();
    /** Which room someone is in. M3 has no rooms; M4 answers from studio entry kept in this actor. */
    private final RoomMembership rooms = RoomMembership.NONE;

    private final BlockedPairs blockedPairs = (a, b) -> blockedOneWay(a, b) || blockedOneWay(b, a);
    private long ticks;
    /** The last audible set version sent, world-wide (so it never goes back for a listener who re-joins). */
    private long audibleVersion;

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
        this.hearing = new HearingRule(settings.hearing());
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
                } else if (out instanceof AudibleSet audible) {
                    outbox.audibleSet(audible);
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
            case WorldCommand.SetBlocks c -> setBlocks(c);
            case WorldCommand.AddBlock c -> addBlock(c);
            case WorldCommand.RemoveBlock c -> removeBlock(c);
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
            if (!c.connection().equals(existing.connection)) {
                leaveHearing(existing); // a new voice client: no pair state carries over (R19)
            }
            existing.connection = c.connection();
            existing.disconnectedAt = null;
            existing.budget = MoveBudget.empty(now);
            needsFreshAudibleSet(existing);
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
        needsFreshAudibleSet(member);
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
            floor.hearingChanged = true;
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
        leaveHearing(member);
        from.members.remove(c.userId());
        from.dirty.remove(member);
        member.presence = member.presence.arrivedAt(freeSpawn(to));
        member.floor = to;
        member.budget = MoveBudget.empty(now);
        to.members.put(c.userId(), member);
        needsFreshAudibleSet(member);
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
        broadcastUnsequenced(floorOf(member), new FloorEvent.ChatBubble(c.userId(), text, now));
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
        broadcastUnsequenced(floorOf(member), new FloorEvent.EmoteShown(c.userId(), c.kind()));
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
        floor.hearingChanged = true;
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
            needsFreshAudibleSet(member);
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
        if (++ticks % settings.audibleEveryTicks() == 0) {
            recomputeAudibleSets();
        }
    }

    /**
     * Ruling R2: for each floor where something hearing depends on changed, the new set of every member; sent only
     * when it differs from the last one sent (or the member needs a fresh one).
     */
    private void recomputeAudibleSets() {
        for (FloorState floor : floors.values()) {
            if (!floor.hearingChanged) {
                continue;
            }
            floor.hearingChanged = false;
            // R19: someone in the disconnect grace is in no pair (leaveHearing dropped them) and gets no set.
            List<Member> connected = new ArrayList<>(floor.members.size());
            List<ConnectionId> connections = new ArrayList<>(floor.members.size());
            List<Hearer> hearers = new ArrayList<>(floor.members.size());
            for (Member member : floor.members.values()) {
                ConnectionId connection = member.connection;
                if (connection != null) {
                    connected.add(member);
                    connections.add(connection);
                    hearers.add(hearer(member));
                }
            }
            floor.pairs = hearing.pairs(hearers, blockedPairs, floor.pairs);
            for (int i = 0; i < connected.size(); i++) {
                Member member = connected.get(i);
                Hearer listener = hearers.get(i);
                Set<ParticipantId> next = HearingRule.audibleOf(listener.id(), floor.pairs);
                if (!member.freshAudibleSet && next.equals(member.audible)) {
                    continue;
                }
                member.audible = next;
                member.freshAudibleSet = false;
                Set<ParticipantId> sameRoom = new HashSet<>();
                if (listener.room() != null) {
                    for (Hearer other : hearers) {
                        if (next.contains(other.id()) && listener.room().equals(other.room())) {
                            sameRoom.add(other.id());
                        }
                    }
                }
                pending.add(
                        new AudibleSet(member.presence.userId(), connections.get(i), next, sameRoom, ++audibleVersion));
            }
        }
    }

    private Hearer hearer(Member member) {
        ParticipantId id = member.presence.userId();
        return new Hearer(
                id,
                member.presence.position(),
                rooms.roomOf(id).map(RoomId::studioId).orElse(null));
    }

    /**
     * {@code member} leaves the hearing of their floor (leave, grace start, elevator, a new connection): their pairs
     * are dropped, so whoever comes back starts with no hysteresis (R18/R19). Anyone whose last set held them gets a
     * fresh one at the next recompute, even if it ends up the same (they may be a new voice participant by then).
     */
    private void leaveHearing(Member member) {
        ParticipantId id = member.presence.userId();
        FloorState floor = member.floor;
        floor.pairs = floor.pairs.stream().filter(p -> !p.contains(id)).collect(Collectors.toUnmodifiableSet());
        for (Member other : floor.members.values()) {
            if (other != member && other.audible.contains(id)) {
                other.freshAudibleSet = true;
            }
        }
        member.audible = Set.of();
        floor.hearingChanged = true;
    }

    private void needsFreshAudibleSet(Member member) {
        member.freshAudibleSet = true;
        member.floor.hearingChanged = true;
    }

    // --- blocks (Ruling R4)

    private void setBlocks(WorldCommand.SetBlocks c) {
        Set<ParticipantId> blocked = new HashSet<>(c.blocked());
        blocked.remove(c.userId());
        Set<ParticipantId> before = blocked.isEmpty() ? blocksBy.remove(c.userId()) : blocksBy.put(c.userId(), blocked);
        Set<ParticipantId> touched = new HashSet<>(blocked);
        if (before != null) {
            touched.addAll(before);
        }
        blocksChanged(c.userId(), touched);
    }

    private void addBlock(WorldCommand.AddBlock c) {
        if (c.blocker().equals(c.blocked())) {
            return;
        }
        if (blocksBy.computeIfAbsent(c.blocker(), k -> new HashSet<>()).add(c.blocked())) {
            blocksChanged(c.blocker(), Set.of(c.blocked()));
        }
    }

    private void removeBlock(WorldCommand.RemoveBlock c) {
        Set<ParticipantId> blocked = blocksBy.get(c.blocker());
        if (blocked != null && blocked.remove(c.blocked())) {
            if (blocked.isEmpty()) {
                blocksBy.remove(c.blocker());
            }
            blocksChanged(c.blocker(), Set.of(c.blocked()));
        }
    }

    private boolean blockedOneWay(ParticipantId blocker, ParticipantId blocked) {
        Set<ParticipantId> set = blocksBy.get(blocker);
        return set != null && set.contains(blocked);
    }

    /** Hearing on the floors of {@code blocker} and everyone whose pair with them changed must be recomputed. */
    private void blocksChanged(ParticipantId blocker, Set<ParticipantId> others) {
        markHearing(blocker);
        others.forEach(this::markHearing);
    }

    private void markHearing(ParticipantId participant) {
        Member member = members.get(participant);
        if (member != null) {
            member.floor.hearingChanged = true;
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
        leaveHearing(member);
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
        leaveHearing(member);
        floor.members.remove(userId);
        floor.dirty.remove(member);
        members.remove(userId);
        blocksBy.remove(userId); // re-sent with the next Join (SetBlocks); others' blocks of them stay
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

    /** A bubble or emote (R3): seq 0, and nobody in a blocked pair with the sender receives it. */
    private void broadcastUnsequenced(FloorState floor, FloorEvent event) {
        ParticipantId sender = switch (event) {
            case FloorEvent.ChatBubble e -> e.userId();
            case FloorEvent.EmoteShown e -> e.userId();
            default -> throw new IllegalArgumentException("Not an unsequenced event: " + event);
        };
        List<ConnectionId> recipients = new ArrayList<>();
        Set<ParticipantId> excluded = new HashSet<>();
        for (Member member : floor.members.values()) {
            ParticipantId id = member.presence.userId();
            if (blockedPairs.blocked(sender, id)) {
                excluded.add(id);
                continue;
            }
            ConnectionId connection = member.connection;
            if (connection != null) {
                recipients.add(connection);
            }
        }
        pending.add(new FloorBroadcast(floor.map.id(), 0, event, recipients, excluded));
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
        /** Something hearing depends on changed since the last audible-set recompute. */
        boolean hearingChanged;
        /** The pairs connected at the last recompute (R18: the hysteresis is per unordered pair, not per listener). */
        Set<HearingPair> pairs = Set.of();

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

        /** The last audible set sent for this member (change detection only; the hysteresis is the floor's pairs). */
        Set<ParticipantId> audible = Set.of();
        /** Send the next audible set even if unchanged (joined, reconnected, elevator, snapshot request). */
        boolean freshAudibleSet;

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
