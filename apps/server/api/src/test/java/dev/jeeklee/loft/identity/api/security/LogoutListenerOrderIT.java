package dev.jeeklee.loft.identity.api.security;

import static org.assertj.core.api.Assertions.assertThat;

import dev.jeeklee.loft.support.IntegrationTest;
import dev.jeeklee.loft.support.LoftHttp;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.session.Session;
import org.springframework.session.SessionRepository;
import org.springframework.test.context.ActiveProfiles;

/**
 * Review U5 r1: {@link SessionLogoutListener}s run after the HTTP session is invalidated (its row is gone), so a
 * handshake on the same cookie cannot pass its "session still exists" re-check after the sockets were closed.
 */
@IntegrationTest
@ActiveProfiles("e2e")
@Import(LogoutListenerOrderIT.RecordingListenerConfig.class)
class LogoutListenerOrderIT {

    record Call(String sessionId, boolean sessionExisted) {}

    static final List<Call> CALLS = new CopyOnWriteArrayList<>();

    @TestConfiguration(proxyBeanMethods = false)
    static class RecordingListenerConfig {
        @Bean
        SessionLogoutListener recordingListener(SessionRepository<? extends Session> sessions) {
            return id -> CALLS.add(new Call(id, sessions.findById(id) != null));
        }
    }

    @LocalServerPort
    int port;

    @Autowired
    SessionRepository<? extends Session> sessions;

    @Test
    void listenersSeeTheSessionAlreadyDeleted() {
        CALLS.clear();
        LoftHttp http = new LoftHttp(port);
        String cookie = http.devLogin("luna@example.com", "루나");
        String sessionId = new String(
                Base64.getDecoder().decode(cookie.substring(cookie.indexOf('=') + 1)), StandardCharsets.UTF_8);
        assertThat(sessions.findById(sessionId))
                .as("session exists before logout")
                .isNotNull();

        assertThat(http.send("POST", "/api/logout", cookie, null, true).statusCode())
                .isEqualTo(204);

        assertThat(CALLS).containsExactly(new Call(sessionId, false));
    }
}
