package dev.jeeklee.loft.api.realtime;

import com.google.protobuf.InvalidProtocolBufferException;
import dev.jeeklee.loft.protocol.v1.ClientMessage;
import dev.jeeklee.loft.protocol.v1.ServerMessage;
import dev.jeeklee.loft.shared.exception.CommonErrorCode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.BinaryWebSocketHandler;

/**
 * Decodes {@code loft.v1.ClientMessage} binary frames. A frame that cannot be decoded, has no body,
 * or is a text frame gets {@code Error{code="COM-400"}} with {@code seq = 0}; the connection stays
 * open. In M0 only {@code Ping} is handled; M2 hands decoded commands to the world actor. Every session is bound to
 * an onboarded account at the handshake ({@link RealtimeSessionAttributes}) and tracked in {@link
 * RealtimeConnections} while open.
 */
@Slf4j
@RequiredArgsConstructor
public class RealtimeWebSocketHandler extends BinaryWebSocketHandler {

    private final Clock clock;
    private final RealtimeConnections connections;
    private final RealtimeLoginCheck loginCheck;

    /**
     * Registers first, then re-checks the login. A delete or logout that commits after the handshake check but
     * before the registration would otherwise miss this socket for good; in this order it either sees the
     * registered socket and closes it, or it committed before the re-check, which then fails and closes it.
     */
    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        connections.add(session);
        if (!loginCheck.isStillValid(session)) {
            log.info("Realtime session {} lost its login during the handshake", session.getId());
            connections.close(session);
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        connections.remove(session);
    }

    @Override
    protected void handleBinaryMessage(WebSocketSession session, BinaryMessage message) throws IOException {
        ClientMessage clientMessage;
        try {
            clientMessage = ClientMessage.parseFrom(message.getPayload());
        } catch (InvalidProtocolBufferException e) {
            rejectInvalid(session, "undecodable binary frame");
            return;
        }
        switch (clientMessage.getBodyCase()) {
            case PING -> send(session, ServerMessages.pong(clientMessage.getPing(), clock));
            case BODY_NOT_SET -> rejectInvalid(session, "client message without a known body");
        }
    }

    /** Overrides the base class, which would close the session on a text frame. */
    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        try {
            rejectInvalid(session, "text frame");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void rejectInvalid(WebSocketSession session, String reason) throws IOException {
        log.warn("Rejected realtime frame from session {}: {}", session.getId(), reason);
        send(session, ServerMessages.error(CommonErrorCode.INVALID_REQUEST));
    }

    private static void send(WebSocketSession session, ServerMessage message) throws IOException {
        session.sendMessage(new BinaryMessage(message.toByteArray()));
    }
}
