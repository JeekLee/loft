package com.jeeklee.loft.identity.api.auth;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.identity.application.enums.AuthErrorCode;
import com.jeeklee.loft.identity.application.service.TokenIssuance;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.shared.support.security.utils.CookieUtil;
import jakarta.servlet.http.Cookie;
import java.time.Clock;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;

class AuthControllerTest {
    @ParameterizedTest
    @EnumSource(
            value = AuthErrorCode.class,
            names = {"REFRESH_INVALID", "REFRESH_REUSED", "AUTH_UNAVAILABLE", "REFRESH_RACE"})
    void onlyDefinitiveLogoutFailuresClearBrowserCookies(AuthErrorCode code) {
        var issuance = mock(TokenIssuance.class);
        var cookies = new CookieUtil(false);
        var csrf = CookieCsrfTokenRepository.withHttpOnlyFalse();
        var output = new AuthCookieOutput(cookies, Clock.systemUTC());
        var controller = new AuthController(issuance, output, cookies, csrf, new LoginLogout(output, csrf), List.of());
        var request = new MockHttpServletRequest();
        request.setCookies(new Cookie("LOFT_REFRESH", "fixture-bearer"));
        var response = new MockHttpServletResponse();
        var failure = ExceptionCreator.create(code);
        when(issuance.logout("fixture-bearer")).thenThrow(failure);
        assertThatThrownBy(() -> controller.logout(request, response)).isSameAs(failure);
        boolean definitive = code == AuthErrorCode.REFRESH_INVALID || code == AuthErrorCode.REFRESH_REUSED;
        if (definitive) {
            for (String name : List.of("LOFT_ACCESS", "LOFT_TEMP", "LOFT_REFRESH", "LOFT_OAUTH"))
                assertThat(response.getCookie(name).getMaxAge()).isZero();
            assertThat(response.getCookie("XSRF-TOKEN")).isNotNull();
        } else assertThat(response.getCookies()).isEmpty();
    }
}
