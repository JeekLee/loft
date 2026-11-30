package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.shared.support.realtime.*;
import com.jeeklee.loft.shared.support.security.realtime.RealtimeLoginCheck;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.WebSocketSession;

/** The periodic safety net uses verified JWT expiry without querying account or session storage. */
class RealtimeSessionSweepTest {
    private static final Instant NOW = Instant.parse("2026-03-01T00:00:00Z");
    private final RealtimeConnections connections = RealtimeTestConnections.inline();

    @Test
    void keepsUnexpiredAndClosesExpiredAtTheExactDeadline() throws Exception {
        var expired = socket("expired", NOW);
        var alive = socket("alive", NOW.plusSeconds(1));
        assertThat(sweep().sweep()).isEqualTo(1);
        verify(expired).close(AuthSocketExpiry.AUTH_EXPIRED);
        verify(alive, never()).close(any());
    }

    @Test
    void missingExpiryFailsClosed() throws Exception {
        var invalid = socket("invalid", null);
        assertThat(sweep().sweep()).isEqualTo(1);
        verify(invalid).close(AuthSocketExpiry.AUTH_EXPIRED);
    }

    @Test
    void startsAndStopsItsSchedule() {
        var sweep = sweep();
        try {
            sweep.start();
            assertThat(sweep.isRunning()).isTrue();
        } finally {
            sweep.stop();
        }
        assertThat(sweep.isRunning()).isFalse();
    }

    private RealtimeSessionSweep sweep() {
        return new RealtimeSessionSweep(
                connections, new RealtimeLoginCheck(Clock.fixed(NOW, ZoneOffset.UTC)), RealtimeProperties.defaults());
    }

    private WebSocketSession socket(String id, Instant expiry) {
        var socket = mock(WebSocketSession.class);
        Map<String, Object> attrs = new HashMap<>();
        attrs.put(RealtimeSessionAttributes.USER_ID, "user");
        attrs.put(RealtimeSessionAttributes.FAMILY_ID, id);
        if (expiry != null) attrs.put(RealtimeSessionAttributes.EXPIRES_AT, expiry);
        when(socket.getId()).thenReturn(id);
        when(socket.getAttributes()).thenReturn(attrs);
        when(socket.isOpen()).thenReturn(true);
        connections.register(socket);
        return socket;
    }
}
