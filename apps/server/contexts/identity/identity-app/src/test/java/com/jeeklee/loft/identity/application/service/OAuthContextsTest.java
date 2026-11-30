package com.jeeklee.loft.identity.application.service;

import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.identity.application.dto.OAuthContext;
import com.jeeklee.loft.identity.application.port.OAuthContexts;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class OAuthContextsTest {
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

    private final Map<String, OAuthContext> storage = new HashMap<>();
    private final OAuthContexts fake = new OAuthContexts() {
        @Override
        public void create(OAuthContext c) {
            storage.put(c.stateDigest(), c);
        }

        @Override
        public synchronized Optional<OAuthContext> consume(String state, String binding) {
            var c = storage.get(state);
            if (c == null || !now.isBefore(c.expiresAt()) || !binding.equals(c.bindingDigest()))
                return Optional.empty();
            storage.remove(state);
            return Optional.of(c);
        }
    };

    @Test
    void stateBindingExpiryAndSingleConsumeContract() {
        var c = context();
        fake.create(c);
        assertThat(fake.consume("c".repeat(64), c.bindingDigest())).isEmpty();
        assertThat(fake.consume(c.stateDigest(), "c".repeat(64))).isEmpty();
        assertThat(fake.consume(c.stateDigest(), c.bindingDigest())).contains(c);
        assertThat(fake.consume(c.stateDigest(), c.bindingDigest())).isEmpty();
        fake.create(c);
        now = now.plusSeconds(600);
        assertThat(fake.consume(c.stateDigest(), c.bindingDigest())).isEmpty();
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
