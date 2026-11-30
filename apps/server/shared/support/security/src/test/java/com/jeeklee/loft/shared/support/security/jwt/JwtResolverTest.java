package com.jeeklee.loft.shared.support.security.jwt;

import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.shared.support.security.exception.SecurityErrorCode;
import com.jeeklee.loft.shared.support.security.properties.JwtProperties;
import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.*;
import java.time.*;
import java.util.*;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

class JwtResolverTest {
    private static final Instant NOW = Instant.parse("2026-11-30T00:00:00Z");
    private static final String ID = "12345678-1234-4234-8234-123456789abc";
    private static final byte[] KEY = new byte[32];
    private final JwtProperties properties =
            new JwtProperties("active", Base64.getEncoder().encodeToString(KEY), null, null, Duration.ofSeconds(30));
    private final JwtResolver resolver = new JwtResolver(properties, Clock.fixed(NOW, ZoneOffset.UTC));

    private JWTClaimsSet.Builder claims() {
        return new JWTClaimsSet.Builder()
                .issuer("loft")
                .audience("loft-web")
                .subject(ID)
                .claim("roles", List.of("ROLE_USER"))
                .claim("ver", 0L)
                .claim("fid", ID)
                .jwtID(ID)
                .issueTime(Date.from(NOW.minusSeconds(60)))
                .expirationTime(Date.from(NOW.plusSeconds(840)));
    }

    private String token(Consumer<JWTClaimsSet.Builder> change, String kid, String type, JWSAlgorithm alg, byte[] key)
            throws Exception {
        var claims = claims();
        change.accept(claims);
        var jwt = new SignedJWT(
                new JWSHeader.Builder(alg)
                        .keyID(kid)
                        .type(new JOSEObjectType(type))
                        .build(),
                claims.build());
        jwt.sign(new MACSigner(key));
        return jwt.serialize();
    }

    private String token(Consumer<JWTClaimsSet.Builder> change) throws Exception {
        return token(change, "active", "at+jwt", JWSAlgorithm.HS256, KEY);
    }

    private void invalid(String token) {
        assertThatThrownBy(() -> resolver.resolve(token, TokenKind.ACCESS))
                .isInstanceOfSatisfying(AbstractException.class, e -> {
                    assertThat(e.errorCode()).isEqualTo(SecurityErrorCode.ACCESS_TOKEN_INVALID);
                    assertThat(e.getMessage()).doesNotContain(token);
                    assertThat(e.getCause()).isNull();
                });
    }

    @Test
    void acceptsOnlyVerifiedClaims() throws Exception {
        var result = resolver.resolve(token(c -> {}), TokenKind.ACCESS);
        assertThat(result.getUserId()).isEqualTo(ID);
        assertThat(result.getAuthorities()).extracting("authority").containsExactly("ROLE_USER");
    }

    @Test
    void rejectsAlgorithmKidSignatureIssuerAudienceAndType() throws Exception {
        invalid(token(c -> {}, "active", "at+jwt", JWSAlgorithm.HS512, new byte[64]));
        invalid(token(c -> {}, "unknown", "at+jwt", JWSAlgorithm.HS256, KEY));
        byte[] wrong = new byte[32];
        wrong[0] = 1;
        invalid(token(c -> {}, "active", "at+jwt", JWSAlgorithm.HS256, wrong));
        invalid(token(c -> c.issuer("other")));
        invalid(token(c -> c.audience("other")));
        invalid(token(c -> c.audience(List.of("loft-web", "other"))));
        invalid(token(c -> {}, "active", "JWT", JWSAlgorithm.HS256, KEY));
        invalid("eyJhbGciOiJub25lIn0.e30.");
    }

    @Test
    void validatesSubjectRolesAndRequiredMetadata() throws Exception {
        for (String sub : List.of("", "1", "not-a-uuid", ID.toUpperCase(Locale.ROOT)))
            invalid(token(c -> c.subject(sub)));
        for (Object roles : List.of(
                List.of(),
                List.of("ROLE_ADMIN"),
                List.of("ROLE_USER", "ROLE_TEMP"),
                List.of("ROLE_USER", "ROLE_USER"),
                List.of(1),
                "ROLE_USER")) invalid(token(c -> c.claim("roles", roles)));
        invalid(token(c -> c.claim("roles", null)));
        invalid(token(c -> c.subject(null)));
        invalid(token(c -> c.claim("ver", -1)));
        invalid(token(c -> c.claim("ver", 1.5)));
        invalid(token(c -> c.claim("ver", "0")));
        invalid(token(c -> c.claim("fid", "bad")));
        invalid(token(c -> c.jwtID(null)));
        invalid(token(c -> c.expirationTime(null)));
        invalid(token(c -> c.issueTime(null)));
        invalid(token(c -> c.issueTime(Date.from(NOW.plusSeconds(31)))));
        invalid(token(c -> c.notBeforeTime(Date.from(NOW))));
    }

    @Test
    void expiryAndSkewBoundary() throws Exception {
        resolver.resolve(token(c -> c.expirationTime(Date.from(NOW.minusSeconds(29)))), TokenKind.ACCESS);
        String expired = token(c -> c.expirationTime(Date.from(NOW.minusSeconds(30))));
        assertThatThrownBy(() -> resolver.resolve(expired, TokenKind.ACCESS))
                .isInstanceOfSatisfying(
                        AbstractException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(SecurityErrorCode.ACCESS_TOKEN_EXPIRED));
        invalid(token(c -> c.expirationTime(Date.from(NOW.minusSeconds(61)))));
    }

    @Test
    void lifetimeAndTimeBoundariesApplyToBothKinds() throws Exception {
        for (TokenKind kind : TokenKind.values()) {
            String type = kind == TokenKind.TEMP ? "temp+jwt" : "at+jwt";
            List<String> roles = List.of(kind == TokenKind.TEMP ? "ROLE_TEMP" : "ROLE_USER");
            for (long lifetime : List.of(0L, -1L, 900L, 901L)) {
                String signed = token(
                        c -> c.claim("roles", roles)
                                .issueTime(Date.from(NOW))
                                .expirationTime(Date.from(NOW.plusSeconds(lifetime))),
                        "active",
                        type,
                        JWSAlgorithm.HS256,
                        KEY);
                if (lifetime == 900) resolver.resolve(signed, kind);
                else
                    assertThatThrownBy(() -> resolver.resolve(signed, kind))
                            .isInstanceOfSatisfying(
                                    AbstractException.class,
                                    e -> assertThat(e.errorCode()).isEqualTo(kind.invalid()));
            }
            for (long future : List.of(30L, 31L)) {
                String signed = token(
                        c -> c.claim("roles", roles)
                                .issueTime(Date.from(NOW.plusSeconds(future)))
                                .expirationTime(Date.from(NOW.plusSeconds(future + 900))),
                        "active",
                        type,
                        JWSAlgorithm.HS256,
                        KEY);
                if (future == 30) resolver.resolve(signed, kind);
                else
                    assertThatThrownBy(() -> resolver.resolve(signed, kind))
                            .isInstanceOfSatisfying(
                                    AbstractException.class,
                                    e -> assertThat(e.errorCode()).isEqualTo(kind.invalid()));
            }
            String signed = token(
                    c -> c.claim("roles", roles)
                            .issueTime(Date.from(NOW.minusSeconds(900)))
                            .expirationTime(Date.from(NOW)),
                    "active",
                    type,
                    JWSAlgorithm.HS256,
                    KEY);
            new JwtResolver(properties, Clock.fixed(NOW.plusSeconds(30).minusNanos(1), ZoneOffset.UTC))
                    .resolve(signed, kind);
            assertThatThrownBy(() -> new JwtResolver(properties, Clock.fixed(NOW.plusSeconds(30), ZoneOffset.UTC))
                            .resolve(signed, kind))
                    .isInstanceOfSatisfying(
                            AbstractException.class,
                            e -> assertThat(e.errorCode()).isEqualTo(kind.expired()));
        }
    }

    @Test
    void tempAndAccessCannotBeInterchanged() throws Exception {
        String temp = token(c -> c.claim("roles", List.of("ROLE_TEMP")), "active", "temp+jwt", JWSAlgorithm.HS256, KEY);
        assertThat(resolver.resolve(temp, TokenKind.TEMP).getAuthorities())
                .extracting("authority")
                .containsExactly("ROLE_TEMP");
        invalid(temp);
        assertThatThrownBy(() -> resolver.resolve(token(c -> {}), TokenKind.TEMP))
                .isInstanceOfSatisfying(
                        AbstractException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(SecurityErrorCode.TEMP_TOKEN_INVALID));
    }

    @Test
    void previousKeyAndSecretRedaction() throws Exception {
        byte[] previous = new byte[32];
        previous[0] = 2;
        var configured = new JwtProperties(
                "active",
                Base64.getEncoder().encodeToString(KEY),
                "previous",
                Base64.getEncoder().encodeToString(previous),
                Duration.ZERO);
        new JwtResolver(configured, Clock.fixed(NOW, ZoneOffset.UTC))
                .resolve(token(c -> {}, "previous", "at+jwt", JWSAlgorithm.HS256, previous), TokenKind.ACCESS);
        assertThat(configured.toString()).isEqualTo("JwtProperties[keys=REDACTED]");
        assertThatThrownBy(() -> new JwtProperties(
                        "a", Base64.getEncoder().encodeToString(KEY), null, null, Duration.ofSeconds(31)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> resolver.resolve(null, TokenKind.ACCESS))
                .isInstanceOfSatisfying(
                        AbstractException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(SecurityErrorCode.ACCESS_TOKEN_NOT_FOUND));
    }
}
