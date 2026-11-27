package com.jeeklee.loft.shared.support.realtime;

import org.springframework.web.socket.WebSocketSession;

/** BC adapter callbacks. Admission runs before decoding every binary or text frame. */
public interface RealtimeLifecycle {
    boolean admit(WebSocketSession socket);

    void opened(WebSocketSession socket);

    void closed(WebSocketSession socket, boolean leaving, boolean revoked);

    /** Optional server-owned close cause; existing adapters retain their ordinary close behavior. */
    default void closed(
            WebSocketSession socket, boolean leaving, boolean revoked, RealtimeConnections.CloseCause cause) {
        closed(socket, leaving, revoked);
    }
}
