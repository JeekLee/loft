package com.jeeklee.loft.shared.support.realtime;

import com.google.protobuf.InvalidProtocolBufferException;
import com.jeeklee.loft.protocol.v1.ClientMessage;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.BinaryWebSocketHandler;

/**
 * Decodes {@code loft.v1.ClientMessage} binary frames. A frame that cannot be decoded, has no body,
 * or is a text frame gets {@code Error{code="COM-400"}} with {@code seq = 0}; the connection stays
 * open. Every frame first spends from the socket's inbound budget ({@link RealtimeLifecycle#admit}, Ruling R34); a frame over
 * it is dropped undecoded. {@code Ping} is answered here; other envelopes go to the registered adapter.
 * Every session is bound to
 * an onboarded account at the handshake ({@link RealtimeSessionAttributes}) and tracked in {@link
 * RealtimeConnections} while open; every reply goes through {@link RealtimeConnections#send} (serialized sends).
 */
@Slf4j
public class RealtimeWebSocketHandler extends BinaryWebSocketHandler {

    private static final String OPENED_AT = "loft.socketOpenedAt";

    private final Clock clock;
    private final RealtimeConnections connections;
    private final RealtimeLoginValidator loginCheck;
    private final RealtimeLifecycle lifecycle;
    private final RealtimeRoutes routes;

    public RealtimeWebSocketHandler(
            Clock clock,
            RealtimeConnections connections,
            RealtimeLoginValidator loginCheck,
            RealtimeLifecycle lifecycle,
            RealtimeRoutes routes) {
        this.clock = clock;
        this.connections = connections;
        this.loginCheck = loginCheck;
        this.lifecycle = lifecycle;
        this.routes = routes;
    }

    /**
     * Registers first, then re-checks the login. A delete or logout that commits after the handshake check but
     * before the registration would otherwise miss this socket for good; in this order it either sees the
     * registered socket and closes it, or it committed before the re-check, which then fails and closes it.
     */
    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        session.getAttributes().put(OPENED_AT, clock.instant());
        if (!connections.registerAuthenticated(session, clock)) return;
        WebSocketSession socket = session;
        if (!loginCheck.isStillValid(socket)) {
            log.info("Realtime session {} lost its login during the handshake", session.getId());
            connections.close(socket);
            return;
        }
        lifecycle.opened(session);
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
                userId == null ? "anon" : userHash(userId),
                ageSeconds);
        boolean leaving = status.getCode() == RealtimeConnections.LEAVING.getCode();
        boolean revoked = status.getCode() == RealtimeConnections.UNAUTHENTICATED.getCode()
                || connections.leavingRequested(session);
        var cause = connections.closeCause(session);
        connections.remove(session);
        if (cause == RealtimeConnections.CloseCause.SUBJECT_REMOVED) lifecycle.closed(session, leaving, revoked, cause);
        else lifecycle.closed(session, leaving, revoked);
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
    public void handleBinaryMessage(WebSocketSession session, BinaryMessage message) {
        if (!connections.beforeFrame(session) || !lifecycle.admit(session)) {
            return; // over the socket's inbound budget (R34): dropped before decoding
        }
        ClientMessage clientMessage;
        try {
            clientMessage = ClientMessage.parseFrom(message.getPayload());
        } catch (InvalidProtocolBufferException e) {
            rejectInvalid(session, "undecodable binary frame");
            return;
        }
        if (clientMessage.getBodyCase() == ClientMessage.BodyCase.PING) {
            send(session, ServerMessages.pong(clientMessage.getPing(), clock));
        } else if (!routes.dispatch(session, clientMessage)) {
            rejectInvalid(session, "client message without a known body");
        }
    }

    /** Overrides the base class, which would close the session on a text frame. */
    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        if (!connections.beforeFrame(session) || !lifecycle.admit(session)) {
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
