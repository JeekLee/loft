package com.jeeklee.loft.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.api.realtime.RealtimeWebSocketITSupport;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.socket.WebSocketSession;

/** The {@code dev} profile (pnpm dev:server) opens up what production keeps closed. */
@IntegrationTest
@ActiveProfiles("dev")
class DevProfileIT {

    @LocalServerPort
    int port;

    @Autowired
    TestRestTemplate rest;

    @Test
    void acceptsViteDevOrigin() throws Exception {
        String sessionCookie = new LoftHttp(port).devLogin("dev@example.com", "개발");
        WebSocketSession session =
                RealtimeWebSocketITSupport.connectWithOrigin(port, sessionCookie, "http://localhost:5173");
        try {
            assertThat(session.isOpen()).isTrue();
        } finally {
            session.close();
        }
    }

    @Test
    void exposesMetrics() {
        assertThat(rest.getForEntity("/actuator/metrics", String.class).getStatusCode())
                .isEqualTo(HttpStatus.OK);
    }
}
