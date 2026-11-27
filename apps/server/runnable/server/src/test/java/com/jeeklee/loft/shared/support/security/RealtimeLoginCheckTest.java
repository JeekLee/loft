package com.jeeklee.loft.shared.support.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.identity.api.security.IdentityAccountSecurityPolicy;
import com.jeeklee.loft.identity.application.dto.UserData;
import com.jeeklee.loft.identity.application.service.AccountService;
import com.jeeklee.loft.shared.support.realtime.RealtimeSessionAttributes;
import com.jeeklee.loft.shared.support.security.realtime.RealtimeLoginCheck;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.session.MapSession;
import org.springframework.session.MapSessionRepository;
import org.springframework.web.socket.WebSocketSession;

class RealtimeLoginCheckTest {
    private final Instant now = Instant.parse("2026-11-27T00:00:00Z");
    private final AccountService accounts = mock(AccountService.class);
    private final MapSessionRepository sessions = new MapSessionRepository(new HashMap<>());
    private final RealtimeLoginCheck check = new RealtimeLoginCheck(
            new IdentityAccountSecurityPolicy(
                    new com.jeeklee.loft.identity.application.service.AccountPresentationService(accounts),
                    new org.springframework.web.servlet.handler.HandlerMappingIntrospector()),
            sessions,
            Clock.fixed(now, ZoneOffset.UTC));

    @Test
    void missingAttributesOrDeletedAccountAreInvalid() {
        assertThat(check.isStillValid(socket(Map.of()))).isFalse();
        when(accounts.find("user-1")).thenReturn(Optional.empty());
        assertThat(check.isStillValid(socket(attributes()))).isFalse();
    }

    @Test
    void onboardingAndLiveSessionAreRequiredAndNegativeTimeoutNeverExpires() {
        when(accounts.find("user-1"))
                .thenReturn(Optional.of(new UserData("user-1", "a@example.com", "USER", null, null, "NICKNAME")));
        assertThat(check.isStillValid(socket(attributes()))).isFalse();
        when(accounts.find("user-1"))
                .thenReturn(Optional.of(new UserData("user-1", "a@example.com", "USER", null, null, "COMPLETE")));
        assertThat(check.isStillValid(socket(attributes()))).isFalse();
        var session = new MapSession("session-1");
        session.setLastAccessedTime(now.minus(Duration.ofDays(100)));
        session.setMaxInactiveInterval(Duration.ofSeconds(-1));
        sessions.save(session);
        assertThat(check.isStillValid(socket(attributes()))).isTrue();
    }

    private Map<String, Object> attributes() {
        return Map.of(
                RealtimeSessionAttributes.USER_ID, "user-1", RealtimeSessionAttributes.HTTP_SESSION_ID, "session-1");
    }

    private WebSocketSession socket(Map<String, Object> attributes) {
        var socket = mock(WebSocketSession.class);
        when(socket.getAttributes()).thenReturn(attributes);
        return socket;
    }
}
