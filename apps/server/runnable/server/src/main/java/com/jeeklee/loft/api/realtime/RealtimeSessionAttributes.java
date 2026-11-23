package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.identity.domain.model.user.UserId;
import org.jspecify.annotations.Nullable;
import org.springframework.web.socket.WebSocketSession;

/**
 * Keys of the WebSocket session attributes that {@link RealtimeHandshakeInterceptor} binds at the handshake. Every
 * open {@code /ws} session has both; the world actor (M2) reads {@link #userId(WebSocketSession)}.
 */
public final class RealtimeSessionAttributes {

    /** The {@link UserId} of the onboarded account that opened the socket. */
    public static final String USER_ID = "loft.userId";

    /** Id of the HTTP session (cookie {@code LOFT_SESSION}) the handshake came with; logout closes its sockets. */
    public static final String HTTP_SESSION_ID = "loft.httpSessionId";

    private RealtimeSessionAttributes() {}

    public static @Nullable UserId userId(WebSocketSession session) {
        return session.getAttributes().get(USER_ID) instanceof UserId id ? id : null;
    }

    static @Nullable String httpSessionId(WebSocketSession session) {
        return session.getAttributes().get(HTTP_SESSION_ID) instanceof String id ? id : null;
    }
}
