package com.jeeklee.loft.world.api.realtime;

import com.jeeklee.loft.protocol.v1.ClientMessage;
import com.jeeklee.loft.protocol.v1.ClientMessage.BodyCase;
import com.jeeklee.loft.shared.support.realtime.*;
import com.jeeklee.loft.world.application.port.WorldClientDelivery;
import com.jeeklee.loft.world.application.service.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketSession;

/** World BodyCase decoder and transport lifecycle; admission policy lives in world app. */
@Component
@RequiredArgsConstructor
public class WorldGateway implements RealtimeRouteRegistrar, RealtimeLifecycle {
    public static final int QUERIES_PER_SECOND = 2;
    public static final int JOINS_PER_SECOND = 1;
    private final WorldSessionService worldSessionService;
    private final WorldClientService worldClientService;
    private final WorldNavigationService worldNavigationService;
    private final WorldClientDelivery worldClientDelivery;
    private final RealtimeConnections realtimeConnections;

    @org.springframework.beans.factory.annotation.Qualifier("worldQueries")
    private final SocketCommandThrottle worldQueries;

    @org.springframework.beans.factory.annotation.Qualifier("worldJoins")
    private final SocketCommandThrottle worldJoins;

    private final InboundBudget inboundBudget;

    @Override
    public void opened(WebSocketSession socket) {
        String user = RealtimeSessionAttributes.userId(socket);
        if (user != null) worldClientDelivery.open(socket.getId(), user);
    }

    public void closed(WebSocketSession socket) {
        closed(socket, false, false);
    }

    @Override
    public void closed(WebSocketSession socket, boolean leaving, boolean revoked) {
        closed(socket, leaving, revoked, RealtimeConnections.CloseCause.UNSPECIFIED);
    }

    @Override
    public void closed(
            WebSocketSession socket, boolean leaving, boolean revoked, RealtimeConnections.CloseCause cause) {
        String connection = socket.getId();
        worldClientDelivery.closed(connection);
        worldQueries.forget(connection);
        worldJoins.forget(connection);
        inboundBudget.forget(connection);
        worldNavigationService.forgetSocket(connection);
        String user = RealtimeSessionAttributes.userId(socket);
        if (user != null)
            worldSessionService.disconnected(
                    user, connection, leaving, revoked, cause == RealtimeConnections.CloseCause.SUBJECT_REMOVED);
    }

    @Override
    public boolean admit(WebSocketSession socket) {
        return switch (inboundBudget.admit(socket.getId())) {
            case ACCEPT -> true;
            case DROP -> false;
            case DROP_AND_NOTIFY -> {
                worldClientService.limited(socket.getId());
                yield false;
            }
            case CLOSE -> {
                realtimeConnections.close(socket, RealtimeConnections.FLOODING);
                yield false;
            }
        };
    }

    @Override
    public void register(RealtimeRoutes.Builder routes) {
        registerRoutes(routes, this::handle);
    }

    public static void registerRoutes(
            RealtimeRoutes.Builder routes, java.util.function.BiConsumer<WebSocketSession, ClientMessage> handler) {
        for (BodyCase body : BodyCase.values()) {
            switch (body) {
                case PING, BODY_NOT_SET, REQUEST_PLAYBACK, PERFORM_MARGIN_REPORT -> {}
                case JOIN_WORLD,
                        MOVE,
                        USE_ELEVATOR,
                        SEND_CHAT,
                        SEND_EMOTE,
                        SIT,
                        STAND,
                        REQUEST_SNAPSHOT,
                        LIST_FLOORS,
                        TALKBACK_HOLD,
                        SET_AWAY,
                        SET_TALKBACK_ENABLED,
                        ENTER_STUDIO,
                        LEAVE_STUDIO,
                        KICK_FROM_STUDIO,
                        VISIT_OWN_STUDIO,
                        VISIT_GATHERING_STUDIO,
                        VISIT_FRIEND_STUDIO -> routes.register(body, handler);
            }
        }
    }

    /** A decoded client message other than Ping. */
    public void handle(WebSocketSession socket, ClientMessage message) {
        String user = RealtimeSessionAttributes.userId(socket);
        if (user == null) {
            realtimeConnections.close(socket); // every /ws socket is bound at the handshake; this one lost it
            return;
        }
        String connection = socket.getId();
        ClientMessage.BodyCase kind = message.getBodyCase();
        if (kind == ClientMessage.BodyCase.JOIN_WORLD) {
            if (!worldJoins.tryAcquire(socket.getId(), kind)) {
                worldClientService.limited(connection);
                return;
            }
            worldSessionService.join(user, connection);
            return;
        }
        if ((kind == ClientMessage.BodyCase.TALKBACK_HOLD || kind == ClientMessage.BodyCase.SET_TALKBACK_ENABLED)
                && !worldSessionService.joined(user, connection)) return;
        if (!worldSessionService.joined(user, connection)) {
            // Not joined (never, refused for capacity, or replaced by another tab): the actor would only refuse it.
            worldClientService.notJoined(connection);
            return;
        }
        if ((kind == ClientMessage.BodyCase.REQUEST_SNAPSHOT || kind == ClientMessage.BodyCase.LIST_FLOORS)
                && !worldQueries.tryAcquire(socket.getId(), kind)) {
            worldClientService.limited(connection);
            return;
        }
        switch (kind) {
            case ENTER_STUDIO ->
                worldNavigationService.enterFromSocket(
                        user,
                        connection,
                        message.getEnterStudio().getStudioId(),
                        message.getEnterStudio().getPassword());
            case VISIT_FRIEND_STUDIO ->
                worldNavigationService.visitFromSocket(
                        user,
                        connection,
                        message.getVisitFriendStudio().getFriendUserId(),
                        message.getVisitFriendStudio().getPassword());
            case VISIT_OWN_STUDIO -> worldNavigationService.visitOwnFromSocket(user, connection);
            case VISIT_GATHERING_STUDIO ->
                worldNavigationService.visitGatheringFromSocket(
                        user, connection, message.getVisitGatheringStudio().getGatheringId());
            default -> worldClientService.submit(connection, WorldDecoder.decode(message, user, connection));
        }
    }
}
