package com.jeeklee.loft.api.realtime;

import com.google.protobuf.InvalidProtocolBufferException;
import com.jeeklee.loft.protocol.v1.ClientMessage;
import com.jeeklee.loft.protocol.v1.PerformMarginReport;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.BinaryWebSocketHandler;

/**
 * Decodes {@code loft.v1.ClientMessage} binary frames. A frame that cannot be decoded, has no body,
 * or is a text frame gets {@code Error{code="COM-400"}} with {@code seq = 0}; the connection stays
 * open. Every frame first spends from the socket's inbound budget ({@link WorldGateway#admit}, Ruling R34); a frame over
 * it is dropped undecoded. {@code Ping} is answered here; every world command goes to {@link WorldGateway} (M2), which hands it to the
 * world actor. Every session is bound to
 * an onboarded account at the handshake ({@link RealtimeSessionAttributes}) and tracked in {@link
 * RealtimeConnections} while open; every reply goes through {@link RealtimeConnections#send} (serialized sends).
 */
@Slf4j
public class RealtimeWebSocketHandler extends BinaryWebSocketHandler {

    private static final String OPENED_AT = "loft.socketOpenedAt";

    private final Clock clock;
    private final RealtimeConnections connections;
    private final RealtimeLoginCheck loginCheck;
    private final WorldGateway world;
    private final Consumer<WebSocketSession> playback;
    private final BiConsumer<WebSocketSession, PerformMarginReport> margins;

    RealtimeWebSocketHandler(
            Clock clock, RealtimeConnections connections, RealtimeLoginCheck loginCheck, WorldGateway world) {
        this(
                clock,
                connections,
                loginCheck,
                world,
                session -> connections.send(session, ServerMessages.emptyPlayback()));
    }

    RealtimeWebSocketHandler(
            Clock clock,
            RealtimeConnections connections,
            RealtimeLoginCheck loginCheck,
            WorldGateway world,
            Consumer<WebSocketSession> playback) {
        this(clock, connections, loginCheck, world, playback, (socket, report) -> {});
    }

    RealtimeWebSocketHandler(
            Clock clock,
            RealtimeConnections connections,
            RealtimeLoginCheck loginCheck,
            WorldGateway world,
            Consumer<WebSocketSession> playback,
            BiConsumer<WebSocketSession, PerformMarginReport> margins) {
        this.margins = margins;
        this.playback = playback;
        this.clock = clock;
        this.connections = connections;
        this.loginCheck = loginCheck;
        this.world = world;
    }

    /**
     * Registers first, then re-checks the login. A delete or logout that commits after the handshake check but
     * before the registration would otherwise miss this socket for good; in this order it either sees the
     * registered socket and closes it, or it committed before the re-check, which then fails and closes it.
     */
    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        session.getAttributes().put(OPENED_AT, clock.instant());
        WebSocketSession socket = connections.register(session);
        if (!loginCheck.isStillValid(socket)) {
            log.info("Realtime session {} lost its login during the handshake", session.getId());
            connections.close(socket);
            return;
        }
        world.opened(session);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        String reason = status.getReason();
        reason = reason == null ? "" : reason.substring(0, Math.min(64, reason.length()));
        // Keep a client-supplied reason on one physical log line.
        reason = reason.replace('\n', ' ').replace('\r', ' ');
        Object openedAt = session.getAttributes().get(OPENED_AT);
        long ageSeconds = openedAt instanceof Instant instant
                ? Math.max(0, Duration.between(instant, clock.instant()).getSeconds())
                : 0;
        var userId = RealtimeSessionAttributes.userId(session);
        log.info(
                "Realtime socket closed code={} reason={} user={} ageSeconds={}",
                status.getCode(),
                reason,
                userId == null ? "anon" : userHash(userId.value()),
                ageSeconds);
        boolean leaving = status.getCode() == RealtimeConnections.LEAVING.getCode();
        boolean revoked = status.getCode() == RealtimeConnections.UNAUTHENTICATED.getCode()
                || connections.leavingRequested(session);
        connections.remove(session);
        world.closed(session, leaving, revoked);
    }

    private static String userHash(String userId) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(userId.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 4);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required by the JDK", e);
        }
    }

    @Override
    protected void handleBinaryMessage(WebSocketSession session, BinaryMessage message) {
        if (!world.admit(session)) {
            return; // over the socket's inbound budget (R34): dropped before decoding
        }
        ClientMessage clientMessage;
        try {
            clientMessage = ClientMessage.parseFrom(message.getPayload());
        } catch (InvalidProtocolBufferException e) {
            rejectInvalid(session, "undecodable binary frame");
            return;
        }
        switch (clientMessage.getBodyCase()) {
            case PING -> send(session, ServerMessages.pong(clientMessage.getPing(), clock));
            case VISIT_FRIEND_STUDIO -> world.handle(session, clientMessage);
            case BODY_NOT_SET -> rejectInvalid(session, "client message without a known body");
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
                    SET_TALKBACK_ENABLED -> world.handle(session, clientMessage);
            case ENTER_STUDIO, LEAVE_STUDIO, KICK_FROM_STUDIO, VISIT_OWN_STUDIO, VISIT_GATHERING_STUDIO ->
                world.handle(session, clientMessage);
            // M5 P6: the sender's channel state, or the EMPTY state (nowhere with music; Ruling R19).
            case REQUEST_PLAYBACK -> playback.accept(session);
            case PERFORM_MARGIN_REPORT -> margins.accept(session, clientMessage.getPerformMarginReport());
        }
    }

    /** Overrides the base class, which would close the session on a text frame. */
    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        if (!world.admit(session)) {
            return;
        }
        rejectInvalid(session, "text frame");
    }

    private void rejectInvalid(WebSocketSession session, String reason) {
        log.warn("Rejected realtime frame from session {}: {}", session.getId(), reason);
        send(session, ServerMessages.error(CommonErrorCode.INVALID_REQUEST));
    }

    /** Through {@link RealtimeConnections}, never {@code session.sendMessage}: sends must be serialized (m5). */
    private void send(WebSocketSession session, ServerMessage message) {
        connections.send(session, message);
    }
}
