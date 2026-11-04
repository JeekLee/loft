package dev.jeeklee.loft.identity.api.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.util.ArrayList;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.logout.CookieClearingLogoutHandler;
import org.springframework.security.web.authentication.logout.LogoutHandler;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.csrf.CsrfLogoutHandler;
import org.springframework.security.web.csrf.CsrfTokenRepository;

/**
 * Ends the current login session. The one definition of "log out", shared by {@code POST /api/logout} (the
 * chain's logout filter) and {@code DELETE /api/me}, so the two cannot drift.
 *
 * <p>Order: drop the CSRF token, then every other {@link LogoutHandler} bean in {@code @Order} (they still see the
 * session and the authentication), then invalidate the session, clear the security context and delete the session
 * cookie, and last call every {@link SessionLogoutListener} bean in {@code @Order} with the id of the session that
 * is now gone (e.g. closing that session's sockets: done earlier, it would race a handshake on the same cookie that
 * passes its "session still exists" re-check). A failing listener is logged; the logout has happened. To add a
 * logout step, declare a {@link LogoutHandler} or {@link SessionLogoutListener} bean; do not add it to the chain
 * directly.
 */
@Slf4j
public final class SessionLogout implements LogoutHandler {

    private final CsrfLogoutHandler csrf;
    private final ObjectProvider<LogoutHandler> extraHandlers;
    private final ObjectProvider<SessionLogoutListener> listeners;
    private final SecurityContextLogoutHandler context = new SecurityContextLogoutHandler();
    private final CookieClearingLogoutHandler sessionCookie;

    public SessionLogout(
            CsrfTokenRepository csrfTokens,
            ObjectProvider<LogoutHandler> extraHandlers,
            ObjectProvider<SessionLogoutListener> listeners,
            String sessionCookieName) {
        this.csrf = new CsrfLogoutHandler(csrfTokens);
        this.extraHandlers = extraHandlers;
        this.listeners = listeners;
        this.sessionCookie = new CookieClearingLogoutHandler(sessionCookieName);
    }

    @Override
    public void logout(
            HttpServletRequest request, HttpServletResponse response, @Nullable Authentication authentication) {
        List<LogoutHandler> handlers = new ArrayList<>();
        handlers.add(csrf);
        // Resolved per call: the extra handlers may depend on beans that depend on this one.
        extraHandlers.orderedStream().filter(h -> !(h instanceof SessionLogout)).forEach(handlers::add);
        handlers.add(context);
        handlers.add(sessionCookie);
        HttpSession session = request.getSession(false);
        String sessionId = session == null ? null : session.getId();
        handlers.forEach(handler -> handler.logout(request, response, authentication));
        if (sessionId != null) {
            notifyListeners(sessionId);
        }
    }

    private void notifyListeners(String sessionId) {
        listeners.orderedStream().forEach(listener -> {
            try {
                listener.onLogout(sessionId);
            } catch (RuntimeException e) {
                log.warn("Logout listener {} failed", listener.getClass().getName(), e);
            }
        });
    }
}
