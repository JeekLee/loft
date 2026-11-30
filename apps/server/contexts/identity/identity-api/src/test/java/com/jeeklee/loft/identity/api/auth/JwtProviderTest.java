package com.jeeklee.loft.identity.api.auth;

import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.identity.application.dto.AuthAccount;
import com.jeeklee.loft.shared.support.security.jwt.*;
import com.jeeklee.loft.shared.support.security.properties.JwtProperties;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class JwtProviderTest {
    @Test
    void issuanceRoundTripsWithOnlyIntendedClaims() throws Exception {
        Clock clock = Clock.fixed(Instant.parse("2026-11-30T00:00:00Z"), ZoneOffset.UTC);
        var properties =
                new JwtProperties("test", Base64.getEncoder().encodeToString(new byte[32]), null, null, Duration.ZERO);
        var provider = new JwtProvider(properties, clock);
        var resolver = new JwtResolver(properties, clock);
        String id = UUID.randomUUID().toString(), fid = UUID.randomUUID().toString();
        var access = provider.access(new AuthAccount(id, "ADMIN", 7, true), fid);
        var principal = resolver.resolve(access.value(), TokenKind.ACCESS);
        assertThat(principal.authVersion()).isEqualTo(7);
        assertThat(principal.familyId()).isEqualTo(fid);
        assertThat(principal.getAuthorities()).extracting("authority").containsExactly("ROLE_USER", "ROLE_ADMIN");
        assertThat(access.expiresAt()).isEqualTo(clock.instant().plusSeconds(900));
        assertThat(com.nimbusds.jwt.SignedJWT.parse(access.value())
                        .getJWTClaimsSet()
                        .getClaims()
                        .keySet())
                .containsExactlyInAnyOrder("iss", "aud", "sub", "roles", "ver", "fid", "iat", "exp", "jti");
        assertThat(access.toString()).isEqualTo("IssuedToken[REDACTED]");
        var temp = provider.temporary(new AuthAccount(id, "USER", 0, false));
        assertThat(resolver.resolve(temp.value(), TokenKind.TEMP).getAuthorities())
                .extracting("authority")
                .containsExactly("ROLE_TEMP");
    }
}
