package com.jeeklee.loft.shared.support.security.jwt;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.shared.id.Uuids;
import com.jeeklee.loft.shared.support.security.properties.JwtProperties;
import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.SignedJWT;
import java.time.*;
import java.util.*;
import javax.crypto.SecretKey;
import org.jspecify.annotations.Nullable;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/** Strict HS256 verification. No token text or parser cause crosses the error boundary. */
public final class JwtResolver {
    private final JwtProperties properties;
    private final Clock clock;

    public JwtResolver(JwtProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    public JwtPrincipal resolve(@Nullable String token, TokenKind kind) {
        if (token == null || token.isBlank()) throw ExceptionCreator.create(kind.missing());
        JwtPrincipal principal;
        try {
            if (token.length() > 8192) throw new IllegalArgumentException();
            SignedJWT jwt = SignedJWT.parse(token);
            var header = jwt.getHeader();
            if (!JWSAlgorithm.HS256.equals(header.getAlgorithm())
                    || !new JOSEObjectType(kind.type()).equals(header.getType())
                    || header.getCriticalParams() != null
                    || header.getKeyID() == null) throw new IllegalArgumentException();
            SecretKey key = properties.verificationKey(header.getKeyID());
            if (key == null || !jwt.verify(new MACVerifier(key))) throw new IllegalArgumentException();
            var claims = jwt.getJWTClaimsSet();
            if (!"loft".equals(claims.getIssuer()) || !List.of("loft-web").equals(claims.getAudience()))
                throw new IllegalArgumentException();
            String subject = claims.getSubject();
            if (subject == null || !Uuids.canonical(subject, "subject").equals(subject))
                throw new IllegalArgumentException();
            var roles = claims.getStringListClaim("roles");
            if (roles == null || roles.isEmpty() || new HashSet<>(roles).size() != roles.size())
                throw new IllegalArgumentException();
            if (kind == TokenKind.TEMP
                    ? !roles.equals(List.of("ROLE_TEMP"))
                    : !roles.contains("ROLE_USER")
                            || !Set.of("ROLE_USER", "ROLE_ADMIN").containsAll(roles))
                throw new IllegalArgumentException();
            Object version = claims.getClaim("ver");
            if (!(version instanceof Long || version instanceof Integer) || ((Number) version).longValue() < 0)
                throw new IllegalArgumentException();
            String fid = claims.getStringClaim("fid");
            if (fid == null || !Uuids.canonical(fid, "family").equals(fid)) throw new IllegalArgumentException();
            String jti = claims.getJWTID();
            if (jti == null || !Uuids.canonical(jti, "jti").equals(jti)) throw new IllegalArgumentException();
            Date issued = claims.getIssueTime(), expires = claims.getExpirationTime();
            if (issued == null
                    || expires == null
                    || !expires.toInstant().isAfter(issued.toInstant())
                    || Duration.between(issued.toInstant(), expires.toInstant()).compareTo(Duration.ofSeconds(900)) > 0
                    || issued.toInstant().isAfter(clock.instant().plus(properties.skew()))
                    || claims.getNotBeforeTime() != null) throw new IllegalArgumentException();
            principal = new JwtPrincipal(
                    subject,
                    roles.stream().map(SimpleGrantedAuthority::new).toList(),
                    fid,
                    ((Number) version).longValue(),
                    expires.toInstant(),
                    kind);
        } catch (Exception e) {
            throw ExceptionCreator.create(kind.invalid());
        }
        if (!clock.instant().isBefore(principal.expiresAt().plus(properties.skew())))
            throw ExceptionCreator.create(kind.expired());
        return principal;
    }
}
