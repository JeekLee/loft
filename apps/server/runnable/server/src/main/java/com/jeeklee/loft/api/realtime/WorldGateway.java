package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.identity.application.event.AvatarChangedEvent;
import com.jeeklee.loft.identity.application.event.NicknameChangedEvent;
import com.jeeklee.loft.identity.application.event.UserDeletedEvent;
import com.jeeklee.loft.identity.domain.model.UserId;
import com.jeeklee.loft.protocol.v1.ClientMessage;
import com.jeeklee.loft.world.application.actor.WorldActor;
import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.application.port.ParticipantProfiles;
import com.jeeklee.loft.world.domain.model.ConnectionId;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import com.jeeklee.loft.world.domain.model.Profile;
import java.util.Map;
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

    private final WorldActor actor;
    private final WorldOutbound outbound;
    private final WorldMessages messages;
    private final ParticipantProfiles profiles;
    private final RealtimeConnections connections;
    /** The connection each user is joined with. */
    private final Map<ParticipantId, ConnectionId> current = new ConcurrentHashMap<>();

    public WorldGateway(WorldRuntime runtime, ParticipantProfiles profiles, RealtimeConnections connections) {
        this.actor = runtime.actor();
        this.outbound = runtime.outbound();
        this.messages = runtime.messages();
        this.profiles = profiles;
        this.connections = connections;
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
        ParticipantId user = participant(socket);
        if (user == null) {
            return;
        }
        current.computeIfPresent(user, (id, joined) -> {
            if (!joined.equals(connection)) {
                return joined; // replaced by another tab: not a disconnect
            }
            actor.tell(new WorldCommand.Disconnect(id, connection));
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
        if (message.getBodyCase() == ClientMessage.BodyCase.JOIN_WORLD) {
            join(socket, user, connection);
            return;
        }
        WorldMessages.Decoded decoded = WorldMessages.decode(message, user, connection);
        if (decoded.command() != null) {
            actor.tell(decoded.command());
        } else if (decoded.error() != null) {
            outbound.direct(connection, messages.error(decoded.error()));
        }
    }

    private void join(WebSocketSession socket, ParticipantId user, ConnectionId connection) {
        // A database read: done here on the socket's thread, never on the actor.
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
            actor.tell(new WorldCommand.Join(id, profile, connection));
            return connection;
        });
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
     * and one read keeps both events consistent. The actor ignores it for someone who is not in the world.
     */
    private void updateProfile(UserId userId) {
        ParticipantId user = new ParticipantId(userId.value());
        profiles.find(user).ifPresent(profile -> actor.tell(new WorldCommand.UpdateProfile(user, profile)));
    }

    /** A deleted account leaves the world at once (its sockets are closed with 4401 by RealtimeLoginRevocation). */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onUserDeleted(UserDeletedEvent event) {
        ParticipantId user = new ParticipantId(event.userId().value());
        current.compute(user, (id, joined) -> {
            actor.tell(new WorldCommand.Leave(id));
            return null;
        });
    }

    private static @Nullable ParticipantId participant(WebSocketSession socket) {
        UserId userId = RealtimeSessionAttributes.userId(socket);
        return userId == null ? null : new ParticipantId(userId.value());
    }
}
