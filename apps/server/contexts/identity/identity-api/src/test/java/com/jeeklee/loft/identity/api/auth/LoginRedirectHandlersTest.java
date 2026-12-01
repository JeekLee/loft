package com.jeeklee.loft.identity.api.auth;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.jeeklee.loft.identity.api.support.IdentityFixtures;
import com.jeeklee.loft.identity.api.support.InMemoryUserRepository;
import com.jeeklee.loft.identity.domain.model.user.GoogleAccount;
import com.jeeklee.loft.identity.domain.model.user.User;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.slf4j.LoggerFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;

/** Post-login redirects: fixed, host-relative targets only (no saved request, no echoed user input). */
class LoginRedirectHandlersTest {

    @ParameterizedTest
    @CsvSource({"/", "/onboarding", "/login?error=access_denied", "/login?error=temporarily_unavailable"})
    void redirectsRemainRelativeBehindForwardedHeaderFilter(String target) throws Exception {
        var request = new MockHttpServletRequest("GET", "/login/oauth2/code/google");
        request.addHeader("X-Forwarded-Host", "evil.example");
        request.addHeader("X-Forwarded-Proto", "https");
        var response = new MockHttpServletResponse();
        new org.springframework.web.filter.ForwardedHeaderFilter()
                .doFilter(
                        request,
                        response,
                        (incoming, outgoing) ->
                                LoginRedirects.send((jakarta.servlet.http.HttpServletResponse) outgoing, target));
        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getHeader("Location")).isEqualTo(target);
        assertThat(response.isCommitted()).isTrue();
    }

    private static final Duration SESSION_TIMEOUT = Duration.ofDays(30);

    private final Logger failureLogger = (Logger) LoggerFactory.getLogger(LoginFailureHandler.class);
    private final ListAppender<ILoggingEvent> failureLogs = new ListAppender<>();

    @BeforeEach
    void captureFailureLogs() {
        failureLogs.start();
        failureLogger.addAppender(failureLogs);
    }

    @AfterEach
    void releaseFailureLogs() {
        failureLogger.detachAppender(failureLogs);
        failureLogs.stop();
    }

    @Test
    void providerMessagesNeverReachLogs() throws Exception {
        new LoginFailureHandler()
                .onAuthenticationFailure(
                        new MockHttpServletRequest(),
                        new MockHttpServletResponse(),
                        new OAuth2AuthenticationException(
                                new OAuth2Error("invalid_token_response", "SECRET-TOKEN", null),
                                "SECRET-CODE",
                                new IllegalStateException("SECRET-CAUSE")));
        assertThat(failureLogs.list).hasSize(1);
        assertThat(failureLogs.list.getFirst().getFormattedMessage()).isEqualTo("Login failed: oauth=true");
        assertThat(failureLogs.list.getFirst().getThrowableProxy()).isNull();
    }

    private final InMemoryUserRepository users = new InMemoryUserRepository();

    @Test
    void userWithoutNicknameGoesToOnboarding() throws Exception {
        User user = login();

        assertThat(successRedirect(user.id().value())).isEqualTo("/onboarding");
    }

    @Test
    void userWithNicknameButNoAvatarGoesToOnboarding() throws Exception {
        User user = login();
        IdentityFixtures.nicknames(users).set(user.id(), "루나");

        assertThat(successRedirect(user.id().value())).isEqualTo("/onboarding");
    }

    @Test
    void onboardedUserGoesHome() throws Exception {
        User user = login();
        IdentityFixtures.nicknames(users).set(user.id(), "루나");
        IdentityFixtures.avatars(users).set(user.id(), IdentityFixtures.OTHER_LOOK);

        assertThat(successRedirect(user.id().value())).isEqualTo("/");
    }

    @Test
    void successIgnoresAContinueParameter() throws Exception {
        // Forged X-Forwarded-Host is covered against the real ForwardedHeaderFilter in ForwardedHeadersIT.
        User user = login();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/login/oauth2/code/google");
        request.setParameter("continue", "https://evil.example/");
        MockHttpServletResponse response = new MockHttpServletResponse();

        new LoginSuccessHandler(
                        new com.jeeklee.loft.identity.application.service.AccountPresentationService(
                                new com.jeeklee.loft.identity.application.service.AccountService(
                                        users, event -> {}, fact -> {}, java.time.Clock.systemUTC())),
                        issuance(),
                        new AuthCookieOutput(
                                new com.jeeklee.loft.shared.support.security.utils.CookieUtil(false),
                                IdentityFixtures.CLOCK),
                        org.springframework.security.web.csrf.CookieCsrfTokenRepository.withHttpOnlyFalse())
                .onAuthenticationSuccess(
                        request,
                        response,
                        new TestingAuthenticationToken(user.id().value(), null, List.of()));

        assertThat(response.getHeader("Location")).isEqualTo("/onboarding");
    }

    @ParameterizedTest
    @CsvSource({
        "access_denied, /login?error=access_denied",
        "invalid_user_info_response, /login?error=invalid_user_info_response",
        "Access_Denied, /login?error",
        "'access_denied&x=1', /login?error",
        "'<script>', /login?error",
    })
    void failureCarriesOnlyASafeOAuth2ErrorCode(String code, String expected) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        new LoginFailureHandler()
                .onAuthenticationFailure(
                        new MockHttpServletRequest("GET", "/login/oauth2/code/google"),
                        response,
                        new OAuth2AuthenticationException(new OAuth2Error(code, "user said <b>no</b>", null)));

        assertThat(response.getHeader("Location")).isEqualTo(expected);
    }

    @Test
    void failureCodeLongerThan64IsDropped() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        new LoginFailureHandler()
                .onAuthenticationFailure(
                        new MockHttpServletRequest(),
                        response,
                        new OAuth2AuthenticationException(new OAuth2Error("a".repeat(65))));

        assertThat(response.getHeader("Location")).isEqualTo("/login?error");
    }

    @Test
    void nonOAuth2FailureIsBareError() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        new LoginFailureHandler()
                .onAuthenticationFailure(new MockHttpServletRequest(), response, new BadCredentialsException("x"));

        assertThat(response.getHeader("Location")).isEqualTo("/login?error");
    }

    private com.jeeklee.loft.identity.application.service.TokenIssuance issuance() {
        var issuance = org.mockito.Mockito.mock(com.jeeklee.loft.identity.application.service.TokenIssuance.class);
        var token = new com.jeeklee.loft.identity.application.dto.IssuedToken(
                "test-token", IdentityFixtures.NOW.plusSeconds(900));
        org.mockito.Mockito.when(issuance.temporary(org.mockito.ArgumentMatchers.anyString()))
                .thenReturn(token);
        org.mockito.Mockito.when(issuance.issue(org.mockito.ArgumentMatchers.anyString()))
                .thenReturn(new com.jeeklee.loft.identity.application.dto.AuthTokens(token, token));
        return issuance;
    }

    private User login() {
        return IdentityFixtures.googleLogins(users).login(new GoogleAccount("sub-1", "a@example.com", true), null);
    }

    private String successRedirect(String principalName) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        new LoginSuccessHandler(
                        new com.jeeklee.loft.identity.application.service.AccountPresentationService(
                                new com.jeeklee.loft.identity.application.service.AccountService(
                                        users, event -> {}, fact -> {}, java.time.Clock.systemUTC())),
                        issuance(),
                        new AuthCookieOutput(
                                new com.jeeklee.loft.shared.support.security.utils.CookieUtil(false),
                                IdentityFixtures.CLOCK),
                        org.springframework.security.web.csrf.CookieCsrfTokenRepository.withHttpOnlyFalse())
                .onAuthenticationSuccess(
                        new MockHttpServletRequest("GET", "/login/oauth2/code/google"),
                        response,
                        new TestingAuthenticationToken(principalName, null, List.of()));
        return String.valueOf(response.getHeader("Location"));
    }
}
