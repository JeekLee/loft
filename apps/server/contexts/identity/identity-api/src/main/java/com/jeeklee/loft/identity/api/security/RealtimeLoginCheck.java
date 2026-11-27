package com.jeeklee.loft.identity.api.security;

import com.jeeklee.loft.identity.application.dto.UserData;
import com.jeeklee.loft.identity.application.service.AccountService;
import com.jeeklee.loft.shared.support.realtime.RealtimeLoginValidator;
import com.jeeklee.loft.shared.support.realtime.RealtimeSessionAttributes;
import com.jeeklee.loft.shared.support.realtime.RealtimeSessionSweep;
import com.jeeklee.loft.shared.support.realtime.RealtimeWebSocketHandler;
import java.time.Clock;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.session.Session;
import org.springframework.session.SessionRepository;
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

    private final AccountService accountService;
    private final SessionRepository<? extends Session> sessionRepository;
    private final Clock clock;

    @Override
    public boolean isStillValid(WebSocketSession socket) {
        String userId = RealtimeSessionAttributes.userId(socket);
        String httpSessionId = RealtimeSessionAttributes.httpSessionId(socket);
        if (userId == null || httpSessionId == null) {
            return false;
        }
        boolean accountValid =
                accountService.find(userId).map(UserData::onboarded).orElse(false);
        return accountValid && isLive(sessionRepository.findById(httpSessionId));
    }

    /**
     * Present and not past its inactivity timeout by the injected clock. The repository also hides expired sessions,
     * but by the wall clock; checking here keeps the sweep deterministic in tests and covers a row the cleanup job has
     * not deleted yet. A negative timeout never expires (Spring Session's convention).
     */
    private boolean isLive(@Nullable Session session) {
        if (session == null) {
            return false;
        }
        Duration timeout = session.getMaxInactiveInterval();
        return timeout.isNegative()
                || clock.instant().isBefore(session.getLastAccessedTime().plus(timeout));
    }
}
