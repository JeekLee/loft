package dev.jeeklee.loft.identity.api.security;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.logout.LogoutHandler;
import org.springframework.security.web.authentication.logout.LogoutSuccessHandler;

/**
 * Tells {@link SessionLogoutListener}s about a logout <em>after</em> the HTTP session is invalidated.
 *
 * <p>As a {@link LogoutHandler} (added before Spring's {@code SecurityContextLogoutHandler}) it only remembers the
 * session id in a request attribute. As the {@link LogoutSuccessHandler}, which the logout filter calls after every
 * handler, i.e. after the session row is deleted, it calls the listeners and then the delegate (204).
 *
 * <p>Why after: a listener that closes this session's sockets before the invalidation would race a handshake on the
 * same cookie, which could register and pass its "session still exists" re-check in between and survive the logout.
 * After the deletion, a racing handshake either fails its re-check or is already registered and gets closed.
 */
@Slf4j
final class SessionLogoutNotifier implements LogoutHandler, LogoutSuccessHandler {

    static final String LOGGED_OUT_SESSION_ID = SessionLogoutNotifier.class.getName() + ".sessionId";

    private final List<SessionLogoutListener> listeners;
    private final LogoutSuccessHandler delegate;

    SessionLogoutNotifier(List<SessionLogoutListener> listeners, LogoutSuccessHandler delegate) {
        this.listeners = List.copyOf(listeners);
        this.delegate = delegate;
    }

    @Override
    public void logout(
            HttpServletRequest request, HttpServletResponse response, @Nullable Authentication authentication) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            request.setAttribute(LOGGED_OUT_SESSION_ID, session.getId());
        }
    }

    @Override
    public void onLogoutSuccess(
            HttpServletRequest request, HttpServletResponse response, @Nullable Authentication authentication)
            throws IOException, ServletException {
        if (request.getAttribute(LOGGED_OUT_SESSION_ID) instanceof String sessionId) {
            for (SessionLogoutListener listener : listeners) {
                try {
                    listener.onLogout(sessionId);
                } catch (RuntimeException e) {
                    // The logout itself has happened; a failing listener must not turn it into an error.
                    log.warn("Logout listener {} failed", listener.getClass().getName(), e);
                }
            }
        }
        delegate.onLogoutSuccess(request, response, authentication);
    }
}
