package com.jeeklee.loft.identity.infrastructure.repository;

import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.identity.application.dto.OAuthContext;
import com.jeeklee.loft.identity.application.enums.AuthErrorCode;
import com.jeeklee.loft.shared.exception.AbstractException;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class AuthLuaScriptsTest {
    private final AuthLuaHarness lua = new AuthLuaHarness();
    private final RedisOAuthContexts contexts = new RedisOAuthContexts(lua.redis, lua.objectMapper);
    private final RedisRefreshFamilies families = new RedisRefreshFamilies(lua.redis, lua.objectMapper);
    private final String state = "a".repeat(64);
    private final String binding = "b".repeat(64);
    private final String oauthKey = "loft:auth:v1:oauth:" + state;
    private final String fid = "00000000-0000-0000-0000-000000000001";
    private final String familyKey = "loft:auth:v1:family:" + fid;

    private OAuthContext context(long appAheadMillis) {
        Instant created = Instant.ofEpochMilli(lua.now + appAheadMillis);
        return new OAuthContext(
                state,
                "v".repeat(43),
                "n".repeat(32),
                binding,
                "https://loft.test/login/oauth2/code/google",
                created,
                created.plusSeconds(600));
    }

    @Test
    void actualConsumeScriptPreservesMismatchAndDeletesExactlyOnce() {
        var context = context(0);
        contexts.create(context);
        assertThat(contexts.consume("c".repeat(64), binding)).isEmpty();
        assertThat(contexts.consume(state, "c".repeat(64))).isEmpty();
        assertThat(lua.values).containsKey(oauthKey);
        // Also verifies Instant JSON round-trip with Spring's configured mapper.
        assertThat(contexts.consume(state, binding)).contains(context);
        assertThat(lua.values).doesNotContainKey(oauthKey);
        assertThat(contexts.consume(state, binding)).isEmpty();
    }

    @Test
    void actualCreateScriptHasExactExpiryAndThirtySecondSkewBoundary() {
        contexts.create(context(30_000));
        assertThat(lua.deadlines.get(oauthKey)).isEqualTo(lua.now + 630_000);
        lua.values.clear();
        lua.deadlines.clear();
        unavailable(() -> contexts.create(context(30_001)));
        assertThat(lua.values).isEmpty();
        unavailable(() -> contexts.create(context(-600_000)));
        contexts.create(context(0));
        assertThat(lua.deadlines.get(oauthKey)).isEqualTo(lua.now + 600_000);
        unavailable(() -> contexts.create(context(0))); // NX must not overwrite.
        lua.now += 600_000;
        assertThat(contexts.consume(state, binding)).isEmpty();
    }

    @Test
    void actualLogoutScriptAcceptsCurrentPreviousAndAbsence() {
        for (long generation : new long[] {4, 3}) {
            seedFamily();
            families.revokeBearer(fid, generation, generation == 4 ? "current" : "previous");
            assertThat(lua.values).doesNotContainKey(familyKey);
            families.revokeBearer(fid, generation, "no-longer-stored");
        }
    }

    @Test
    void actualLogoutScriptRejectsWrongCurrentAndFutureWithoutMutation() {
        for (long generation : new long[] {4, 5}) {
            seedFamily();
            String original = lua.values.get(familyKey);
            error(
                    () -> families.revokeBearer(fid, generation, generation == 4 ? "wrong" : "current"),
                    AuthErrorCode.REFRESH_INVALID);
            assertThat(lua.values.get(familyKey)).isEqualTo(original);
        }
    }

    @Test
    void actualLogoutScriptRevokesOlderOrMismatchedPreviousReuseOnlyInThatFamily() {
        for (long generation : new long[] {2, 3}) {
            seedFamily();
            lua.values.put("another-family", "untouched");
            error(() -> families.revokeBearer(fid, generation, "wrong"), AuthErrorCode.REFRESH_REUSED);
            assertThat(lua.values).doesNotContainKey(familyKey).containsEntry("another-family", "untouched");
            families.revokeBearer(fid, generation, "wrong"); // Retry after revocation is idempotent.
        }
    }

    private void seedFamily() {
        lua.values.put(familyKey, "{\"generation\":\"4\",\"digest\":\"current\",\"previousDigest\":\"previous\"}");
    }

    @Test
    void oauthBindingDiagnosticsDoNotConsumeOrExposeTheContext() {
        var outcomes = new java.util.ArrayList<com.jeeklee.loft.identity.application.enums.OAuthContextResult>();
        contexts.create(context(0));
        assertThat(contexts.consumeObserved(state, "c".repeat(64), outcomes::add))
                .isEmpty();
        assertThat(lua.values).containsKey(oauthKey);
        assertThat(contexts.consumeObserved(state, binding, outcomes::add)).isPresent();
        assertThat(contexts.consumeObserved(state, binding, outcomes::add)).isEmpty();
        assertThat(outcomes)
                .containsExactly(
                        com.jeeklee.loft.identity.application.enums.OAuthContextResult.BINDING,
                        com.jeeklee.loft.identity.application.enums.OAuthContextResult.OK,
                        com.jeeklee.loft.identity.application.enums.OAuthContextResult.MISSING);
    }

    @Test
    void verifiedFamilyAdmissionRequiresCurrentOrPreviousDigestWithoutMutatingStorage() {
        assertThat(families.verifies(fid, 4, "current")).isFalse();
        seedFamily();
        String original = lua.values.get(familyKey);
        assertThat(families.verifies(fid, 4, "current")).isTrue();
        assertThat(families.verifies(fid, 3, "previous")).isTrue();
        assertThat(families.verifies(fid, 4, "wrong")).isFalse();
        assertThat(families.verifies(fid, 3, "wrong")).isFalse();
        assertThat(families.verifies(fid, 2, "previous")).isFalse();
        assertThat(families.verifies(fid, 5, "current")).isFalse();
        assertThat(lua.values.get(familyKey)).isEqualTo(original);
    }

    private void unavailable(Runnable action) {
        error(action, AuthErrorCode.AUTH_UNAVAILABLE);
    }

    private void error(Runnable action, AuthErrorCode code) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(
                        AbstractException.class, e -> assertThat(e.errorCode()).isEqualTo(code));
    }
}
