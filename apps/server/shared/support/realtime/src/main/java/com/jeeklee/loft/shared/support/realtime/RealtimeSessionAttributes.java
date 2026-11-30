package com.jeeklee.loft.shared.support.realtime;

import org.jspecify.annotations.Nullable;
import org.springframework.web.socket.WebSocketSession;

/** Transport attributes contain primitives, never a bounded context's identity type. */
public final class RealtimeSessionAttributes {
    public static final String USER_ID = "loft.userId";
    public static final String FAMILY_ID = "loft.familyId";
    public static final String AUTH_VERSION = "loft.authVersion";
    public static final String EXPIRES_AT = "loft.expiresAt";

    private RealtimeSessionAttributes() {}

    public static @Nullable String userId(WebSocketSession session) {
        return session.getAttributes().get(USER_ID) instanceof String id ? id : null;
    }

    public static @Nullable String familyId(WebSocketSession session) {
        return session.getAttributes().get(FAMILY_ID) instanceof String id ? id : null;
    }

    public static java.time.@Nullable Instant expiresAt(WebSocketSession session) {
        return session.getAttributes().get(EXPIRES_AT) instanceof java.time.Instant instant ? instant : null;
    }
}
