package dev.jeeklee.loft.identity.api.security;

import static org.assertj.core.api.Assertions.assertThat;

import dev.jeeklee.loft.identity.api.support.IdentityFixtures;
import dev.jeeklee.loft.identity.api.support.InMemoryUserRepository;
import dev.jeeklee.loft.identity.domain.model.GoogleAccount;
import dev.jeeklee.loft.identity.domain.model.User;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;

/** Post-login redirects: fixed, host-relative targets only (no saved request, no echoed user input). */
class LoginRedirectHandlersTest {

    private final InMemoryUserRepository users = new InMemoryUserRepository();

    @Test
    void userWithoutNicknameGoesToOnboarding() throws Exception {
        User user = login();

        assertThat(successRedirect(user.id().value())).isEqualTo("/onboarding");
    }

    @Test
    void onboardedUserGoesHome() throws Exception {
        User user = login();
        IdentityFixtures.nicknames(users).set(user.id(), "루나");

        assertThat(successRedirect(user.id().value())).isEqualTo("/");
    }

    @Test
    void successIgnoresForwardedHostAndContinueParameters() throws Exception {
        User user = login();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/login/oauth2/code/google");
        request.addHeader("X-Forwarded-Host", "evil.example");
        request.setParameter("continue", "https://evil.example/");
        MockHttpServletResponse response = new MockHttpServletResponse();

        new LoginSuccessHandler(users)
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
        new LoginSuccessHandler(users)
                .onAuthenticationSuccess(
                        new MockHttpServletRequest("GET", "/login/oauth2/code/google"),
                        response,
                        new TestingAuthenticationToken(principalName, null, List.of()));
        return String.valueOf(response.getRedirectedUrl());
    }
}
