package com.jeeklee.loft.shared.support.realtime;

import org.springframework.web.socket.WebSocketSession;

/** Authentication policy supplied by the composition root; lookup failures propagate to the caller. */
@FunctionalInterface
public interface RealtimeLoginValidator {
    boolean isStillValid(WebSocketSession socket);
}
