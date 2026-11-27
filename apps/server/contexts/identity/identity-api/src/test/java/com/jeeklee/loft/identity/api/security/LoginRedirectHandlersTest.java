package com.jeeklee.loft.identity.api.security;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.jeeklee.loft.identity.api.support.IdentityFixtures;
import com.jeeklee.loft.identity.api.support.InMemoryUserRepository;
import com.jeeklee.loft.identity.domain.model.user.GoogleAccount;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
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
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;

/** Post-login redirects: fixed, host-relative targets only (no saved request, no echoed user input). */
class LoginRedirectHandlersTest {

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

    /** M2: the short pre-login session (OAuth2 state only) gets the full login lifetime back. */
    @Test
    void successRestoresTheLoginSessionLifetime() throws Exception {
        User user = login();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/login/oauth2/code/google");
        MockHttpSession session = new MockHttpSession();
        session.setMaxInactiveInterval(600);
        request.setSession(session);

        new LoginSuccessHandler(
                        new com.jeeklee.loft.identity.application.service.AccountPresentationService(
                                new com.jeeklee.loft.identity.application.service.AccountService(
                                        users, event -> {}, fact -> {}, java.time.Clock.systemUTC())),
                        SESSION_TIMEOUT)
                .onAuthenticationSuccess(
                        request,
                        new MockHttpServletResponse(),
                        new TestingAuthenticationToken(user.id().value(), null, List.of()));

        assertThat(session.getMaxInactiveInterval()).isEqualTo((int) SESSION_TIMEOUT.toSeconds());
    }

    /** I2: the operator sees why a login failed (class, code, sanitized description, cause), never a token. */
    @Test
    void failureIsLoggedAtWarnWithClassCodeDescriptionAndCause() throws Exception {
        OAuth2AuthenticationException failure = new OAuth2AuthenticationException(
                new OAuth2Error(
                        "invalid_token_response", "redirect_uri_mismatch\r\nforged: line " + "x".repeat(400), null),
                "token endpoint said no",
                new IllegalStateException("upstream 400"));

        new LoginFailureHandler()
                .onAuthenticationFailure(new MockHttpServletRequest(), new MockHttpServletResponse(), failure);

        assertThat(failureLogs.list).hasSize(1);
        ILoggingEvent event = failureLogs.list.get(0);
        assertThat(event.getLevel()).isEqualTo(Level.WARN);
        String message = event.getFormattedMessage();
        assertThat(message)
                .contains("OAuth2AuthenticationException")
                .contains("code=invalid_token_response")
                .contains("redirect_uri_mismatch")
                .contains("cause=java.lang.IllegalStateException")
                .doesNotContain("\r")
                .doesNotContain("\n")
                .doesNotContain("x".repeat(250));
        assertThat(event.getThrowableProxy())
                .as("no stack trace: messages could carry provider text")
                .isNull();
    }

    @Test
    void wrappedUseCaseErrorIsLoggedWithItsCode() throws Exception {
        OAuth2AuthenticationException failure = new OAuth2AuthenticationException(
                new OAuth2Error("server_error"), "COM-409", ExceptionCreator.create(CommonErrorCode.CONFLICT));

        new LoginFailureHandler()
                .onAuthenticationFailure(new MockHttpServletRequest(), new MockHttpServletResponse(), failure);

        assertThat(failureLogs.list.get(0).getFormattedMessage())
                .contains("code=server_error")
                .contains("COM-409");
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
                        SESSION_TIMEOUT)
                .onAuthenticationSuccess(
                        request,
                        response,
                        new TestingAuthenticationToken(user.id().value(), null, List.of()));

        assertThat(response.getRedirectedUrl()).isEqualTo("/onboarding");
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

        assertThat(response.getRedirectedUrl()).isEqualTo(expected);
    }

    @Test
    void failureCodeLongerThan64IsDropped() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        new LoginFailureHandler()
                .onAuthenticationFailure(
                        new MockHttpServletRequest(),
                        response,
                        new OAuth2AuthenticationException(new OAuth2Error("a".repeat(65))));

        assertThat(response.getRedirectedUrl()).isEqualTo("/login?error");
    }

    @Test
    void nonOAuth2FailureIsBareError() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        new LoginFailureHandler()
                .onAuthenticationFailure(new MockHttpServletRequest(), response, new BadCredentialsException("x"));

        assertThat(response.getRedirectedUrl()).isEqualTo("/login?error");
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
                        SESSION_TIMEOUT)
                .onAuthenticationSuccess(
                        new MockHttpServletRequest("GET", "/login/oauth2/code/google"),
                        response,
                        new TestingAuthenticationToken(principalName, null, List.of()));
        return String.valueOf(response.getRedirectedUrl());
    }
}
