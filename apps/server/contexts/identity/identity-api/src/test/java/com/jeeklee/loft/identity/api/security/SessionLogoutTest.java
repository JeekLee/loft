package com.jeeklee.loft.identity.api.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.web.authentication.logout.LogoutHandler;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;

/**
 * {@link SessionLogoutListener}s are called after the session is invalidated (review U5 r1): a listener that closes
 * the session's sockets earlier would race a handshake that passes its "session still exists" re-check.
 */
class SessionLogoutTest {

    private final List<String> calls = new ArrayList<>();
    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/logout");
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @Test
    void listenersAreCalledAfterTheSessionIsInvalidated() {
        MockHttpSession session = new MockHttpSession(null, "http-1");
        request.setSession(session);
        List<String> extraHandlerSaw = new ArrayList<>();
        LogoutHandler extra = (req, res, auth) -> extraHandlerSaw.add(session.isInvalid() ? "invalid" : "valid");

        logout(
                List.of(extra),
                List.of(id -> calls.add(id + (session.isInvalid() ? ":invalid" : ":valid")), calls::add));

        assertThat(extraHandlerSaw).containsExactly("valid");
        assertThat(calls).containsExactly("http-1:invalid", "http-1");
        assertThat(session.isInvalid()).isTrue();
    }

    @Test
    void failingListenerDoesNotStopTheOthers() {
        request.setSession(new MockHttpSession(null, "http-1"));

        logout(
                List.of(),
                List.of(
                        id -> {
                            throw new IllegalStateException("boom");
                        },
                        calls::add));

        assertThat(calls).containsExactly("http-1");
    }

    @Test
    void noSessionMeansNoNotification() {
        logout(List.of(), List.of(calls::add));

        assertThat(calls).isEmpty();
    }

    private void logout(List<LogoutHandler> extraHandlers, List<SessionLogoutListener> listeners) {
        new SessionLogout(
                        new org.springframework.security.web.csrf.CsrfLogoutHandler(
                                new HttpSessionCsrfTokenRepository()),
                        provider(LogoutHandler.class, extraHandlers),
                        provider(SessionLogoutListener.class, listeners),
                        new org.springframework.security.web.authentication.logout.CookieClearingLogoutHandler(
                                "LOFT_SESSION"))
                .logout(request, response, null);
    }

    private static <T> ObjectProvider<T> provider(Class<T> type, List<? extends T> beans) {
        StaticListableBeanFactory factory = new StaticListableBeanFactory();
        for (int i = 0; i < beans.size(); i++) {
            factory.addBean(type.getSimpleName() + i, beans.get(i));
        }
        return factory.getBeanProvider(type);
    }
}
