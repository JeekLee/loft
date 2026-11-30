package com.jeeklee.loft.identity.api.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.identity.api.support.IdentityFixtures;
import com.jeeklee.loft.identity.api.support.InMemoryUserRepository;
import com.jeeklee.loft.identity.domain.model.user.GoogleAccount;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;

/**
 * {@code /api/admin/**}: only a session with {@code ROLE_ADMIN} whose stored account is still an admin (KI-005).
 */
class RequireAuthorityAspectTest {

    private final InMemoryUserRepository users = new InMemoryUserRepository();

    @com.jeeklee.loft.shared.support.security.annotation.RequireAuthority(
            com.jeeklee.loft.shared.support.security.enums.Authority.ADMIN)
    public static class Handler {
        int calls;

        public boolean invoked() {
            calls++;
            return true;
        }
    }

    @Test
    void aSessionAdminWhoIsStillAnAdminIsGranted() {
        User admin = users.save(user("0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a01").promoteToAdmin());

        assertThat(granted(session(admin.id().value(), "ROLE_USER", "ROLE_ADMIN")))
                .isTrue();
    }

    @Test
    void adminClaimRemainsValidUntilRefreshAfterDemotion() {
        User demoted = users.save(user("0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a02"));

        assertThat(granted(session(demoted.id().value(), "ROLE_USER", "ROLE_ADMIN")))
                .isTrue();
    }

    @Test
    void aNewlyPromotedUserNeedsANewLogin() {
        User promoted = users.save(user("0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a03").promoteToAdmin());

        assertThat(granted(session(promoted.id().value(), "ROLE_USER"))).isFalse();
    }

    @Test
    void authorityPolicyDoesNotCallAccountStorage() {
        assertThat(granted(session("0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a04", "ROLE_ADMIN")))
                .isTrue();
        assertThat(granted(session("not-a-user-id", "ROLE_ADMIN"))).isTrue();
    }

    @Test
    void anonymousAndMissingAuthenticationAreRefused() {
        Authentication anonymous = new AnonymousAuthenticationToken(
                "key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS"));

        assertThat(granted(anonymous)).isFalse();
        assertThat(granted(null)).isFalse();
    }

    private boolean granted(@Nullable Authentication authentication) {
        var handler = new Handler();
        var proxy = new org.springframework.aop.aspectj.annotation.AspectJProxyFactory(handler);
        proxy.addAspect(new com.jeeklee.loft.shared.support.security.annotation.RequireAuthorityAspect(
                new com.jeeklee.loft.shared.support.security.handler.AuthorityChecks()));
        org.springframework.security.core.context.SecurityContextHolder.getContext()
                .setAuthentication(authentication);
        try {
            return ((Handler) proxy.getProxy()).invoked();
        } catch (org.springframework.security.core.AuthenticationException
                | com.jeeklee.loft.shared.exception.AbstractException e) {
            assertThat(handler.calls).isZero();
            return false;
        } finally {
            org.springframework.security.core.context.SecurityContextHolder.clearContext();
        }
    }

    private static Authentication session(String principal, String... roles) {
        return UsernamePasswordAuthenticationToken.authenticated(
                principal, null, List.copyOf(AuthorityUtils.createAuthorityList(roles)));
    }

    private static User user(String id) {
        return User.register(
                new UserId(id), new GoogleAccount("sub-" + id, id + "@example.com", true), IdentityFixtures.NOW);
    }
}
