package dev.jeeklee.loft.api.realtime;

import dev.jeeklee.loft.identity.application.repository.UserRepository;
import dev.jeeklee.loft.identity.domain.model.User;
import dev.jeeklee.loft.identity.domain.model.UserId;
import org.springframework.session.Session;
import org.springframework.session.SessionRepository;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketSession;

/**
 * Re-checks, after a socket is registered, that what admitted it at the handshake still exists: the onboarded
 * account and the HTTP session. Closes the window between the handshake check and the registration, in which a
 * delete or logout would not see the socket (see {@link RealtimeWebSocketHandler#afterConnectionEstablished}).
 */
@Component
public class RealtimeLoginCheck {

    private final UserRepository users;
    private final SessionRepository<? extends Session> httpSessions;

    public RealtimeLoginCheck(UserRepository users, SessionRepository<? extends Session> httpSessions) {
        this.users = users;
        this.httpSessions = httpSessions;
    }

    public boolean isStillValid(WebSocketSession socket) {
        UserId userId = RealtimeSessionAttributes.userId(socket);
        String httpSessionId = RealtimeSessionAttributes.httpSessionId(socket);
        if (userId == null || httpSessionId == null) {
            return false;
        }
        boolean accountValid = users.findById(userId).map(User::onboarded).orElse(false);
        return accountValid && httpSessions.findById(httpSessionId) != null;
    }
}
