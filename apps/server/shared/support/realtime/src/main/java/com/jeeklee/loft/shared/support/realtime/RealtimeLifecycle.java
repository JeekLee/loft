package com.jeeklee.loft.shared.support.realtime;

import org.springframework.web.socket.WebSocketSession;

/** BC adapter callbacks. Admission runs before decoding every binary or text frame. */
public interface RealtimeLifecycle {
    boolean admit(WebSocketSession socket);

    void opened(WebSocketSession socket);

    void closed(WebSocketSession socket, boolean leaving, boolean revoked);
}
