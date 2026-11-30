package com.jeeklee.loft.shared.support.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.shared.support.realtime.RealtimeSessionAttributes;
import com.jeeklee.loft.shared.support.security.realtime.RealtimeLoginCheck;
import java.time.*;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.WebSocketSession;

class RealtimeLoginCheckTest {
    @Test
    void expirationIsExactAndRequiresNoAccountOrSessionLookup() {
        Instant now = Instant.parse("2026-11-30T00:00:00Z");
        var check = new RealtimeLoginCheck(Clock.fixed(now, ZoneOffset.UTC));
        var socket = mock(WebSocketSession.class);
        when(socket.getAttributes()).thenReturn(Map.of());
        assertThat(check.isStillValid(socket)).isFalse();
        when(socket.getAttributes())
                .thenReturn(Map.of(
                        RealtimeSessionAttributes.USER_ID,
                        "user",
                        RealtimeSessionAttributes.EXPIRES_AT,
                        now.plusNanos(1)));
        assertThat(check.isStillValid(socket)).isTrue();
        when(socket.getAttributes())
                .thenReturn(
                        Map.of(RealtimeSessionAttributes.USER_ID, "user", RealtimeSessionAttributes.EXPIRES_AT, now));
        assertThat(check.isStillValid(socket)).isFalse();
    }
}
