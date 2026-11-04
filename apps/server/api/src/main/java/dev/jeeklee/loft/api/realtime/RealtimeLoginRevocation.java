package dev.jeeklee.loft.api.realtime;

import dev.jeeklee.loft.identity.api.security.SessionLogoutListener;
import dev.jeeklee.loft.identity.application.event.UserDeletedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Closes sockets whose login is gone (R4, Review Focus 2), with {@link RealtimeConnections#UNAUTHENTICATED}:
 *
 * <ul>
 *   <li>account deleted ({@link UserDeletedEvent}, after commit) → every socket of that user;
 *   <li>logout ({@code POST /api/logout}) → the sockets opened with that HTTP session. As a {@link SessionLogoutListener}
 *       bean it is added to the logout by {@code SecurityConfig} and runs before the session is invalidated.
 * </ul>
 *
 * Not handled in M1: an HTTP session that expires (30 days idle) while its socket stays open keeps the socket.
 */
@Component
@RequiredArgsConstructor
public class RealtimeLoginRevocation implements SessionLogoutListener {

    private final RealtimeConnections connections;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onUserDeleted(UserDeletedEvent event) {
        connections.closeUser(event.userId());
    }

    @Override
    public void onLogout(String httpSessionId) {
        connections.closeHttpSession(httpSessionId);
    }
}
