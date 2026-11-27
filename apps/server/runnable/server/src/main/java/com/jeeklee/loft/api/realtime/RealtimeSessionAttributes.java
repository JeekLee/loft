package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.shared.support.realtime.RealtimeHandshakeInterceptor;
import org.jspecify.annotations.Nullable;
import org.springframework.web.socket.WebSocketSession;

/**
 * Keys of the WebSocket session attributes that {@link RealtimeHandshakeInterceptor} binds at the handshake. Every
 * open {@code /ws} session has both; the world actor (M2) reads {@link #userId(WebSocketSession)}.
 */
public final class RealtimeSessionAttributes {

    /** String value of the onboarded account id; converted to {@link UserId} only by this BC adapter. */
    public static final String USER_ID = com.jeeklee.loft.shared.support.realtime.RealtimeSessionAttributes.USER_ID;

    /** Id of the HTTP session (cookie {@code LOFT_SESSION}) the handshake came with; logout closes its sockets. */
    public static final String HTTP_SESSION_ID =
            com.jeeklee.loft.shared.support.realtime.RealtimeSessionAttributes.HTTP_SESSION_ID;

    private RealtimeSessionAttributes() {}

    public static @Nullable UserId userId(WebSocketSession session) {
        String id = com.jeeklee.loft.shared.support.realtime.RealtimeSessionAttributes.userId(session);
        return id == null ? null : new UserId(id);
    }

    static @Nullable String httpSessionId(WebSocketSession session) {
        return com.jeeklee.loft.shared.support.realtime.RealtimeSessionAttributes.httpSessionId(session);
    }
}
