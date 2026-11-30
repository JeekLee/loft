package com.jeeklee.loft.shared.support.security.realtime;

import com.jeeklee.loft.shared.support.realtime.RealtimeLoginValidator;
import com.jeeklee.loft.shared.support.realtime.RealtimeSessionAttributes;
import com.jeeklee.loft.shared.support.realtime.RealtimeSessionSweep;
import com.jeeklee.loft.shared.support.realtime.RealtimeWebSocketHandler;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketSession;

/**
 * Re-checks that what admitted a socket at the handshake still exists: the onboarded account and a live (not
 * expired) HTTP session. Used right after registration — closing the window between the handshake check and the
 * registration, in which a delete or logout would not see the socket (see {@link
 * RealtimeWebSocketHandler#afterConnectionEstablished}) — and periodically by {@link RealtimeSessionSweep}.
 */
@Component
@RequiredArgsConstructor
public class RealtimeLoginCheck implements RealtimeLoginValidator {

    private final Clock clock;

    @Override
    public boolean isStillValid(WebSocketSession socket) {
        var expiry = RealtimeSessionAttributes.expiresAt(socket);
        return RealtimeSessionAttributes.userId(socket) != null
                && expiry != null
                && clock.instant().isBefore(expiry);
    }
}
