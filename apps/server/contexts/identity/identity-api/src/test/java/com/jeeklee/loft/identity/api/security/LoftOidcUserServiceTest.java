package com.jeeklee.loft.identity.api.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.identity.api.config.AdminBootstrapProperties;
import com.jeeklee.loft.identity.api.support.IdentityFixtures;
import com.jeeklee.loft.identity.api.support.InMemoryUserRepository;
import com.jeeklee.loft.identity.application.service.GoogleLoginService;
import com.jeeklee.loft.identity.domain.model.user.GoogleAccount;
import com.jeeklee.loft.identity.domain.model.user.Role;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

class LoftOidcUserServiceTest {

    private static final Instant ISSUED = Instant.parse("2026-01-01T00:00:00Z");

    private final InMemoryUserRepository users = new InMemoryUserRepository();

    @Test
    void firstLoginRegistersAUserAndThePrincipalNameIsTheUserId() {
        OidcUser principal = load(null, "sub-1", "Luna@Example.com", true);

        User stored = users.findByGoogleSubject("sub-1").orElseThrow();
        assertThat(principal).isInstanceOf(LoftOidcUser.class);
        assertThat(principal.getName()).isEqualTo(stored.id().value());
        assertThat(((LoftOidcUser) principal).userId()).isEqualTo(stored.id().value());
        assertThat(stored.email()).isEqualTo("Luna@Example.com");
        assertThat(stored.role()).isEqualTo(Role.USER);
        assertThat(authorities(principal)).containsExactly("ROLE_USER");
    }

    @Test
    void secondLoginKeepsTheSameUser() {
        String first = load(null, "sub-1", "a@example.com", true).getName();
        String second = load(null, "sub-1", "b@example.com", true).getName();

        assertThat(second).isEqualTo(first);
        assertThat(users.findById(new UserId(first)).orElseThrow().email()).isEqualTo("b@example.com");
    }

    @Test
    void bootstrapEmailWithVerifiedEmailBecomesAdmin() {
        OidcUser principal = load("owner@example.com", "sub-1", "Owner@Example.com", true);

        assertThat(users.findByGoogleSubject("sub-1").orElseThrow().role()).isEqualTo(Role.ADMIN);
        assertThat(authorities(principal)).containsExactlyInAnyOrder("ROLE_USER", "ROLE_ADMIN");
    }

    @Test
    void bootstrapEmailWithoutVerificationStaysUser() {
        OidcUser principal = load("owner@example.com", "sub-1", "owner@example.com", false);

        assertThat(users.findByGoogleSubject("sub-1").orElseThrow().role()).isEqualTo(Role.USER);
        assertThat(authorities(principal)).containsExactly("ROLE_USER");
    }

    @Test
    void missingEmailClaimFailsTheLogin() {
        assertThatThrownBy(() -> load(null, "sub-1", null, true)).isInstanceOf(OAuth2AuthenticationException.class);
        assertThat(users.findByGoogleSubject("sub-1")).isEmpty();
    }

    /** U2: a login racing another write of the same user gets COM-409; that is a failed login, not a 500. */
    @Test
    void conflictWhileSavingTheUserFailsTheLoginWithServerError() {
        GoogleLoginService conflicting = new GoogleLoginService(users, null, IdentityFixtures.CLOCK) {
            @Override
            public User login(GoogleAccount account, @Nullable String adminBootstrapEmail) {
                throw ExceptionCreator.create(CommonErrorCode.CONFLICT);
            }
        };
        LoftOidcUserService service = new LoftOidcUserService(
                request -> new DefaultOidcUser(List.of(), request.getIdToken()),
                new com.jeeklee.loft.identity.application.service.GoogleLoginPresentationService(conflicting),
                new AdminBootstrapProperties(null));

        assertThatThrownBy(() -> service.loadUser(request("sub-1", "a@example.com", true)))
                .isInstanceOfSatisfying(
                        OAuth2AuthenticationException.class,
                        e -> assertThat(e.getError().getErrorCode()).isEqualTo("server_error"))
                .hasCauseInstanceOf(AbstractException.class);
    }

    private OidcUser load(
            @Nullable String bootstrapEmail, String subject, @Nullable String email, boolean emailVerified) {
        LoftOidcUserService service = new LoftOidcUserService(
                request -> new DefaultOidcUser(List.of(), request.getIdToken()),
                new com.jeeklee.loft.identity.application.service.GoogleLoginPresentationService(
                        IdentityFixtures.googleLogins(users)),
                new AdminBootstrapProperties(bootstrapEmail));
        return service.loadUser(request(subject, email, emailVerified));
    }

    private static OidcUserRequest request(String subject, @Nullable String email, boolean emailVerified) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("sub", subject);
        if (email != null) {
            claims.put("email", email);
        }
        claims.put("email_verified", emailVerified);
        OidcIdToken idToken = new OidcIdToken("id-token", ISSUED, ISSUED.plusSeconds(3600), claims);
        return new OidcUserRequest(google(), accessToken(), idToken);
    }

    private static ClientRegistration google() {
        return CommonOAuth2Provider.GOOGLE
                .getBuilder("google")
                .clientId("test-client-id")
                .clientSecret("test-client-secret")
                .build();
    }

    private static OAuth2AccessToken accessToken() {
        return new OAuth2AccessToken(
                OAuth2AccessToken.TokenType.BEARER, "access-token", ISSUED, ISSUED.plusSeconds(3600));
    }

    private static List<String> authorities(OidcUser principal) {
        return principal.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .toList();
    }
}
