package com.jeeklee.loft.shared.support.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.shared.support.realtime.RealtimeSessionAttributes;
import com.jeeklee.loft.shared.support.security.jwt.*;
import com.jeeklee.loft.shared.support.security.realtime.SecurityRealtimeHandshake;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.http.server.*;
import org.springframework.mock.web.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.web.socket.handler.BinaryWebSocketHandler;

class IdentityRealtimeHandshakeTest {
    @Test
    void onlyVerifiedAccessUserIsAdmittedAndMetadataReplacesSession() throws Exception {
        for (TokenKind kind : TokenKind.values()) {
            var request = new MockHttpServletRequest();
            var response = new MockHttpServletResponse();
            var attrs = new HashMap<String, Object>();
            var principal = new JwtPrincipal(
                    "0190f3a0-0000-7000-8000-000000000001",
                    List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority(
                            kind == TokenKind.ACCESS ? "ROLE_USER" : "ROLE_TEMP")),
                    "0190f3a0-0000-7000-8000-000000000002",
                    2,
                    Instant.now().plusSeconds(900),
                    kind);
            request.setUserPrincipal(
                    UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
            var handshake =
                    new SecurityRealtimeHandshake((res, status, code, error) -> res.setStatus(status), List.of());
            boolean allowed = handshake.beforeHandshake(
                    new ServletServerHttpRequest(request),
                    new ServletServerHttpResponse(response),
                    new BinaryWebSocketHandler(),
                    attrs);
            assertThat(allowed).isEqualTo(kind == TokenKind.ACCESS);
            if (allowed) {
                assertThat(attrs)
                        .containsEntry(RealtimeSessionAttributes.USER_ID, principal.userId())
                        .containsEntry(RealtimeSessionAttributes.FAMILY_ID, principal.familyId())
                        .containsEntry(RealtimeSessionAttributes.EXPIRES_AT, principal.expiresAt());
            } else assertThat(response.getStatus()).isEqualTo(403);
            assertThat(request.getSession(false)).isNull();
        }
    }
}
