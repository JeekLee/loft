package dev.jeeklee.loft.identity.api.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;

class SessionLogoutNotifierTest {

    private final List<String> calls = new ArrayList<>();
    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/logout");
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    /** Same order as the logout filter: our handler, Spring's invalidating handler, then the success handler. */
    @Test
    void listenersAreCalledAfterTheSessionIsInvalidated() throws Exception {
        MockHttpSession session = new MockHttpSession(null, "http-1");
        request.setSession(session);
        SessionLogoutNotifier notifier = new SessionLogoutNotifier(
                List.of(id -> calls.add(id + (session.isInvalid() ? ":invalid" : ":valid"))),
                new HttpStatusReturningLogoutSuccessHandler());

        notifier.logout(request, response, null);
        assertThat(calls).as("nothing before the invalidation").isEmpty();
        new SecurityContextLogoutHandler().logout(request, response, null);
        notifier.onLogoutSuccess(request, response, null);

        assertThat(calls).containsExactly("http-1:invalid");
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void failingListenerDoesNotStopTheOthersOrTheResponse() throws Exception {
        request.setSession(new MockHttpSession(null, "http-1"));
        SessionLogoutNotifier notifier = new SessionLogoutNotifier(
                List.of(
                        id -> {
                            throw new IllegalStateException("boom");
                        },
                        calls::add),
                new HttpStatusReturningLogoutSuccessHandler());

        notifier.logout(request, response, null);
        notifier.onLogoutSuccess(request, response, null);

        assertThat(calls).containsExactly("http-1");
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void noSessionMeansNoNotification() throws Exception {
        SessionLogoutNotifier notifier =
                new SessionLogoutNotifier(List.of(calls::add), new HttpStatusReturningLogoutSuccessHandler());

        notifier.logout(request, response, null);
        notifier.onLogoutSuccess(request, response, null);

        assertThat(calls).isEmpty();
    }
}
