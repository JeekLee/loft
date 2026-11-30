package com.jeeklee.loft.identity.application.service;

import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.identity.application.dto.OAuthContext;
import java.time.*;
import org.junit.jupiter.api.Test;

class OAuthContextTest {
    private Instant now = Instant.parse("2026-11-30T00:00:00Z");

    private OAuthContext context() {
        return new OAuthContext(
                "a".repeat(64),
                "v".repeat(43),
                "n".repeat(32),
                "b".repeat(64),
                "https://loft.test/login/oauth2/code/google",
                now,
                now.plusSeconds(600));
    }

    @Test
    void noncePkceAndExactRedirectAndRedaction() {
        var c = context();
        assertThat(c.matches(c.nonce(), c.challenge(), c.redirectUri())).isTrue();
        assertThat(c.matches("wrong", c.challenge(), c.redirectUri())).isFalse();
        assertThat(c.matches(c.nonce(), "wrong", c.redirectUri())).isFalse();
        assertThat(c.matches(c.nonce(), c.challenge(), c.redirectUri() + "/")).isFalse();
        assertThat(c.toString()).doesNotContain(c.verifier(), c.nonce(), c.bindingDigest());
        assertThatThrownBy(() -> new OAuthContext(
                        "raw", c.verifier(), c.nonce(), c.bindingDigest(), c.redirectUri(), now, now.plusSeconds(600)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void s256UsesRfc7636VectorAndChangedVerifierCannotMatch() {
        var c = new OAuthContext(
                "a".repeat(64),
                "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk",
                "n".repeat(32),
                "b".repeat(64),
                "https://loft.test/callback",
                now,
                now.plusSeconds(600));
        assertThat(c.challenge()).isEqualTo("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM");
        assertThat(context().matches(c.nonce(), c.challenge(), c.redirectUri())).isFalse();
    }
}
