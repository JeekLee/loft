package com.jeeklee.loft.world.application.actor;

import com.jeeklee.loft.world.application.dto.AudibleSet;
import com.jeeklee.loft.world.application.dto.AudienceSpace;
import com.jeeklee.loft.world.application.dto.FloorBroadcast;
import com.jeeklee.loft.world.application.dto.PerformState;
import com.jeeklee.loft.world.application.dto.RoomId;
import com.jeeklee.loft.world.application.dto.Whereabouts;
import com.jeeklee.loft.world.application.dto.WorldCommand;
import com.jeeklee.loft.world.application.dto.WorldMaps;
import com.jeeklee.loft.world.application.dto.WorldSettings;
import com.jeeklee.loft.world.application.port.AudienceDirectory;
import com.jeeklee.loft.world.application.port.OccupancyFeed;
import com.jeeklee.loft.world.application.port.RoomMembership;
import com.jeeklee.loft.world.application.port.WorldConnections;
import com.jeeklee.loft.world.application.port.WorldMetrics;
import com.jeeklee.loft.world.application.port.WorldOutbox;
import com.jeeklee.loft.world.application.port.WorldScheduler;
import com.jeeklee.loft.world.domain.event.FloorEvent;
import com.jeeklee.loft.world.domain.event.WorldReply;
import com.jeeklee.loft.world.domain.exception.StudioEntryError;
import com.jeeklee.loft.world.domain.exception.WorldErrorCode;
import com.jeeklee.loft.world.domain.model.common.Facing;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.common.Seat;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import com.jeeklee.loft.world.domain.model.floor.Door;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.floor.FloorInfo;
import com.jeeklee.loft.world.domain.model.floor.FloorMap;
import com.jeeklee.loft.world.domain.model.floor.FloorSnapshot;
import com.jeeklee.loft.world.domain.model.floor.FloorSummary;
import com.jeeklee.loft.world.domain.model.hearing.BlockedPairs;
import com.jeeklee.loft.world.domain.model.hearing.Hearer;
import com.jeeklee.loft.world.domain.model.hearing.HearingPair;
import com.jeeklee.loft.world.domain.model.presence.ChatText;
import com.jeeklee.loft.world.domain.model.presence.ConnectionId;
import com.jeeklee.loft.world.domain.model.presence.LeaveReason;
import com.jeeklee.loft.world.domain.model.presence.PositionUpdate;
import com.jeeklee.loft.world.domain.model.presence.Presence;
import com.jeeklee.loft.world.domain.model.stage.Stage;
import com.jeeklee.loft.world.domain.model.studio.NeonSign;
import com.jeeklee.loft.world.domain.model.studio.StudioEntry;
import com.jeeklee.loft.world.domain.model.studio.StudioExitReason;
import com.jeeklee.loft.world.domain.model.studio.StudioInfo;
import com.jeeklee.loft.world.domain.model.studio.StudioKind;
import com.jeeklee.loft.world.domain.model.studio.StudioNeon;
import com.jeeklee.loft.world.domain.model.studio.StudioSlot;
import com.jeeklee.loft.world.domain.model.studio.StudioSlotState;
import com.jeeklee.loft.world.domain.service.HearingRule;
import com.jeeklee.loft.world.domain.service.MoveBudget;
import com.jeeklee.loft.world.domain.service.MoveVerdict;
import com.jeeklee.loft.world.domain.service.MovementValidator;
import com.jeeklee.loft.world.domain.service.StageHearing;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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
 * <p>Studios (M4, Ruling R1): a studio interior is a room of this actor, a {@code FloorState} with its own scope
 * ({@link RoomId}), seq and studio map. Everything that works on a floor (moves, seats, bubbles, snapshots, the
 * grace, hearing) works in a room unchanged; entering and leaving move a member between its floor and the room. The
 * studio directory (from the studio BC, via {@link WorldCommand.LoadDirectory} and friends) decides which doors lead
 * somewhere, the door states on each floor and which floors exist. Passwords are checked outside the actor and arrive
 * as an {@code EntryGrant}.
 *
 * <p>Hearing (Rulings R1/R2/R4/R18/R19): the actor holds who blocked whom and, every {@code audibleEveryTicks}-th
 * tick, recomputes the connected pairs of floors where positions, presence, connection, floor or room membership or
 * blocks changed, sending an {@link AudibleSet} only to listeners whose set changed (or who need a fresh one after
 * joining, reconnecting, riding the elevator or asking for a snapshot). The hysteresis is kept per unordered pair, so
 * the relation is symmetric; someone whose socket closed is in no pair until they reconnect, starting fresh.
 */
public final class WorldActor {

    private static final System.Logger LOG = System.getLogger(WorldActor.class.getName());

    /** The FloorsChanged hint goes out at most this often (M4 plan S4). */
    static final Duration FLOORS_HINT_PERIOD = Duration.ofSeconds(1);

    private final com.jeeklee.loft.world.application.port.StudioBans bans;
    private long kickAttempt;
    private final Map<ParticipantId, PendingKick> pendingKicks = new HashMap<>();

    private record PendingKick(long attempt, Member target, FloorState room, long visit) {}

    private final WorldStages stages;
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
    /** Room seqs that outlive a room, and the published room membership (M4). */
    private final RoomRegistry roomRegistry;
    /** Studio rooms with someone inside, by studio id; a room is dropped when its last person leaves (M4). */
    private final Map<String, FloorState> rooms = new LinkedHashMap<>();

    private final Map<String, NeonSign> neons = new LinkedHashMap<>();
    private final boolean studioNeonEnabled;

    private final StudioDirectoryState directory = new StudioDirectoryState();
    private final WorldMaps maps;
    /** Room membership changed in the command being handled: publish a new copy when it finishes. */
    private boolean membershipChanged;
    /** Something the elevator list shows changed since the last FloorsChanged hint. */
    private boolean floorsChanged;

    private @Nullable Instant lastFloorsHint;

    private final BlockedPairs blockedPairs = (a, b) -> blockedOneWay(a, b) || blockedOneWay(b, a);
    private long ticks;
    /** The last audible set version sent, world-wide (so it never goes back for a listener who re-joins). */
    private long audibleVersion;

    private final FloorState entryFloor;

    public WorldActor(
            WorldSettings settings,
            WorldMaps maps,
            WorldOutbox outbox,
            WorldConnections connections,
            WorldScheduler scheduler,
            Clock clock,
            Executor mailbox) {
        this(settings, maps, outbox, connections, scheduler, clock, mailbox, WorldMetrics.NONE);
    }

    public WorldActor(
            WorldSettings settings,
            WorldMaps maps,
            WorldOutbox outbox,
            WorldConnections connections,
            WorldScheduler scheduler,
            Clock clock,
            Executor mailbox,
            WorldMetrics metrics) {
        this(settings, maps, outbox, connections, scheduler, clock, mailbox, metrics, Runnable::run);
    }

    /**
     * {@code occupancyEvents}: where {@link OccupancyFeed} listeners run (M5 P6). Production passes a world-owned
     * single thread; the shorter constructors run them inline (tests on a same-thread mailbox).
     */
    public WorldActor(
            WorldSettings settings,
            WorldMaps maps,
            WorldOutbox outbox,
            WorldConnections connections,
            WorldScheduler scheduler,
            Clock clock,
            Executor mailbox,
            WorldMetrics metrics,
            Executor occupancyEvents) {
        this(settings, maps, outbox, connections, scheduler, clock, mailbox, metrics, occupancyEvents, false);
    }

    public WorldActor(
            WorldSettings settings,
            WorldMaps maps,
            WorldOutbox outbox,
            WorldConnections connections,
            WorldScheduler scheduler,
            Clock clock,
            Executor mailbox,
            WorldMetrics metrics,
            Executor occupancyEvents,
            boolean perform) {
        this(
                settings,
                maps,
                outbox,
                connections,
                scheduler,
                clock,
                mailbox,
                metrics,
                occupancyEvents,
                perform,
                com.jeeklee.loft.world.application.port.StudioBans.UNAVAILABLE);
    }

    public WorldActor(
            WorldSettings settings,
            WorldMaps maps,
            WorldOutbox outbox,
            WorldConnections connections,
            WorldScheduler scheduler,
            Clock clock,
            Executor mailbox,
            WorldMetrics metrics,
            Executor occupancyEvents,
            boolean perform,
            com.jeeklee.loft.world.application.port.StudioBans bans) {
        this(
                settings,
                maps,
                outbox,
                connections,
                scheduler,
                clock,
                mailbox,
                metrics,
                occupancyEvents,
                perform,
                bans,
                false);
    }

    public WorldActor(
            WorldSettings settings,
            WorldMaps maps,
            WorldOutbox outbox,
            WorldConnections connections,
            WorldScheduler scheduler,
            Clock clock,
            Executor mailbox,
            boolean studioNeon) {
        this(
                settings,
                maps,
                outbox,
                connections,
                scheduler,
                clock,
                mailbox,
                WorldMetrics.NONE,
                Runnable::run,
                false,
                com.jeeklee.loft.world.application.port.StudioBans.UNAVAILABLE,
                studioNeon);
    }

    public WorldActor(
            WorldSettings settings,
            WorldMaps maps,
            WorldOutbox outbox,
            WorldConnections connections,
            WorldScheduler scheduler,
            Clock clock,
            Executor mailbox,
            WorldMetrics metrics,
            Executor occupancyEvents,
            boolean perform,
            com.jeeklee.loft.world.application.port.StudioBans bans,
            boolean studioNeon) {
        this.studioNeonEnabled = studioNeon;
        this.bans = bans;
        this.stages = new WorldStages(
                perform, clock, rooms, members, this::reply, this::broadcast, pending::add, pending::add);
        this.roomRegistry = new RoomRegistry(occupancyEvents, maps.hall().id());
        this.metrics = metrics;
        this.settings = settings;
        this.outbox = outbox;
        this.connections = connections;
        this.scheduler = scheduler;
        this.clock = clock;
        this.mailbox = mailbox;
        this.validator = new MovementValidator();
        this.hearing = new HearingRule(settings.hearing());
        this.maps = maps;
        // Floor 1 is the hall; floors 2 and up come from the studio directory (LoadDirectory, FloorAdded).
        floors.put(maps.hall().id(), new FloorState(maps.hall(), null));
        FloorState entry = floors.get(settings.entryFloor());
        if (entry == null) {
            throw new IllegalArgumentException("Entry floor " + settings.entryFloor() + " has no map");
        }
        this.entryFloor = entry;
    }

    public String worldId() {
        return settings.worldId();
    }

    /** Which room each participant is in: a copy published after every change, safe to read from any thread. */
    public RoomMembership roomMembership() {
        return roomRegistry;
    }

    /**
     * Who is in each studio room and in the hall (M5 P6), with live connections: a copy published before the replies
     * of the command that changed it, safe to read from any thread.
     */
    public AudienceDirectory audience() {
        return roomRegistry;
    }

    /** When a studio room or the hall empties or fills (M5 P6); listeners run on the occupancy executor. */
    public OccupancyFeed occupancy() {
        return roomRegistry::subscribe;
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
            if (membershipChanged) {
                // M5 P6 (Ruling R3): the audience copy changes before the replies leave, so whoever reacts to a
                // StudioEntered/Snapshot already sees the move.
                membershipChanged = false;
                publishMembership();
            }
            for (int index = 0; index < pending.size(); index++) {
                Object out = pending.get(index);
                if (out instanceof FloorBroadcast broadcast) {
                    outbox.broadcast(broadcast);
                } else if (out instanceof PerformState state) {
                    outbox.performState(state);
                } else if (out instanceof AudibleSet audible) {
                    outbox.audibleSet(audible);
                } else if (out instanceof com.jeeklee.loft.world.application.dto.StageChange change) {
                    outbox.stageChanged(change);
                } else if (out instanceof Addressed(ConnectionId to, WorldReply reply)) {
                    if ((reply instanceof WorldReply.Snapshot || reply instanceof WorldReply.StudioEntered)
                            && index + 1 < pending.size()
                            && pending.get(index + 1) instanceof PerformState state
                            && state.recipients().equals(List.of(to))) {
                        outbox.roomBaseline(to, reply, state);
                        index++;
                    } else outbox.reply(to, reply);
                }
            }
        } catch (RuntimeException e) {
            // One bad command must not stop the world.
            LOG.log(
                    System.Logger.Level.ERROR,
                    "World command failed: " + command.getClass().getSimpleName(),
                    e);
        } finally {
            if (membershipChanged) {
                // Also after a failed command: whatever moved before it threw is what the actor now holds, and
                // RoomMembership must never lag behind it (voice gates on it).
                membershipChanged = false;
                publishMembership();
            }
            pending.clear();
            sample.stop();
        }
    }

    private void dispatch(WorldCommand command) {
        Instant now = clock.instant();
        switch (command) {
            case WorldCommand.Join c -> join(c, now);
            case WorldCommand.Disconnect c -> disconnect(c, now);
            case WorldCommand.SetAway c -> {
                Member member = caller(c.userId(), c.connection());
                if (member != null) changeAway(member, c.away());
            }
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
            case WorldCommand.Locate c -> locate(c);
            case WorldCommand.LoadDirectory c -> loadDirectory(c, now);
            case WorldCommand.StudioChanged c -> studioChanged(c.studio(), now);
            case WorldCommand.StudioClosed c -> closeStudio(c.studioId(), now);
            case WorldCommand.FloorAdded c -> ensureFloor(c.floor());
            case WorldCommand.PrepareStudioEntry c -> {
                Member member = caller(c.userId(), c.connection());
                boolean ready = member != null && floorOf(member).room == null;
                if (member != null && !ready)
                    reply(c.connection(), new WorldReply.Rejected(StudioEntryError.WRONG_PLACE));
                c.ready().complete(ready);
            }
            case WorldCommand.EnterStudio c -> enterStudio(c, now);
            case WorldCommand.VisitStudio c -> visitStudio(c, now);
            case WorldCommand.KickFromStudio c -> kick(c, now);
            case WorldCommand.KickPersisted c -> kickPersisted(c, now);
            case WorldCommand.LeaveStudio c -> leaveStudio(c, now);
            case WorldCommand.BeginStage c -> stages.beginStage(c, now);
            case WorldCommand.SetStudioSign c -> studioSign(c.studioId(), c.sign());
            case WorldCommand.EndStage c -> stages.endStage(c.studioId(), c.itemId(), now);
            case WorldCommand.TalkbackHold c -> stages.talkback(c, now);
            case WorldCommand.SetTalkbackEnabled c -> stages.setTalkback(c);
            case WorldCommand.Tick c -> tick(now);
            case WorldCommand.PeriodicCheck c -> periodicCheck(now);
        }
    }

    // --- commands

    private void join(WorldCommand.Join c, Instant now) {
        Member existing = members.get(c.userId());
        Set<ParticipantId> blocked = c.blocked();
        if (existing != null) {
            if (blocked != null) {
                replaceBlocks(c.userId(), blocked); // in this command: no grace expiry can come between (I1)
            }
            // Same connection: re-send. New connection: reconnect within the grace, or a second tab that replaced
            // the first (the adapter closes the old socket). Either way the same presence carries on.
            if (!c.connection().equals(existing.connection)) {
                leaveHearing(existing); // a new voice client: no pair state carries over (R19)
                stages.releaseHolder(existing, now);
            }
            existing.connection = c.connection();
            existing.disconnectedAt = null;
            existing.leaving = false;
            existing.disconnectedConnection = null;
            membershipChanged = true; // the audience copy carries connections (M5 P6)
            existing.budget = MoveBudget.empty(now);
            needsFreshAudibleSet(existing);
            if (!existing.presence.profile().equals(c.profile()) || existing.presence.away()) {
                existing.presence = existing.presence.withProfile(c.profile()).withAway(false);
                broadcast(floorOf(existing), new FloorEvent.PresenceUpdated(c.userId(), c.profile()));
            }
            FloorState at = floorOf(existing);
            StudioEntry studio = studioOf(at);
            reply(
                    c.connection(),
                    studio == null
                            ? new WorldReply.Snapshot(snapshot(at, c.userId()))
                            : new WorldReply.StudioEntered(studio.info(), snapshot(at, c.userId())));
            if (stages.isPerformer(existing)) stages.stageChanged(at);
            return;
        }
        if (members.size() >= settings.capacity()) {
            reply(c.connection(), new WorldReply.Rejected(WorldErrorCode.WORLD_FULL));
            return;
        }
        if (blocked != null) {
            replaceBlocks(c.userId(), blocked);
        }
        FloorState floor = entryFloor;
        Presence presence = new Presence(c.userId(), c.profile(), freeSpawn(floor), Facing.DOWN, false, null);
        Member member = new Member(presence, floor, c.connection(), now);
        members.put(c.userId(), member);
        floor.members.put(c.userId(), member);
        floorsChanged = true;
        membershipChanged = true; // M5 P6: the hall audience
        needsFreshAudibleSet(member);
        broadcast(floor, new FloorEvent.PresenceJoined(presence));
        reply(c.connection(), new WorldReply.Snapshot(snapshot(floor, c.userId())));
    }

    private void disconnect(WorldCommand.Disconnect c, Instant now) {
        Member member = members.get(c.userId());
        if (member == null
                || (!c.connection().equals(member.connection)
                        && !((c.leaving() || c.revoked()) && c.connection().equals(member.disconnectedConnection)))) {
            return; // unknown, or a connection that was already replaced
        }
        if (c.revoked()) {
            remove(member, LeaveReason.DISCONNECTED);
        } else if (c.leaving()) {
            startGrace(member, now, true);
        } else if (member.connection != null) {
            startGrace(member, now);
        }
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
        MoveVerdict verdict = validator.check(
                floor.map, current.position(), c.position(), budget, fromSeat, stages.isPerformer(member));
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
        if (from.room != null || !from.map.nearElevator(member.presence.position(), settings.elevatorMarginPx())) {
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
        floorsChanged = true;
        membershipChanged = true; // M5 P6: the hall audience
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
        if (stages.isPerformer(member)) return;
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

    /** Floors in number order; a floor's online count includes the people inside its studios (M4). */
    private void listFloors(WorldCommand.ListFloors c) {
        List<FloorSummary> list = new ArrayList<>();
        for (FloorState floor : floorsInOrder()) {
            int online = floor.members.size();
            for (FloorState room : rooms.values()) {
                StudioEntry studio = studioOf(room);
                if (studio != null && studio.info().floor().equals(floor.map.id())) {
                    online += room.members.size();
                }
            }
            list.add(new FloorSummary(floor.map.info(), online, slotsOf(floor)));
        }
        reply(
                c.connection(),
                new WorldReply.FloorList(
                        list,
                        directory.ids().stream()
                                .map(directory::get)
                                .filter(Objects::nonNull)
                                .filter(studio -> studio.info().kind() == StudioKind.PUBLIC)
                                .sorted(Comparator.comparingInt(
                                        studio -> studio.info().slot()))
                                .map(this::slotOf)
                                .toList()));
    }

    private void updateProfile(WorldCommand.UpdateProfile c) {
        Member member = members.get(c.userId());
        if (member == null || member.presence.profile().equals(c.profile())) {
            return;
        }
        member.presence = member.presence.withProfile(c.profile());
        broadcast(floorOf(member), new FloorEvent.PresenceUpdated(c.userId(), c.profile(), member.presence.away()));
    }

    private void tick(Instant now) {
        for (FloorState floor : spaces()) {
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
            stages.expireTalkback(now);
            recomputeAudibleSets();
        }
        hintFloorsChanged(now);
    }

    /**
     * Ruling R2: for each floor where something hearing depends on changed, the new set of every member; sent only
     * when it differs from the last one sent (or the member needs a fresh one).
     */
    private void recomputeAudibleSets() {
        // A studio room is its own hearing scope (M4): everyone in it hears everyone, nobody outside hears in.
        for (FloorState floor : spaces()) {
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
                Set<ParticipantId> peers = HearingRule.audibleOf(listener.id(), floor.pairs);
                Stage stage = stages.stageOf(floor);
                Set<ParticipantId> next = StageHearing.audible(listener.id(), peers, stage);
                Set<ParticipantId> allowed = StageHearing.allowed(listener.id(), peers, stage);
                if (!member.freshAudibleSet && next.equals(member.audible) && allowed.equals(member.allowed)) {
                    continue;
                }
                member.audible = next;
                member.allowed = allowed;
                member.freshAudibleSet = false;
                Set<ParticipantId> sameRoom = new HashSet<>();
                if (listener.room() != null) {
                    for (Hearer other : hearers) {
                        if (next.contains(other.id()) && listener.room().equals(other.room())) {
                            sameRoom.add(other.id());
                        }
                    }
                }
                pending.add(new AudibleSet(
                        member.presence.userId(),
                        connections.get(i),
                        next,
                        allowed,
                        sameRoom,
                        ++audibleVersion,
                        floor.map.id(),
                        floor.room));
            }
        }
    }

    private Hearer hearer(Member member) {
        ParticipantId id = member.presence.userId();
        RoomId room = member.floor.room;
        return new Hearer(id, member.presence.position(), room == null ? null : room.studioId());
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
            if (other != member && (other.audible.contains(id) || other.allowed.contains(id))) {
                other.freshAudibleSet = true;
            }
        }
        member.audible = Set.of();
        member.allowed = Set.of();
        floor.hearingChanged = true;
    }

    private void needsFreshAudibleSet(Member member) {
        member.freshAudibleSet = true;
        member.floor.hearingChanged = true;
    }

    /** M3 V5: answers where the asked-for people are; sends nothing. */
    private void locate(WorldCommand.Locate c) {
        Map<ParticipantId, Whereabouts> found = new HashMap<>();
        for (ParticipantId id : c.participants()) {
            Member member = members.get(id);
            if (member != null) {
                found.put(
                        id,
                        new Whereabouts(
                                member.floor.map.id(),
                                member.floor.room,
                                member.presence.position(),
                                member.connection != null,
                                member.presence.away(),
                                performing(member)));
            }
        }
        c.answer().complete(Map.copyOf(found));
    }

    /** M22 R20a: the floor/slot of the allocated studio whose live stage {@code member} holds. */
    private Whereabouts.@Nullable Performing performing(Member member) {
        RoomId room = member.floor.room;
        if (room == null || !stages.isPerformer(member)) return null;
        StudioEntry entry = directory.get(room.studioId());
        if (entry == null || entry.info().kind() != StudioKind.ALLOCATED) return null;
        return new Whereabouts.Performing(
                Integer.parseInt(entry.info().floor().value()), entry.info().slot());
    }

    // --- blocks (Ruling R4)

    private void setBlocks(WorldCommand.SetBlocks c) {
        if (members.containsKey(c.userId())) { // not in the world: their next Join brings them (no stale entries)
            replaceBlocks(c.userId(), c.blocked());
        }
    }

    private void replaceBlocks(ParticipantId user, Set<ParticipantId> next) {
        Set<ParticipantId> blocked = new HashSet<>(next);
        blocked.remove(user);
        Set<ParticipantId> before = blocked.isEmpty() ? blocksBy.remove(user) : blocksBy.put(user, blocked);
        Set<ParticipantId> touched = new HashSet<>(blocked);
        if (before != null) {
            touched.addAll(before);
        }
        blocksChanged(user, touched);
    }

    /** How many people the actor holds blocks for (tests: nobody outside the world is kept). */
    int blockersHeld() {
        return blocksBy.size();
    }

    private void addBlock(WorldCommand.AddBlock c) {
        if (c.blocker().equals(c.blocked()) || !members.containsKey(c.blocker())) {
            return; // a blocker not in the world: their next Join reads it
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
                    && !Duration.between(since, now)
                            .minus(member.leaving ? settings.leaveGrace() : settings.grace())
                            .isNegative()) {
                remove(member, LeaveReason.DISCONNECTED);
            }
        }
    }

    // --- studios (M4): directory, rooms, entry and exit

    private void loadDirectory(WorldCommand.LoadDirectory c, Instant now) {
        c.floors().forEach(this::ensureFloor);
        Set<String> kept = new HashSet<>();
        c.studios().forEach(entry -> kept.add(entry.studioId()));
        for (String id : directory.ids()) {
            if (!kept.contains(id)) {
                closeStudio(id, now);
            }
        }
        c.studios().forEach(entry -> studioChanged(entry, now));
    }

    private void studioChanged(StudioEntry next, Instant now) {
        StudioInfo info = next.info();
        if (info.kind() == StudioKind.ALLOCATED) {
            ensureFloor(info.floor());
            StudioEntry holder =
                    directory.allocatedAt(info.floor(), info.slot()).orElse(null);
            if (holder != null && !holder.studioId().equals(next.studioId())) {
                closeStudio(holder.studioId(), now); // its close never reached us: the slot has a new studio
            }
        }
        StudioEntry previous = directory.put(next);
        if (previous != null && previous.info().equals(info)) {
            return; // e.g. a new password: only the lock version moved
        }
        if (previous != null
                && !(previous.info().floor().equals(info.floor())
                        && previous.info().slot() == info.slot())) {
            slotEmptied(previous.info());
        }
        FloorState room = rooms.get(next.studioId());
        if (room != null && previous != null) {
            if (!previous.info().design().equals(info.design())) {
                redesignRoom(room, info.design(), now);
            }
            broadcast(room, new FloorEvent.StudioUpdated(info)); // locking keeps everyone inside
        }
        // Revision-only updates are room metadata, not corridor door changes.
        boolean revisionOnly = previous != null
                && previous.info()
                        .withAnnouncementsRevision(info.announcementsRevision())
                        .equals(info);
        if (!revisionOnly) slotChanged(next);
    }

    /** M18: one mailbox step, same room state/seq/membership and therefore the same voice and playback scope. */
    private void redesignRoom(FloorState room, String design, Instant now) {
        FloorMap next = maps.studio(design);
        room.map = next.withInfo(new FloorInfo(
                room.map.id(), room.map.info().number(), next.info().mapId()));
        WorldPoint spawn = room.map.spawns().getFirst();
        for (Member member : room.members.values()) {
            member.presence = member.presence.standing().movedTo(spawn, member.presence.facing(), false);
            member.budget = MoveBudget.empty(now);
            room.dirty.add(member);
        }
        room.hearingChanged = true;
        stages.relayout(room, now);
        for (Member member : room.members.values()) {
            if (member.connection != null) {
                reply(member.connection, new WorldReply.StudioRedesigned(snapshot(room, member.presence.userId())));
            }
        }
    }

    /** Everyone inside comes out at the door (CLOSED), the slot empties and the studio leaves the directory. */
    private void closeStudio(String studioId, Instant now) {
        StudioEntry entry = directory.get(studioId);
        if (entry == null) {
            return;
        }
        studioSign(studioId, NeonSign.OFF);
        neons.remove(studioId);
        directory.remove(studioId); // first, so the snapshots of those coming out already show the empty slot
        FloorState room = rooms.get(studioId);
        if (room != null) {
            for (Member member : List.copyOf(room.members.values())) {
                exitRoom(member, entry, StudioExitReason.CLOSED, now);
            }
        }
        slotEmptied(entry.info());
    }

    /** Adds floor {@code id} (2 and up) from the floor template. Floors are never removed. */
    private void ensureFloor(FloorId id) {
        if (floors.containsKey(id)) {
            return;
        }
        int number;
        try {
            number = Integer.parseInt(id.value());
        } catch (NumberFormatException e) {
            LOG.log(System.Logger.Level.WARNING, "Ignoring floor with a non-numeric id " + id);
            return;
        }
        if (number < 2) {
            LOG.log(System.Logger.Level.WARNING, "Ignoring floor " + id + ": floor 1 is the hall");
            return;
        }
        FloorMap template = maps.floorTemplate();
        floors.put(
                id,
                new FloorState(
                        template.withInfo(
                                new FloorInfo(id, number, template.info().mapId())),
                        null));
        floorsChanged = true;
    }

    private void enterStudio(WorldCommand.EnterStudio c, Instant now) {
        Member member = caller(c.userId(), c.connection());
        if (member == null) {
            return;
        }
        FloorState from = floorOf(member);
        if (from.room != null) {
            reply(c.connection(), new WorldReply.Rejected(StudioEntryError.WRONG_PLACE));
            return;
        }
        StudioEntry entry = directory.get(c.studioId());
        if (entry == null) {
            reply(c.connection(), new WorldReply.Rejected(StudioEntryError.UNKNOWN_STUDIO));
            return;
        }
        StudioInfo info = entry.info();
        Door door = from.map.id().equals(info.floor())
                ? from.map.door(info.doorTarget()).orElse(null)
                : null;
        if (door == null || !door.reaches(member.presence.position(), StudioEntryRules.DOOR_REACH_PX)) {
            reply(c.connection(), new WorldReply.Rejected(StudioEntryError.TOO_FAR_FROM_DOOR));
            return;
        }
        admitStudio(member, c.connection(), entry, c.grant(), now);
    }

    private void visitStudio(WorldCommand.VisitStudio c, Instant now) {
        Member member = caller(c.userId(), c.connection());
        if (member == null) return;
        StudioEntry entry = directory.get(c.studioId());
        if (entry == null) {
            reply(c.connection(), new WorldReply.Rejected(StudioEntryError.UNKNOWN_STUDIO));
            return;
        }
        if (member.floor.room != null && member.floor.room.studioId().equals(c.studioId())) {
            // The client closes its visit UI on StudioEntered, including an idempotent same-room visit.
            reply(c.connection(), new WorldReply.StudioEntered(entry.info(), snapshot(member.floor, c.userId())));
            return;
        }
        admitStudio(member, c.connection(), entry, c.grant(), now);
    }

    private void admitStudio(
            Member member,
            ConnectionId connection,
            StudioEntry entry,
            com.jeeklee.loft.world.application.dto.EntryGrant grant,
            Instant now) {
        StudioInfo info = entry.info();
        ParticipantId userId = member.presence.userId();
        if (grant instanceof com.jeeklee.loft.world.application.dto.EntryGrant.Banned ban) {
            reply(connection, new WorldReply.Rejected(StudioEntryError.ENTRY_BANNED, ban.retryAfterMinutes()));
            return;
        }
        FloorState open = rooms.get(entry.studioId());
        if (open != null && open.members.size() >= StudioEntryRules.CAPACITY) {
            reply(connection, new WorldReply.Rejected(StudioEntryError.STUDIO_FULL));
            return;
        }
        StudioEntryError locked = StudioEntryRules.lockRefusal(entry, userId, grant);
        if (locked != null) {
            reply(connection, new WorldReply.Rejected(locked));
            return;
        }
        // Validate everything before detaching: refusals leave the member exactly where they were.
        FloorState from = floorOf(member);
        StudioEntry previous = studioOf(from);
        departSpace(member);
        if (previous != null) slotChanged(previous);
        FloorState room = openRoom(entry, Objects.requireNonNull(floors.get(info.floor()), "studio floor"));
        member.presence = member.presence.arrivedAt(freeSpawn(room));
        member.floor = room;
        member.roomVisit++;
        member.budget = MoveBudget.empty(now);
        room.members.put(userId, member);
        needsFreshAudibleSet(member);
        broadcast(room, new FloorEvent.PresenceJoined(member.presence));
        reply(connection, new WorldReply.StudioEntered(info, snapshot(room, userId)));
        membershipChanged = true;
        slotChanged(entry);
    }

    private void kick(WorldCommand.KickFromStudio c, Instant now) {
        Member owner = caller(c.userId(), c.connection());
        if (owner == null) return;
        if (c.banMinutes() != 0 && c.banMinutes() != 10 && c.banMinutes() != 30 && c.banMinutes() != 60) {
            reply(c.connection(), new WorldReply.Rejected(StudioEntryError.INVALID_BAN_MINUTES));
            return;
        }
        FloorState room = floorOf(owner);
        StudioEntry studio = studioOf(room);
        Member target = members.get(c.target());
        if (studio == null
                || studio.info().kind() != com.jeeklee.loft.world.domain.model.studio.StudioKind.ALLOCATED
                || !studio.info().ownedBy(c.userId())
                || c.userId().equals(c.target())
                || target == null
                || floorOf(target) != room
                || pendingKicks.containsKey(c.target())) {
            reply(c.connection(), new WorldReply.Rejected(StudioEntryError.INVALID_KICK));
            return;
        }
        if (!owner.kickLimit.tryAcquire(now)) {
            reply(c.connection(), new WorldReply.Rejected(StudioEntryError.KICK_RATE_LIMITED));
            return;
        }
        if (c.banMinutes() == 0) {
            exitRoom(target, studio, StudioExitReason.KICKED, now, 0);
            slotChanged(studio);
            reply(c.connection(), new WorldReply.KickResult(c.target().value()));
            return;
        }
        long attempt = ++kickAttempt;
        pendingKicks.put(c.target(), new PendingKick(attempt, target, room, target.roomVisit));
        try {
            bans.ban(studio.studioId(), c.target(), c.banMinutes())
                    .whenComplete((until, error) -> tell(new WorldCommand.KickPersisted(
                            c,
                            studio.studioId(),
                            attempt,
                            until == null ? 0 : until.toEpochMilli(),
                            error == null && until != null)));
        } catch (RuntimeException e) {
            tell(new WorldCommand.KickPersisted(c, studio.studioId(), attempt, 0, false));
        }
    }

    private void kickPersisted(WorldCommand.KickPersisted c, Instant now) {
        var request = c.request();
        PendingKick pending = pendingKicks.get(request.target());
        if (pending == null || pending.attempt() != c.attempt()) return;
        pendingKicks.remove(request.target());
        Member owner = caller(request.userId(), request.connection());
        if (owner == null) return;
        StudioEntry studio = studioOf(floorOf(owner));
        Member target = members.get(request.target());
        if (!c.success()
                || studio == null
                || !studio.studioId().equals(c.studioId())
                || !studio.info().ownedBy(request.userId())
                || target != pending.target()
                || target.roomVisit != pending.visit()
                || floorOf(target) != pending.room()
                || floorOf(owner) != pending.room()) {
            reply(request.connection(), new WorldReply.Rejected(StudioEntryError.INVALID_KICK));
            return;
        }
        exitRoom(target, studio, StudioExitReason.KICKED, now, c.banUntilMs());
        slotChanged(studio);
        reply(request.connection(), new WorldReply.KickResult(request.target().value()));
    }

    private void leaveStudio(WorldCommand.LeaveStudio c, Instant now) {
        Member member = caller(c.userId(), c.connection());
        if (member == null) {
            return;
        }
        FloorState room = floorOf(member);
        StudioEntry entry = studioOf(room);
        if (entry == null) {
            reply(c.connection(), new WorldReply.Rejected(StudioEntryError.WRONG_PLACE));
            return;
        }
        Door exit = room.map.door("exit").orElse(null);
        if (exit == null || !exit.reaches(member.presence.position(), StudioEntryRules.DOOR_REACH_PX)) {
            reply(c.connection(), new WorldReply.Rejected(StudioEntryError.TOO_FAR_FROM_DOOR));
            return;
        }
        exitRoom(member, entry, StudioExitReason.LEFT, now);
        slotChanged(entry);
    }

    /**
     * Moves {@code member} from its room to the studio's door on the studio's floor: the door's centre cell, standing,
     * facing down (also for someone in the grace, who gets no reply). The room empties itself when last.
     */
    private void exitRoom(Member member, StudioEntry studio, StudioExitReason reason, Instant now) {
        exitRoom(member, studio, reason, now, 0);
    }

    private void exitRoom(Member member, StudioEntry studio, StudioExitReason reason, Instant now, long banUntilMs) {
        ParticipantId userId = member.presence.userId();
        FloorState floor = Objects.requireNonNull(floors.get(studio.info().floor()), "studio floor");
        departSpace(member);
        WorldPoint out = floor.map
                .door(studio.info().doorTarget())
                .map(door -> door.centreCell(floor.map.tileSize()))
                .orElseGet(() -> freeSpawn(floor));
        member.presence = member.presence.arrivedAt(out);
        member.floor = floor;
        member.budget = MoveBudget.empty(now);
        floor.members.put(userId, member);
        needsFreshAudibleSet(member);
        broadcast(floor, new FloorEvent.PresenceJoined(member.presence));
        ConnectionId connection = member.connection;
        if (connection != null) {
            reply(
                    connection,
                    new WorldReply.StudioExited(studio.studioId(), reason, snapshot(floor, userId), banUntilMs));
        }
        membershipChanged = true;
        floorsChanged = true;
    }

    /** Shared by normal room exits and direct visits; no destination or intermediate baseline is emitted here. */
    private void departSpace(Member member) {
        ParticipantId userId = member.presence.userId();
        FloorState from = floorOf(member);
        stages.stageDeparted(member);
        broadcast(from, new FloorEvent.PresenceLeft(userId, LeaveReason.FLOOR_CHANGED));
        leaveHearing(member);
        from.members.remove(userId);
        from.dirty.remove(member);
        dropIfEmpty(from);
    }

    /** Someone left {@code room} for good (left the world, grace expired): drop it if empty, update the door. */
    private void roomLeft(FloorState room) {
        membershipChanged = true;
        StudioEntry studio = studioOf(room);
        dropIfEmpty(room);
        if (studio != null) {
            slotChanged(studio);
        }
    }

    private FloorState openRoom(StudioEntry studio, FloorState floor) {
        FloorState room = rooms.get(studio.studioId());
        if (room == null) {
            FloorMap map = maps.studio(studio.info().design());
            FloorInfo info = new FloorInfo(
                    floor.map.id(), floor.map.info().number(), map.info().mapId());
            room = new FloorState(map.withInfo(info), new RoomId(studio.studioId()));
            room.seq = roomRegistry.seqOf(studio.studioId()); // monotonic across emptying and reopening
            rooms.put(studio.studioId(), room);
        }
        return room;
    }

    private void dropIfEmpty(FloorState room) {
        RoomId id = room.room;
        if (id != null && room.members.isEmpty() && rooms.remove(id.studioId(), room)) {
            roomRegistry.remember(id.studioId(), room.seq);
        }
    }

    /** The studio of a room, or null for a floor. */
    private @Nullable StudioEntry studioOf(FloorState space) {
        return space.room == null ? null : directory.get(space.room.studioId());
    }

    /** The door's state on its floor changed (allocation, name, lock, head count): SlotUpdated on that floor. */
    private void slotChanged(StudioEntry studio) {
        floorsChanged = true;
        FloorState floor = slotFloor(studio.info());
        if (floor != null) {
            broadcast(floor, new FloorEvent.SlotUpdated(slotOf(studio)));
        }
    }

    private void slotEmptied(StudioInfo studio) {
        floorsChanged = true;
        FloorState floor = slotFloor(studio);
        if (floor != null) {
            broadcast(floor, new FloorEvent.SlotUpdated(StudioSlot.empty(studio.slot())));
        }
    }

    /** The floor showing the studio's door as a slot: allocated studios only (the hall shows no slots). */
    private @Nullable FloorState slotFloor(StudioInfo studio) {
        if (studio.kind() != StudioKind.ALLOCATED) {
            return null;
        }
        FloorState floor = floors.get(studio.floor());
        return floor != null && studio.slot() <= floor.map.studioSlots() ? floor : null;
    }

    private StudioSlot slotOf(StudioEntry studio) {
        StudioInfo info = studio.info();
        FloorState room = rooms.get(studio.studioId());
        return new StudioSlot(
                info.locked() ? StudioSlotState.LOCKED : StudioSlotState.OCCUPIED,
                info.name(),
                info.slot(),
                info.studioId(),
                room == null ? 0 : room.members.size(),
                info.plateColor(),
                info.intro(),
                info.photoVersion());
    }

    /** The floor's doors in slot order (empty for the hall and for rooms). */
    private List<StudioSlot> slotsOf(FloorState floor) {
        List<StudioSlot> slots = new ArrayList<>();
        for (int slot = 1; slot <= floor.map.studioSlots(); slot++) {
            int n = slot;
            slots.add(directory
                    .allocatedAt(floor.map.id(), slot)
                    .map(this::slotOf)
                    .orElseGet(() -> StudioSlot.empty(n)));
        }
        return slots;
    }

    /**
     * At most one FloorsChanged hint per {@code FLOORS_HINT_PERIOD}, to everyone connected, after anything the
     * elevator list shows changed (floors, slots, head counts).
     */
    private void hintFloorsChanged(Instant now) {
        if (!floorsChanged
                || (lastFloorsHint != null
                        && Duration.between(lastFloorsHint, now).compareTo(FLOORS_HINT_PERIOD) < 0)) {
            return;
        }
        floorsChanged = false;
        lastFloorsHint = now;
        for (Member member : members.values()) {
            ConnectionId connection = member.connection;
            if (connection != null) {
                reply(connection, new WorldReply.FloorsChanged());
            }
        }
    }

    private void publishMembership() {
        Map<ParticipantId, AudienceSpace> spaces = new LinkedHashMap<>();
        Map<ParticipantId, ConnectionId> live = new HashMap<>();
        FloorState hall = floors.get(maps.hall().id());
        if (hall != null) {
            hall.members.forEach((id, member) -> spaces.put(id, AudienceSpace.HALL));
        }
        for (FloorState room : rooms.values()) {
            AudienceSpace.Room space = new AudienceSpace.Room(Objects.requireNonNull(room.room));
            room.members.forEach((id, member) -> spaces.put(id, space));
        }
        for (ParticipantId id : spaces.keySet()) {
            Member member = members.get(id);
            if (member != null && member.connection != null) {
                live.put(id, member.connection);
            }
        }
        roomRegistry.publish(spaces, live);
    }

    private List<FloorState> floorsInOrder() {
        List<FloorState> ordered = new ArrayList<>(floors.values());
        ordered.sort(Comparator.comparingInt(f -> f.map.info().number()));
        return ordered;
    }

    /** Every floor, then every open room. */
    private List<FloorState> spaces() {
        List<FloorState> all = new ArrayList<>(floors.size() + rooms.size());
        all.addAll(floors.values());
        all.addAll(rooms.values());
        return all;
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

    private void changeAway(Member member, boolean away) {
        if (member.presence.away() == away) return;
        member.presence = member.presence.withAway(away);
        broadcast(
                member.floor,
                new FloorEvent.PresenceUpdated(member.presence.userId(), member.presence.profile(), away));
    }

    private void startGrace(Member member, Instant now) {
        startGrace(member, now, false);
    }

    private void startGrace(Member member, Instant now, boolean leaving) {
        leaveHearing(member);
        if (member.connection != null) member.disconnectedConnection = member.connection;
        member.connection = null;
        if (member.disconnectedAt == null) member.disconnectedAt = now;
        member.leaving = leaving;
        changeAway(member, !leaving);
        stages.stageDisconnected(member, now);
        membershipChanged = true; // M5 P6: no live connection in the audience copy
        if (member.presence.moving()) {
            member.presence = member.presence.stopped();
            member.floor.dirty.add(member);
        }
    }

    private void remove(Member member, LeaveReason reason) {
        ParticipantId userId = member.presence.userId();
        FloorState floor = floorOf(member);
        stages.stageDeparted(member);
        leaveHearing(member);
        floor.members.remove(userId);
        floor.dirty.remove(member);
        members.remove(userId);
        blocksBy.remove(userId); // re-sent with the next Join (SetBlocks); others' blocks of them stay
        broadcast(floor, new FloorEvent.PresenceLeft(userId, reason));
        floorsChanged = true;
        membershipChanged = true; // M5 P6: the hall audience too
        if (floor.room != null) {
            roomLeft(floor);
        }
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
        StudioEntry studio = studioOf(floor);
        return new FloorSnapshot(
                floor.seq,
                self,
                floor.map.info(),
                presences,
                floor.room == null ? slotsOf(floor) : List.of(),
                studio == null ? null : studio.info(),
                floor.room == null ? neonsOn(floor.map.id()) : List.of());
    }

    private FloorId doorFloor(StudioEntry studio) {
        return studio.info().kind() == StudioKind.PUBLIC
                ? maps.hall().id()
                : studio.info().floor();
    }

    private void studioSign(String id, NeonSign sign) {
        StudioEntry studio = directory.get(id);
        if (!studioNeonEnabled || studio == null) return;
        var before = neons.getOrDefault(id, NeonSign.OFF);
        if (before == sign) return;
        if (sign == NeonSign.OFF) neons.remove(id);
        else neons.put(id, sign);
        FloorState floor = floors.get(doorFloor(studio));
        if (floor != null) broadcast(floor, new FloorEvent.StudioNeonChanged(new StudioNeon(id, sign)));
    }

    private List<StudioNeon> neonsOn(FloorId floor) {
        if (!studioNeonEnabled) return List.of();
        return neons.entrySet().stream()
                .filter(e -> {
                    StudioEntry studio = directory.get(e.getKey());
                    return studio != null && doorFloor(studio).equals(floor);
                })
                .map(e -> new StudioNeon(e.getKey(), e.getValue()))
                .toList();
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
        pending.add(new FloorBroadcast(floor.map.id(), floor.seq, event, recipients, Set.of(), floor.room));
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
        pending.add(new FloorBroadcast(floor.map.id(), 0, event, recipients, excluded, floor.room));
    }

    private void reply(ConnectionId connection, WorldReply reply) {
        pending.add(new Addressed(connection, reply));
        FloorSnapshot baseline = switch (reply) {
            case WorldReply.StudioEntered e -> e.snapshot();
            case WorldReply.Snapshot e -> e.snapshot();
            default -> null;
        };
        if (baseline != null && baseline.studio() != null) {
            FloorState room = rooms.get(baseline.studio().studioId());
            if (room != null) stages.baseline(room, connection);
        }
    }

    private record Addressed(ConnectionId to, WorldReply reply) {}

    /**
     * Per-floor state: its seq, members in arrival order, and who moved since the last tick. A studio room ({@code room}
     * set, M4) is the same machinery with its own scope and seq.
     */
    static final class FloorState {
        FloorMap map;
        final @Nullable RoomId room;
        long seq;
        final Map<ParticipantId, Member> members = new LinkedHashMap<>();
        final Set<Member> dirty = new LinkedHashSet<>();
        /** Something hearing depends on changed since the last audible-set recompute. */
        boolean hearingChanged;
        /** The pairs connected at the last recompute (R18: the hysteresis is per unordered pair, not per listener). */
        Set<HearingPair> pairs = Set.of();

        FloorState(FloorMap map, @Nullable RoomId room) {
            this.map = map;
            this.room = room;
        }
    }

    /** One person in the world: the presence others see plus what only the actor needs. */
    final class Member {
        Presence presence;
        FloorState floor;
        /** Null while in the disconnect grace. */
        @Nullable
        ConnectionId connection;

        @Nullable
        Instant disconnectedAt;

        boolean leaving;

        /** Retained so a late close callback can refine only its own disconnect grace. */
        @Nullable
        ConnectionId disconnectedConnection;

        /** Distance this member may still move (token bucket, R28); emptied whenever the server places the avatar. */
        MoveBudget budget;

        long roomVisit;
        final SlidingWindowRateLimiter kickLimit = new SlidingWindowRateLimiter(10, Duration.ofMinutes(1));
        final SlidingWindowRateLimiter chatLimit;
        final SlidingWindowRateLimiter emoteLimit;
        /** Sit and stand together (each broadcasts a SitState). */
        final SlidingWindowRateLimiter sitLimit;

        final SlidingWindowRateLimiter elevatorLimit;

        /** The last audible set sent for this member (change detection only; the hysteresis is the floor's pairs). */
        Set<ParticipantId> audible = Set.of();

        Set<ParticipantId> allowed = Set.of();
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
