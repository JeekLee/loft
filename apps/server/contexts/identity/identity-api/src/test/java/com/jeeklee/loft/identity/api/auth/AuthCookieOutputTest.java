package com.jeeklee.loft.identity.api.auth;

import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.identity.application.dto.*;
import com.jeeklee.loft.shared.support.security.utils.CookieUtil;
import java.time.*;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

class AuthCookieOutputTest {
    private final Instant now = Instant.parse("2026-11-30T00:00:00Z");

    @Test
    void formalCookiesHaveAbsoluteRemainingLifetimeAndClearTemp() {
        var response = new MockHttpServletResponse();
        new AuthCookieOutput(new CookieUtil(true), Clock.fixed(now, ZoneOffset.UTC))
                .formal(
                        response,
                        new AuthTokens(
                                new IssuedToken("access", now.plusSeconds(900)),
                                new IssuedToken("refresh", now.plusSeconds(1234))));
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        var headers = response.getHeaders("Set-Cookie");
        assertThat(headers).hasSize(3);
        assertThat(headers.get(0))
                .contains("__Host-LOFT_ACCESS=access", "Max-Age=900", "Path=/", "HttpOnly", "Secure", "SameSite=Lax")
                .doesNotContain("Domain=");
        assertThat(headers.get(1)).contains("Max-Age=1234");
        assertThat(headers.get(2)).contains("__Host-LOFT_TEMP=", "Max-Age=0");
    }

    @Test
    void explicitHttpModeAndSymmetricCleanup() {
        var output = new AuthCookieOutput(new CookieUtil(false), Clock.fixed(now, ZoneOffset.UTC));
        var temp = new MockHttpServletResponse();
        output.temporary(temp, new IssuedToken("temporary", now.plusSeconds(900)));
        assertThat(temp.getHeaders("Set-Cookie"))
                .anySatisfy(h -> assertThat(h).contains("LOFT_TEMP=temporary").doesNotContain("Secure", "__Host-"));
        assertThat(temp.getHeaders("Set-Cookie"))
                .filteredOn(h -> h.contains("Max-Age=0"))
                .hasSize(2);
        var oauth = new MockHttpServletResponse();
        output.oauth(oauth, "binding");
        assertThat(oauth.getHeader("Set-Cookie")).contains("LOFT_OAUTH=binding", "Max-Age=600");
        var logout = new MockHttpServletResponse();
        output.logout(logout);
        assertThat(logout.getHeaders("Set-Cookie"))
                .hasSize(4)
                .allSatisfy(h -> assertThat(h).contains("Max-Age=0", "Path=/", "HttpOnly", "SameSite=Lax"));
    }
}
