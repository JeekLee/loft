package com.jeeklee.loft.identity.api.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.TestPropertySource;

/**
 * Review Focus 5 without nginx: with production's {@code forward-headers-strategy=framework} (Spring trusts
 * X-Forwarded-*), the login redirects still stay relative, so a forged X-Forwarded-Host/Proto cannot point
 * them at another host.
 */
@IntegrationTest
@TestPropertySource(properties = "server.forward-headers-strategy=framework")
class ForwardedHeadersIT {

    @LocalServerPort
    int port;

    @Test
    void loginFailureRedirectIgnoresForgedForwardedHost() {
        LoftHttp http = new LoftHttp(port);
        HttpResponse<String> start = http.get("/oauth2/authorization/google", null);
        String session = LoftHttp.setCookie(start, LoftHttp.SESSION_COOKIE)
                .map(c -> c.substring(0, c.indexOf(';')))
                .orElseThrow();
        String state = start.headers().firstValue("Location").orElseThrow().replaceAll(".*[?&]state=([^&]+).*", "$1");

        HttpResponse<String> callback = http.get(
                "/login/oauth2/code/google?error=access_denied&state=" + state,
                session,
                "X-Forwarded-Host",
                "evil.example",
                "X-Forwarded-Proto",
                "https");

        // ForwardedHeaderFilter's relative-redirect wrapper answers 303 See Other (fine for a GET navigation).
        assertThat(callback.statusCode()).isIn(302, 303);
        assertThat(callback.headers().firstValue("Location")).hasValue("/login?error=access_denied");
    }
}
