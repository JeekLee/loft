package com.jeeklee.loft.shared.support.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.identity.api.security.IdentityAccountSecurityPolicy;
import com.jeeklee.loft.identity.api.support.IdentityFixtures;
import com.jeeklee.loft.identity.api.support.InMemoryUserRepository;
import com.jeeklee.loft.identity.domain.exception.IdentityErrorCode;
import com.jeeklee.loft.identity.domain.model.user.GoogleAccount;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.shared.exception.UnauthorizedException;
import com.jeeklee.loft.shared.support.security.filter.AccountStateFilter;
import com.jeeklee.loft.shared.support.security.filter.SecurityExceptionHandlerFilter;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;

class OnboardingGuardFilterTest {

    private final InMemoryUserRepository users = new InMemoryUserRepository();
    private @Nullable UnauthorizedException commenced;
    private @Nullable AbstractException denied;
    private final AccountStateFilter filter = new AccountStateFilter(new IdentityAccountSecurityPolicy(
            new com.jeeklee.loft.identity.application.service.AccountPresentationService(
                    new com.jeeklee.loft.identity.application.service.AccountService(
                            users, event -> {}, fact -> {}, java.time.Clock.systemUTC())),
            new org.springframework.web.servlet.handler.HandlerMappingIntrospector()));
    private final SecurityExceptionHandlerFilter exceptionHandler = new SecurityExceptionHandlerFilter(
            (response, status, code, exception) -> {
                response.setStatus(status);
                if (exception instanceof com.jeeklee.loft.shared.exception.UnauthorizedException) {
                    commenced = (com.jeeklee.loft.shared.exception.UnauthorizedException) exception;
                } else {
                    denied = (AbstractException) exception;
                }
            },
            java.util.List.of((request, exception) -> {
                if (exception
                        instanceof com.jeeklee.loft.shared.support.security.exception.AccountUnavailableException) {
                    var session = request.getSession(false);
                    if (session != null) session.invalidate();
                    SecurityContextHolder.clearContext();
                }
            }));

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @ParameterizedTest
    @CsvSource({"GET, /api/rooms", "POST, /api/studios", "GET, /ws", "PUT, /api/me", "GET, /api/me/nickname"})
    void userWithoutNicknameIsDeniedOutsideTheAllowList(String method, String path) throws Exception {
        authenticate(login());

        MockFilterChain chain = run(method, path);

        assertThat(chain.getRequest()).as("chain must stop").isNull();
        assertThat(denied).isNotNull();
        assertThat(denied)
                .isInstanceOfSatisfying(
                        AbstractException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(IdentityErrorCode.ONBOARDING_REQUIRED));
    }

    @ParameterizedTest
    @CsvSource({
        "GET, /api/me",
        "PUT, /api/me/nickname",
        "PUT, /api/me/avatar",
        "DELETE, /api/me",
        "POST, /api/logout",
        // M4: switching to another dev account while holding a not-onboarded session (e2e).
        "POST, /api/dev/login"
    })
    void userWithoutNicknameMayUseTheAllowList(String method, String path) throws Exception {
        authenticate(login());

        MockFilterChain chain = run(method, path);

        assertThat(chain.getRequest()).isNotNull();
        assertThat(denied).isNull();
    }

    @Test
    void onboardedUserPasses() throws Exception {
        User user = login();
        IdentityFixtures.nicknames(users).set(user.id(), "루나");
        IdentityFixtures.avatars(users).set(user.id(), IdentityFixtures.OTHER_LOOK);
        authenticate(user);

        assertThat(run("GET", "/api/rooms").getRequest()).isNotNull();
        assertThat(run("GET", "/ws").getRequest()).isNotNull();
    }

    /**
     * R5: a nickname and an avatar set in this session take effect at once; onboarding is not cached in the
     * principal. The nickname alone is not enough (M2 W4).
     */
    @Test
    void onboardingStepsDuringTheSessionTakeEffectOnTheNextRequest() throws Exception {
        User user = login();
        authenticate(user);
        assertThat(run("GET", "/api/rooms").getRequest()).isNull();

        IdentityFixtures.nicknames(users).set(user.id(), "루나");
        denied = null;
        assertThat(run("GET", "/api/rooms").getRequest()).isNull();
        assertThat(denied).isNotNull();
        assertThat(run("PUT", "/api/me/avatar").getRequest()).isNotNull();

        IdentityFixtures.avatars(users).set(user.id(), IdentityFixtures.OTHER_LOOK);
        denied = null;

        assertThat(run("GET", "/api/rooms").getRequest()).isNotNull();
    }

    @Test
    void deletedUserGets401AndTheSessionIsInvalidated() throws Exception {
        User user = login();
        authenticate(user);
        users.delete(user.id());
        MockHttpSession session = new MockHttpSession();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/me");
        request.setSession(session);
        MockFilterChain chain = new MockFilterChain();

        exceptionHandler.doFilter(
                request, new MockHttpServletResponse(), (req, res) -> filter.doFilter(req, res, chain));

        assertThat(chain.getRequest()).isNull();
        assertThat(commenced).isNotNull();
        assertThat(session.isInvalid()).isTrue();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void principalThatIsNotAUserIdIsTreatedAsGone() throws Exception {
        SecurityContextHolder.getContext()
                .setAuthentication(new TestingAuthenticationToken("not-a-uuid", null, List.of()));

        assertThat(run("GET", "/api/me").getRequest()).isNull();
        assertThat(commenced).isNotNull();
    }

    @Test
    void anonymousAndUnguardedPathsAreLeftToAuthorization() throws Exception {
        assertThat(run("GET", "/api/rooms").getRequest()).isNotNull();

        Authentication anonymous = new AnonymousAuthenticationToken(
                "key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS"));
        SecurityContextHolder.getContext().setAuthentication(anonymous);
        assertThat(run("GET", "/api/rooms").getRequest()).isNotNull();

        authenticate(login());
        assertThat(run("GET", "/actuator/health").getRequest()).isNotNull();
        assertThat(run("GET", "/login/oauth2/code/google").getRequest()).isNotNull();
        assertThat(commenced).isNull();
        assertThat(denied).isNull();
    }

    private User login() {
        return IdentityFixtures.googleLogins(users).login(new GoogleAccount("sub-1", "a@example.com", true), null);
    }

    private static void authenticate(User user) {
        TestingAuthenticationToken token =
                new TestingAuthenticationToken(user.id().value(), null, "ROLE_USER");
        SecurityContextHolder.getContext().setAuthentication(token);
    }

    private MockFilterChain run(String method, String path) throws Exception {
        MockFilterChain chain = new MockFilterChain();
        exceptionHandler.doFilter(
                new MockHttpServletRequest(method, path),
                new MockHttpServletResponse(),
                (req, res) -> filter.doFilter(req, res, chain));
        return chain;
    }
}
