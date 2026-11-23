package com.jeeklee.loft.identity.api.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.identity.api.support.IdentityFixtures;
import com.jeeklee.loft.identity.api.support.InMemoryUserRepository;
import com.jeeklee.loft.identity.domain.model.user.GoogleAccount;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;

/**
 * {@code /api/admin/**}: only a session with {@code ROLE_ADMIN} whose stored account is still an admin (KI-005).
 */
class CurrentAdminAuthorizationManagerTest {

    private final InMemoryUserRepository users = new InMemoryUserRepository();
    private final CurrentAdminAuthorizationManager manager = new CurrentAdminAuthorizationManager(users);

    @Test
    void aSessionAdminWhoIsStillAnAdminIsGranted() {
        User admin = users.save(user("0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a01").promoteToAdmin());

        assertThat(granted(session(admin.id().value(), "ROLE_USER", "ROLE_ADMIN")))
                .isTrue();
    }

    @Test
    void aDemotedAdminIsRefusedDespiteTheSessionSnapshot() {
        User demoted = users.save(user("0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a02"));

        assertThat(granted(session(demoted.id().value(), "ROLE_USER", "ROLE_ADMIN")))
                .isFalse();
    }

    @Test
    void aNewlyPromotedUserNeedsANewLogin() {
        User promoted = users.save(user("0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a03").promoteToAdmin());

        assertThat(granted(session(promoted.id().value(), "ROLE_USER"))).isFalse();
    }

    @Test
    void aDeletedAccountOrAPrincipalThatIsNoUserIdIsRefused() {
        assertThat(granted(session("0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a04", "ROLE_ADMIN")))
                .isFalse();
        assertThat(granted(session("not-a-user-id", "ROLE_ADMIN"))).isFalse();
    }

    @Test
    void anonymousAndMissingAuthenticationAreRefused() {
        Authentication anonymous = new AnonymousAuthenticationToken(
                "key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS"));

        assertThat(granted(anonymous)).isFalse();
        assertThat(granted(null)).isFalse();
    }

    private boolean granted(@Nullable Authentication authentication) {
        return manager.authorize(() -> authentication, new RequestAuthorizationContext(new MockHttpServletRequest()))
                .isGranted();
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
