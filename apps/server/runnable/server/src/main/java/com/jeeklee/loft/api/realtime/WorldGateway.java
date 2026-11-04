package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.identity.application.event.AvatarChangedEvent;
import com.jeeklee.loft.identity.application.event.NicknameChangedEvent;
import com.jeeklee.loft.identity.application.event.UserDeletedEvent;
import com.jeeklee.loft.identity.domain.model.UserId;
import com.jeeklee.loft.protocol.v1.ClientMessage;
import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.application.port.ParticipantProfiles;
import com.jeeklee.loft.world.domain.exception.WorldErrorCode;
import com.jeeklee.loft.world.domain.model.ConnectionId;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import com.jeeklee.loft.world.domain.model.Profile;
import java.time.Clock;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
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
 * <p><b>Leaving.</b> A closed current socket (network drop, logout or session sweep with 4401) is a {@code Disconnect}:
 * the presence stays for the grace and then leaves (DISCONNECTED). A deleted account leaves at once (REMOVED).
 */
@Slf4j
@Component
public class WorldGateway {

    /** RequestSnapshot and ListFloors per socket per second (M4; the client asks again only after 3 s). */
    static final int QUERIES_PER_SECOND = 2;

    private final WorldRuntime world;
    private final WorldOutbound outbound;
    private final WorldMessages messages;
    private final ParticipantProfiles profiles;
    private final RealtimeConnections connections;
    private final SocketCommandThrottle queries;
    /**
     * The connection each user joined with (or is joining with). A join the actor refuses for capacity is removed
     * again ({@link #joinRefused}), so a refused tab is never "the user's tab" for a later 4409.
     */
    private final Map<ParticipantId, ConnectionId> current = new ConcurrentHashMap<>();
    /** Users whose profile changed after a join read it (see {@link #join}). */
    private final Set<ParticipantId> profileChanged = ConcurrentHashMap.newKeySet();

    public WorldGateway(
            WorldRuntime world, ParticipantProfiles profiles, RealtimeConnections connections, Clock clock) {
        this.world = world;
        this.outbound = world.outbound();
        this.messages = world.messages();
        this.profiles = profiles;
        this.connections = connections;
        this.queries = new SocketCommandThrottle(QUERIES_PER_SECOND, clock);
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
        ConnectionId connection = new ConnectionId(socket.getId());
        outbound.closed(connection);
        queries.forget(socket.getId());
        ParticipantId user = participant(socket);
        if (user == null) {
            return;
        }
        current.computeIfPresent(user, (id, joined) -> {
            if (!joined.equals(connection)) {
                return joined; // replaced by another tab: not a disconnect
            }
            world.tell(new WorldCommand.Disconnect(id, connection));
            return null;
        });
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
            join(socket, user, connection);
            return;
        }
        if ((kind == ClientMessage.BodyCase.REQUEST_SNAPSHOT || kind == ClientMessage.BodyCase.LIST_FLOORS)
                && !queries.tryAcquire(socket.getId(), kind)) {
            outbound.direct(connection, messages.error(WorldErrorCode.RATE_LIMITED));
            return;
        }
        WorldMessages.Decoded decoded = WorldMessages.decode(message, user, connection);
        if (decoded.command() != null) {
            world.tell(decoded.command());
        } else if (decoded.error() != null) {
            outbound.direct(connection, messages.error(decoded.error()));
        }
    }

    /**
     * Joins with the profile read here (a database read: on the socket's thread, never on the actor). A nickname or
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
        current.compute(user, (id, previous) -> {
            if (previous != null && !previous.equals(connection)) {
                outbound.replace(previous, connection);
                WebSocketSession old = outbound.socket(previous);
                if (old != null) {
                    connections.close(old, RealtimeConnections.REPLACED);
                }
            }
            world.tell(new WorldCommand.Join(id, profile, connection));
            return connection;
        });
        if (profileChanged.remove(user)) {
            profiles.find(user).ifPresent(fresh -> world.tell(new WorldCommand.UpdateProfile(user, fresh)));
        }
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
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onUserDeleted(UserDeletedEvent event) {
        ParticipantId user = new ParticipantId(event.userId().value());
        profileChanged.remove(user);
        current.compute(user, (id, joined) -> {
            world.tell(new WorldCommand.Leave(id));
            return null;
        });
    }

    private static @Nullable ParticipantId participant(WebSocketSession socket) {
        UserId userId = RealtimeSessionAttributes.userId(socket);
        return userId == null ? null : new ParticipantId(userId.value());
    }
}
