package com.jeeklee.loft.identity.api.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;

/** The security chain in the production configuration (no profile), against the real container. */
@IntegrationTest
class SecurityConfigIT {

    @LocalServerPort
    int port;

    @Autowired
    DataSource dataSource;

    LoftHttp http;

    @BeforeEach
    void client() {
        http = new LoftHttp(port);
    }

    @Test
    void anonymousApiIs401JsonAndIssuesTheXsrfCookie() {
        HttpResponse<String> response = http.get("/api/me", null);

        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.headers().firstValue("Location")).isEmpty();
        assertThat(response.headers().firstValue("Content-Type"))
                .hasValueSatisfying(v -> assertThat(v).startsWith("application/json"));
        assertThat(response.body()).contains("\"code\":\"COM-401\"");
        assertThat(LoftHttp.setCookie(response, "XSRF-TOKEN"))
                .hasValueSatisfying(cookie -> assertThat(cookie)
                        .doesNotContainIgnoringCase("HttpOnly")
                        .containsIgnoringCase("SameSite=Lax")
                        .contains("Path=/"));
        assertThat(LoftHttp.setCookie(response, LoftHttp.SESSION_COOKIE))
                .as("no session for an anonymous 401")
                .isEmpty();
    }

    @Test
    void anonymousWebSocketPathIs401() {
        // The JDK client cannot send the Upgrade/Sec-WebSocket-* headers; the chain decides before the
        // handshake handler either way. RealtimeWebSocketIT covers a real handshake.
        HttpResponse<String> response = http.get("/ws", null);

        assertThat(response.statusCode()).isEqualTo(401);
    }

    @Test
    void unsafeRequestWithoutCsrfIs403() {
        HttpResponse<String> response = http.send("PUT", "/api/me/nickname", null, "{\"name\":\"루나\"}", false);

        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(response.body()).contains("\"code\":\"COM-403\"");
    }

    @Test
    void healthIsPublic() {
        HttpResponse<String> response = http.get("/actuator/health", null);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("\"status\":\"UP\"");
    }

    /** The production session cookie: LOFT_SESSION, HttpOnly, SameSite=Lax, Secure. */
    @Test
    void googleLoginStartsWithASecureHttpOnlyLaxSessionCookie() {
        HttpResponse<String> response = http.get("/oauth2/authorization/google", null);

        assertThat(response.statusCode()).isEqualTo(302);
        assertThat(response.headers().firstValue("Location"))
                .hasValueSatisfying(location -> assertThat(location)
                        .startsWith("https://accounts.google.com/")
                        .contains("redirect_uri=http://localhost:" + port + "/login/oauth2/code/google")
                        .contains("scope=openid%20email%20profile"));
        assertThat(LoftHttp.setCookie(response, LoftHttp.SESSION_COOKIE))
                .hasValueSatisfying(cookie -> assertThat(cookie)
                        .containsIgnoringCase("HttpOnly")
                        .containsIgnoringCase("SameSite=Lax")
                        .containsIgnoringCase("Secure"));
    }

    /** M2: an anonymous caller's OAuth2 state session lives 10 minutes, not the 30-day login lifetime. */
    @Test
    void preLoginSessionIsShortLived() throws Exception {
        HttpResponse<String> start = http.get("/oauth2/authorization/google", null);
        assertThat(LoftHttp.setCookie(start, LoftHttp.SESSION_COOKIE)).isPresent();

        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery("select max_inactive_interval from loft.spring_session")) {
            assertThat(rows.next()).isTrue();
            assertThat(rows.getInt(1)).isEqualTo(600);
            assertThat(rows.next()).isFalse();
        }
    }

    @Test
    void cancelledGoogleLoginGoesBackToLoginWithTheErrorCode() {
        HttpResponse<String> start = http.get("/oauth2/authorization/google", null);
        String session = LoftHttp.setCookie(start, LoftHttp.SESSION_COOKIE)
                .map(c -> c.substring(0, c.indexOf(';')))
                .orElseThrow();
        String state = start.headers().firstValue("Location").orElseThrow().replaceAll(".*[?&]state=([^&]+).*", "$1");

        HttpResponse<String> callback = http.get(
                "/login/oauth2/code/google?error=access_denied&error_description=nope&state=" + state, session);

        assertThat(callback.statusCode()).isEqualTo(302);
        assertThat(callback.headers().firstValue("Location"))
                .hasValueSatisfying(location -> assertThat(location).endsWith("/login?error=access_denied"));
    }

    @Test
    void logoutWithCsrfIs204EvenWithoutASession() {
        HttpResponse<String> response = http.send("POST", "/api/logout", null, null, true);

        assertThat(response.statusCode()).isEqualTo(204);
        assertThat(response.headers().firstValue("Location")).isEmpty();
    }
}
