package com.jeeklee.loft.shared.support.realtime;

import org.jspecify.annotations.Nullable;
import org.springframework.web.socket.WebSocketSession;

/** Transport attributes contain primitives, never a bounded context's identity type. */
public final class RealtimeSessionAttributes {
    public static final String USER_ID = "loft.userId";
    public static final String HTTP_SESSION_ID = "loft.httpSessionId";

    private RealtimeSessionAttributes() {}

    public static @Nullable String userId(WebSocketSession session) {
        return session.getAttributes().get(USER_ID) instanceof String id ? id : null;
    }

    public static @Nullable String httpSessionId(WebSocketSession session) {
        return session.getAttributes().get(HTTP_SESSION_ID) instanceof String id ? id : null;
    }
}
