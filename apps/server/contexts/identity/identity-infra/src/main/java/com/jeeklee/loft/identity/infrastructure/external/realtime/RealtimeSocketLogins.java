package com.jeeklee.loft.identity.infrastructure.external.realtime;

import com.jeeklee.loft.identity.application.port.SocketLogins;
import com.jeeklee.loft.shared.support.realtime.RealtimeConnections;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Transport owns the close code, executor and idempotent connection registry. */
@Component
@RequiredArgsConstructor
public class RealtimeSocketLogins implements SocketLogins {
    private final RealtimeConnections realtimeConnections;

    @Override
    public void closeUser(String userId) {
        realtimeConnections.closeUser(userId, RealtimeConnections.CloseCause.SUBJECT_REMOVED);
    }

    @Override
    public void closeHttpSession(String sessionId) {
        realtimeConnections.closeHttpSession(sessionId);
    }
}
