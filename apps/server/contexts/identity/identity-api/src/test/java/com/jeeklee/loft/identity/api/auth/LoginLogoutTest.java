package com.jeeklee.loft.identity.api.auth;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.identity.application.port.SocketLogins;
import com.jeeklee.loft.identity.application.service.TokenIssuance;
import com.jeeklee.loft.shared.support.security.utils.CookieUtil;
import jakarta.servlet.http.Cookie;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.*;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;

class LoginLogoutTest {
    @Test
    void revokesBeforeClosingOnlyTheCurrentFamilyAndRegeneratesCsrfWithoutSession() {
        var issuance = mock(TokenIssuance.class);
        var sockets = mock(SocketLogins.class);
        var csrf = CookieCsrfTokenRepository.withHttpOnlyFalse();
        var output = new AuthCookieOutput(new CookieUtil(false), Clock.systemUTC());
        var controller = new AuthController(
                issuance,
                output,
                new CookieUtil(false),
                csrf,
                new LoginLogout(output, csrf),
                java.util.List.of(sockets::closeFamily));
        var request = new MockHttpServletRequest("POST", "/api/logout");
        request.setCookies(new Cookie("LOFT_REFRESH", "bearer"));
        var response = new MockHttpServletResponse();
        when(issuance.logout("bearer")).thenReturn("family");
        controller.logout(request, response);
        var order = inOrder(issuance, sockets);
        order.verify(issuance).logout("bearer");
        order.verify(sockets).closeFamily("family");
        verifyNoMoreInteractions(sockets);
        assertThat(request.getSession(false)).isNull();
        assertThat(response.getHeaders("Set-Cookie")).hasSize(5);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
    }

    @Test
    void dependencyFailureCannotLookLikeSuccessfulLogoutOrClearCookies() {
        var issuance = mock(TokenIssuance.class);
        var sockets = mock(SocketLogins.class);
        var csrf = CookieCsrfTokenRepository.withHttpOnlyFalse();
        var output = new AuthCookieOutput(new CookieUtil(false), Clock.systemUTC());
        var controller = new AuthController(
                issuance,
                output,
                new CookieUtil(false),
                csrf,
                new LoginLogout(output, csrf),
                java.util.List.of(sockets::closeFamily));
        var request = new MockHttpServletRequest();
        request.setCookies(new Cookie("LOFT_REFRESH", "bearer"));
        var response = new MockHttpServletResponse();
        var failure = com.jeeklee.loft.shared.exception.ExceptionCreator.create(
                com.jeeklee.loft.identity.application.enums.AuthErrorCode.AUTH_UNAVAILABLE);
        when(issuance.logout("bearer")).thenThrow(failure);
        assertThatThrownBy(() -> controller.logout(request, response)).isSameAs(failure);
        verifyNoInteractions(sockets);
        assertThat(response.getHeaders("Set-Cookie")).isEmpty();
    }
}
