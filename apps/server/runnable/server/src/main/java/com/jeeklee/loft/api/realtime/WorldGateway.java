package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.gathering.application.service.GatheringService;
import com.jeeklee.loft.identity.application.event.AvatarChangedEvent;
import com.jeeklee.loft.identity.application.event.NicknameChangedEvent;
import com.jeeklee.loft.identity.application.event.UserDeletedEvent;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.protocol.v1.ClientMessage;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.social.application.port.FriendVisits;
import com.jeeklee.loft.world.application.command.EntryGrant;
import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.application.port.OwnStudios;
import com.jeeklee.loft.world.application.port.ParticipantProfiles;
import com.jeeklee.loft.world.application.port.StudioPasswords;
import com.jeeklee.loft.world.domain.event.WorldReply;
import com.jeeklee.loft.world.domain.exception.WorldErrorCode;
import com.jeeklee.loft.world.domain.model.presence.ConnectionId;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.presence.Profile;
import java.time.Clock;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;

/**
 * Sockets ↔ the world actor. Decodes client commands and tells them to the actor (it never reads world state), routes
 * identity changes into it, and keeps <b>one socket per user</b> in the world.
 *
 * <p><b>One socket = one presence (Review Focus "탭 두 개 → 아바타 하나").</b> When a user joins from a socket while
 * another socket of theirs is the joined one, the old socket is closed with {@link RealtimeConnections#REPLACED}
 * (4409) and the actor's {@code Join} re-binds the existing presence to the new connection in one step: no grace, no
 * PresenceLeft/Joined for anyone. The old socket's close is then not a {@code Disconnect} (it is no longer the user's
 * current connection), and until the re-bind it counts as alive for the periodic check ({@link
 * WorldOutbound#replace}). Recording the current connection and telling the {@code Join} happen under the same
 * per-user lock, so the actor sees joins in the order they were recorded.
 *
 * <p><b>Flood control (final review I1, Ruling R34).</b> Every frame first spends from the socket's {@link
 * InboundBudget} ({@link #admit}, before decoding): over it the frame is dropped with one {@code WLD-004} per second,
 * and a socket that stays over it is closed with 1008. {@code JoinWorld} (a profile read here and a whole-floor
 * Snapshot from the actor) is limited to {@value #JOINS_PER_SECOND} per second per socket, checked before the read.
 * Other commands from a socket that is not the user's joined one are answered {@code WLD-002} here and never reach the
 * actor; an over-long chat is answered {@code WLD-003} here. A client command the actor's full mailbox refuses ({@link
 * WorldRuntime#offer}) closes its socket with 1013.
 *
 * <p><b>Leaving.</b> An unexpectedly closed current socket (network drop) is a {@code Disconnect}:
 * the presence stays for the grace and then leaves (DISCONNECTED). LEAVING keeps a short silent grace; login revocation removes it at once
 * (DISCONNECTED). A deleted account leaves at once (REMOVED).
 */
@Slf4j
@Component
public class WorldGateway implements DisposableBean {

    /** RequestSnapshot and ListFloors per socket per second (M4; the client asks again only after 3 s). */
    static final int QUERIES_PER_SECOND = 2;

    /** JoinWorld per socket per second (R34): a client joins once per socket, and again only after WLD-001. */
    static final int JOINS_PER_SECOND = 1;

    private final WorldRuntime world;
    private final WorldOutbound outbound;
    private final WorldMessages messages;
    private final ParticipantProfiles profiles;
    private final WorldBlocks blocks;
    private final RealtimeConnections connections;
    private final SocketCommandThrottle queries;
    private final SocketCommandThrottle joins;
    private final InboundBudget inbound;
    private final StudioEntryRequests studioEntries;
    private final FriendVisits friendVisits;
    private final OwnStudios ownStudios;
    private @Nullable GatheringService gatherings;
    private boolean gatheringsEnabled;

    @Autowired
    void gatheringVisits(
            com.jeeklee.loft.gathering.application.service.GatheringService gatherings,
            com.jeeklee.loft.api.config.FeatureProperties features) {
        this.gatherings = gatherings;
        this.gatheringsEnabled = features.studioEvents();
    }

    /**
     * The connection each user joined with (or is joining with). A join the actor refuses for capacity is removed
     * again ({@link #joinRefused}), so a refused tab is never "the user's tab" for a later 4409.
     */
    private final Map<ParticipantId, ConnectionId> current = new ConcurrentHashMap<>();
    /** Users whose profile changed after a join read it (see {@link #join}). */
    private final Set<ParticipantId> profileChanged = ConcurrentHashMap.newKeySet();

    /** Without studio passwords or moderation (tests): every password check grants nothing, nobody blocked anyone. */
    WorldGateway(
            WorldRuntime world,
            ParticipantProfiles profiles,
            RealtimeConnections connections,
            RealtimeProperties properties,
            Clock clock) {
        this(world, profiles, (studio, user, password) -> EntryGrant.NONE, connections, properties, clock);
    }

    /** Without moderation (tests): nobody blocked anyone. */
    WorldGateway(
            WorldRuntime world,
            ParticipantProfiles profiles,
            StudioPasswords passwords,
            RealtimeConnections connections,
            RealtimeProperties properties,
            Clock clock) {
        this(world, profiles, passwords, new WorldBlocks(world, user -> Set.of()), connections, properties, clock);
    }

    /** Without studio passwords (tests): every password check grants nothing. */
    WorldGateway(
            WorldRuntime world,
            ParticipantProfiles profiles,
            WorldBlocks blocks,
            RealtimeConnections connections,
            RealtimeProperties properties,
            Clock clock) {
        this(world, profiles, (studio, user, password) -> EntryGrant.NONE, blocks, connections, properties, clock);
    }

    public WorldGateway(
            WorldRuntime world,
            ParticipantProfiles profiles,
            StudioPasswords passwords,
            WorldBlocks blocks,
            RealtimeConnections connections,
            RealtimeProperties properties,
            Clock clock) {
        this(
                world,
                profiles,
                passwords,
                blocks,
                connections,
                properties,
                clock,
                (me, friend) -> new FriendVisits.Refused(FriendVisits.Refusal.NOT_FRIEND));
    }

    public WorldGateway(
            WorldRuntime world,
            ParticipantProfiles profiles,
            StudioPasswords passwords,
            WorldBlocks blocks,
            RealtimeConnections connections,
            RealtimeProperties properties,
            Clock clock,
            FriendVisits friendVisits) {
        this(
                world,
                profiles,
                passwords,
                blocks,
                connections,
                properties,
                clock,
                friendVisits,
                owner -> java.util.Optional.empty());
    }

    @Autowired
    public WorldGateway(
            WorldRuntime world,
            ParticipantProfiles profiles,
            StudioPasswords passwords,
            WorldBlocks blocks,
            RealtimeConnections connections,
            RealtimeProperties properties,
            Clock clock,
            FriendVisits friendVisits,
            OwnStudios ownStudios) {
        this.ownStudios = ownStudios;
        this.friendVisits = friendVisits;
        this.studioEntries = new StudioEntryRequests(passwords);
        this.world = world;
        this.blocks = blocks;
        this.outbound = world.outbound();
        this.messages = world.messages();
        this.profiles = profiles;
        this.connections = connections;
        this.queries = new SocketCommandThrottle(QUERIES_PER_SECOND, clock);
        this.joins = new SocketCommandThrottle(JOINS_PER_SECOND, clock);
        this.inbound = new InboundBudget(
                properties.inboundFramesPerSecond(),
                properties.inboundBurst(),
                properties.inboundAbuseCloseAfter(),
                clock);
        world.onJoinRefused(this::joinRefused);
    }

    /** A socket passed the login checks: it can receive world messages from now on. */
    public void opened(WebSocketSession socket) {
        ParticipantId user = participant(socket);
        if (user != null) {
            outbound.open(socket, user);
        }
    }

    /** The socket closed (any reason). Only the user's current connection disconnects the presence. */
    public void closed(WebSocketSession socket) {
        closed(socket, false, false);
    }

    /** Intentional page exit uses leave grace; login revocation frees membership immediately. */
    public void closed(WebSocketSession socket, boolean leaving, boolean revoked) {
        ConnectionId connection = new ConnectionId(socket.getId());
        outbound.closed(connection);
        queries.forget(socket.getId());
        joins.forget(socket.getId());
        inbound.forget(socket.getId());
        studioEntries.forget(connection);
        ParticipantId user = participant(socket);
        if (user == null) {
            return;
        }
        current.computeIfPresent(user, (id, joined) -> {
            if (!joined.equals(connection)) {
                return joined; // replaced by another tab: not a disconnect
            }
            world.tell(new WorldCommand.Disconnect(id, connection, leaving, revoked));
            return null;
        });
    }

    /**
     * Spends one frame of the socket's inbound budget; false when the frame must be dropped undecoded (R34). Called for
     * every frame before it is decoded, Ping and invalid frames included.
     */
    public boolean admit(WebSocketSession socket) {
        switch (inbound.admit(socket.getId())) {
            case ACCEPT -> {
                return true;
            }
            case DROP -> {
                return false;
            }
            case DROP_AND_NOTIFY -> {
                outbound.direct(new ConnectionId(socket.getId()), messages.error(WorldErrorCode.RATE_LIMITED));
                return false;
            }
            case CLOSE -> {
                log.warn("Realtime session {} kept flooding: closed", socket.getId());
                connections.close(socket, RealtimeConnections.FLOODING);
                return false;
            }
        }
        return false;
    }

    /** A decoded client message other than Ping. */
    public void handle(WebSocketSession socket, ClientMessage message) {
        ParticipantId user = participant(socket);
        if (user == null) {
            connections.close(socket); // every /ws socket is bound at the handshake; this one lost it
            return;
        }
        ConnectionId connection = new ConnectionId(socket.getId());
        ClientMessage.BodyCase kind = message.getBodyCase();
        if (kind == ClientMessage.BodyCase.JOIN_WORLD) {
            if (!joins.tryAcquire(socket.getId(), kind)) {
                outbound.direct(connection, messages.error(WorldErrorCode.RATE_LIMITED));
                return;
            }
            join(socket, user, connection);
            return;
        }
        if (kind == ClientMessage.BodyCase.VISIT_GATHERING_STUDIO && !gatheringsEnabled) {
            outbound.direct(connection, ServerMessages.error(CommonErrorCode.INVALID_REQUEST));
            return;
        }
        if ((kind == ClientMessage.BodyCase.TALKBACK_HOLD || kind == ClientMessage.BodyCase.SET_TALKBACK_ENABLED)
                && !connection.equals(current.get(user))) return;
        if (!connection.equals(current.get(user))) {
            // Not joined (never, refused for capacity, or replaced by another tab): the actor would only refuse it.
            outbound.reply(connection, new WorldReply.Rejected(WorldErrorCode.NOT_JOINED));
            return;
        }
        if ((kind == ClientMessage.BodyCase.REQUEST_SNAPSHOT || kind == ClientMessage.BodyCase.LIST_FLOORS)
                && !queries.tryAcquire(socket.getId(), kind)) {
            outbound.direct(connection, messages.error(WorldErrorCode.RATE_LIMITED));
            return;
        }
        if (kind == ClientMessage.BodyCase.ENTER_STUDIO) {
            // M4 S5: a password is checked off the actor first.
            studioEntries.enter(
                    user,
                    connection,
                    message.getEnterStudio(),
                    command -> send(socket, command),
                    () -> outbound.direct(connection, messages.error(WorldErrorCode.RATE_LIMITED)));
            return;
        }
        if (kind == ClientMessage.BodyCase.VISIT_GATHERING_STUDIO) {
            var gatheringService = gatherings;
            if (!gatheringsEnabled || gatheringService == null) {
                outbound.direct(connection, ServerMessages.error(CommonErrorCode.INVALID_REQUEST));
                return;
            }
            studioEntries.visitGathering(
                    user,
                    connection,
                    message.getVisitGatheringStudio().getGatheringId(),
                    gatheringService,
                    command -> send(socket, command),
                    error -> outbound.direct(connection, ServerMessages.error(error)),
                    () -> outbound.direct(connection, messages.error(WorldErrorCode.RATE_LIMITED)));
            return;
        }
        if (kind == ClientMessage.BodyCase.VISIT_OWN_STUDIO) {
            studioEntries.visitOwn(
                    user,
                    connection,
                    ownStudios,
                    command -> send(socket, command),
                    error -> outbound.direct(connection, ServerMessages.error(error)),
                    () -> outbound.direct(connection, messages.error(WorldErrorCode.RATE_LIMITED)));
            return;
        }
        if (kind == ClientMessage.BodyCase.VISIT_FRIEND_STUDIO) {
            studioEntries.visit(
                    user,
                    connection,
                    message.getVisitFriendStudio(),
                    friendVisits,
                    command -> send(socket, command),
                    error -> outbound.direct(connection, ServerMessages.error(error)),
                    () -> outbound.direct(connection, messages.error(WorldErrorCode.RATE_LIMITED)));
            return;
        }
        WorldMessages.Decoded decoded = WorldMessages.decode(message, user, connection);
        if (decoded.command() != null) {
            send(socket, decoded.command());
        } else if (decoded.error() != null) {
            outbound.direct(connection, messages.error(decoded.error()));
        }
    }

    /**
     * Joins with the profile and the blocks read here (database reads: on the socket's thread, never on the actor).
     * The blocks go inside the {@code Join} ({@link WorldBlocks}, M3 V5); if they cannot be read the socket is closed
     * rather than joined without them (the client reconnects). A nickname or
     * avatar change that commits after that read would reach the actor as an {@code UpdateProfile} while the user is
     * not in the world yet, and be ignored (M5): {@link #updateProfile} marks the user first, and a mark seen after
     * the {@code Join} was told sends the fresh profile behind it. Marks set later are followed by their own {@code
     * UpdateProfile}, which then arrives after the {@code Join}.
     */
    private void join(WebSocketSession socket, ParticipantId user, ConnectionId connection) {
        profileChanged.remove(user);
        Profile profile = profiles.find(user).orElse(null);
        if (profile == null) {
            log.info("Realtime session {} joined without an onboarded account", socket.getId());
            connections.close(socket);
            return;
        }
        WorldBlocks.Read blocked;
        try {
            blocked = blocks.read(user);
        } catch (RuntimeException e) {
            log.warn("Realtime session {} could not read its blocks; closed instead of joining", socket.getId(), e);
            connections.close(socket, CloseStatus.SERVER_ERROR);
            return;
        }
        current.compute(user, (id, previous) -> {
            if (previous != null && !previous.equals(connection)) {
                outbound.replace(previous, connection);
                WebSocketSession old = outbound.socket(previous);
                if (old != null) {
                    connections.close(old, RealtimeConnections.REPLACED);
                }
            }
            // The blocks travel in the Join (one mailbox entry, review V5 I1): no bubble from someone they blocked
            // reaches them, and no grace expiry can come between (R8).
            if (!world.offer(new WorldCommand.Join(id, profile, connection, blocked.blocked()))) {
                overloaded(socket);
            }
            return connection;
        });
        try {
            blocks.afterJoin(user, blocked);
        } catch (RuntimeException e) {
            // Joined with a read a block event overtook: without the re-read the stale set would stay. Fail closed.
            log.warn("Realtime session {} could not re-read its blocks; closed", socket.getId(), e);
            connections.close(socket, CloseStatus.SERVER_ERROR);
            return;
        }
        if (profileChanged.remove(user)) {
            profiles.find(user).ifPresent(fresh -> world.tell(new WorldCommand.UpdateProfile(user, fresh)));
        }
    }

    /** A client command to the actor; a full mailbox refuses it and closes the socket it came from (R34). */
    private void send(WebSocketSession socket, WorldCommand command) {
        if (!world.offer(command)) {
            overloaded(socket);
        }
    }

    private void overloaded(WebSocketSession socket) {
        log.warn("World mailbox full: refused a command from realtime session {} and closed it", socket.getId());
        connections.close(socket, RealtimeConnections.OVERLOADED);
    }

    /** The actor refused {@code connection}'s join (full building): it is not the user's tab in the world (M6). */
    private void joinRefused(ParticipantId user, ConnectionId connection) {
        current.remove(user, connection);
    }

    /** R4/R5: a rename reaches everyone on the user's floor as PresenceUpdated. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onNicknameChanged(NicknameChangedEvent event) {
        updateProfile(event.userId());
    }

    /** R4: a new avatar look reaches everyone on the user's floor as PresenceUpdated. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onAvatarChanged(AvatarChangedEvent event) {
        updateProfile(event.userId());
    }

    /**
     * Re-reads the whole profile (name, tag and resolved look) after the commit: PresenceUpdated replaces all three,
     * and one read keeps both events consistent. The actor ignores it for someone who is not in the world; the mark
     * covers a join racing this change (see {@link #join}).
     */
    private void updateProfile(UserId userId) {
        ParticipantId user = new ParticipantId(userId.value());
        profileChanged.add(user);
        profiles.find(user).ifPresent(profile -> world.tell(new WorldCommand.UpdateProfile(user, profile)));
    }

    /** A deleted account leaves the world at once (its sockets are closed with 4401 by RealtimeLoginRevocation). */
    @Order(0) // enqueue REMOVED before login revocation closes the deleted account's sockets
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onUserDeleted(UserDeletedEvent event) {
        ParticipantId user = new ParticipantId(event.userId().value());
        profileChanged.remove(user);
        current.compute(user, (id, joined) -> {
            world.tell(new WorldCommand.Leave(id));
            return null;
        });
    }

    /** Shuts the studio password pool down with the context (S5 M2). */
    @Override
    public void destroy() {
        studioEntries.close();
    }

    private static @Nullable ParticipantId participant(WebSocketSession socket) {
        UserId userId = RealtimeSessionAttributes.userId(socket);
        return userId == null ? null : new ParticipantId(userId.value());
    }
}
