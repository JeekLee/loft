package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.identity.api.session.SessionLogoutListener;
import com.jeeklee.loft.identity.application.event.UserDeletedEvent;
import com.jeeklee.loft.shared.support.realtime.RealtimeConnections;
import com.jeeklee.loft.shared.support.realtime.RealtimeSessionSweep;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Closes sockets whose login is gone (R4, Review Focus 2), with {@link RealtimeConnections#UNAUTHENTICATED}:
 *
 * <ul>
 *   <li>account deleted ({@link UserDeletedEvent}, after commit) → every socket of that user;
 *   <li>logout of an HTTP session → the sockets opened with that session. Both {@code POST /api/logout} and
 *       {@code DELETE /api/me} log out through {@code SessionLogout}; as a {@link SessionLogoutListener} bean this is
 *       called by it after the session is invalidated, so a handshake racing the logout either
 *       fails its re-check ({@link RealtimeLoginCheck}) or is already registered and closed here.
 * </ul>
 *
 * Both are idempotent: closing a user or session with no (more) sockets does nothing, so repeated notifications
 * (e.g. a delete that also runs the logout) are harmless.
 *
 * An HTTP session that expires (30 days idle) emits no event; {@link RealtimeSessionSweep} closes its sockets.
 * Closes run off the caller's (request) thread ({@link RealtimeConnections}).
 */
@Component
@RequiredArgsConstructor
public class RealtimeLoginRevocation implements SessionLogoutListener {

    private final RealtimeConnections realtimeConnections;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onUserDeleted(UserDeletedEvent event) {
        realtimeConnections.closeUser(event.userId().value());
    }

    @Override
    public void onLogout(String httpSessionId) {
        realtimeConnections.closeHttpSession(httpSessionId);
    }
}
