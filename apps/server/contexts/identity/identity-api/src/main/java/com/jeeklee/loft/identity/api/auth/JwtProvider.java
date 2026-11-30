package com.jeeklee.loft.identity.api.auth;

import com.jeeklee.loft.identity.application.dto.*;
import com.jeeklee.loft.identity.application.port.AccessTokens;
import com.jeeklee.loft.shared.support.security.jwt.TokenKind;
import com.jeeklee.loft.shared.support.security.properties.JwtProperties;
import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.*;
import java.time.*;
import java.util.*;

/** Identity owns signing; deliberately not a Spring bean in the J1 session release. */
public final class JwtProvider implements AccessTokens {
    private final JwtProperties properties;
    private final Clock clock;

    public JwtProvider(JwtProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    public IssuedToken access(AuthAccount account, String familyId) {
        return issue(
                account,
                familyId,
                TokenKind.ACCESS,
                switch (account.role()) {
                    case "USER" -> List.of("ROLE_USER");
                    case "ADMIN" -> List.of("ROLE_USER", "ROLE_ADMIN");
                    default -> throw new IllegalArgumentException("Unsupported account role");
                });
    }

    @Override
    public IssuedToken temporary(AuthAccount account) {
        return issue(account, UUID.randomUUID().toString(), TokenKind.TEMP, List.of("ROLE_TEMP"));
    }

    private IssuedToken issue(AuthAccount account, String familyId, TokenKind kind, List<String> roles) {
        Instant now = clock.instant().truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        Instant expiry = now.plus(Duration.ofMinutes(15));
        var claims = new JWTClaimsSet.Builder()
                .issuer("loft")
                .audience("loft-web")
                .subject(account.userId())
                .claim("roles", roles)
                .claim("fid", familyId)
                .claim("ver", account.authVersion())
                .issueTime(Date.from(now))
                .expirationTime(Date.from(expiry))
                .jwtID(UUID.randomUUID().toString())
                .build();
        var jwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.HS256)
                        .type(new JOSEObjectType(kind.type()))
                        .keyID(properties.activeKid())
                        .build(),
                claims);
        try {
            jwt.sign(new MACSigner(properties.activeKey()));
        } catch (JOSEException e) {
            throw new IllegalStateException("JWT signing failed");
        }
        return new IssuedToken(jwt.serialize(), expiry);
    }
}
