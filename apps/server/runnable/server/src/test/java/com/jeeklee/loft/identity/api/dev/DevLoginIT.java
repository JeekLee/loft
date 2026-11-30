package com.jeeklee.loft.identity.api.dev;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.domain.model.user.Role;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

/**
 * Logged-in flows over real HTTP and the real session store, using the dev login ({@code e2e} profile): session
 * cookie, onboarding gate, admin bootstrap, logout, deleted account.
 */
@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(properties = "loft.identity.admin-bootstrap.email=Owner@Example.com")
class DevLoginIT {

    @LocalServerPort
    int port;

    @Autowired
    UserRepository users;

    LoftHttp http;

    @BeforeEach
    void client() {
        http = new LoftHttp(port);
    }

    @Test
    void sessionCookieIsHttpOnlyLaxAndNotSecureOnPlainHttpProfiles() {
        HttpResponse<String> response = http.send(
                "POST", "/api/dev/login", null, "{\"email\":\"sessioncookieishttponlylaxandn@example.com\"}", true);

        assertThat(response.statusCode()).isEqualTo(204);
        assertThat(LoftHttp.setCookie(response, "LOFT_TEMP"))
                .hasValueSatisfying(cookie -> assertThat(cookie)
                        .containsIgnoringCase("HttpOnly")
                        .containsIgnoringCase("SameSite=Lax")
                        .doesNotContainIgnoringCase("Secure"));
    }

    @Test
    void userWithoutNicknameIsLimitedToTheOnboardingAllowList() {
        String session = http.devLogin("userwithoutnicknameislimitedto@example.com", null);

        HttpResponse<String> other = http.get("/api/rooms", session);
        assertThat(other.statusCode()).isEqualTo(403);
        assertThat(other.body()).contains("\"code\":\"SEC-001\"");
        assertThat(http.get("/ws", session).statusCode()).isEqualTo(403);
        // Allowed: passes the guard and reaches MeController.
        assertThat(http.get("/api/me", session).statusCode()).isNotIn(401, 403);
    }

    @Test
    void onboardedUserPassesTheGuard() {
        String session = http.devLogin("onboardeduserpassestheguard@example.com", "루나");

        assertThat(http.get("/api/rooms", session).statusCode()).isEqualTo(404);
        User user = users.findByGoogleSubject("dev:onboardeduserpassestheguard@example.com")
                .orElseThrow();
        assertThat(user.onboarded()).isTrue();
    }

    @Test
    void bootstrapEmailBecomesAdminOthersDoNot() {
        http.devLogin("owner@example.com", null);
        http.devLogin("someone@example.com", null);

        assertThat(users.findByGoogleSubject("dev:owner@example.com")
                        .orElseThrow()
                        .role())
                .isEqualTo(Role.ADMIN);
        assertThat(users.findByGoogleSubject("dev:someone@example.com")
                        .orElseThrow()
                        .role())
                .isEqualTo(Role.USER);
    }

    @Test
    void logoutEndsTheSession() {
        String session = http.devLogin("logoutendsthesession@example.com", "루나");
        assertThat(http.get("/api/rooms", session).statusCode()).isEqualTo(404);

        HttpResponse<String> logout = http.send("POST", "/api/logout", session, null, true);

        assertThat(logout.statusCode()).isEqualTo(204);
        assertThat(LoftHttp.setCookie(logout, "LOFT_ACCESS"))
                .hasValueSatisfying(cookie -> assertThat(cookie).containsIgnoringCase("Max-Age=0"));
        assertThat(http.get("/api/rooms", session).statusCode()).isEqualTo(404);
        assertThat(http.send("POST", "/api/auth/refresh", session, null, true).statusCode())
                .isEqualTo(401);
    }

    @Test
    void logoutWithoutCsrfIs403AndKeepsTheSession() {
        String session = http.devLogin("logoutwithoutcsrfis403andkeeps@example.com", "루나");

        assertThat(http.send("POST", "/api/logout", session, null, false).statusCode())
                .isEqualTo(403);
        assertThat(http.get("/api/rooms", session).statusCode()).isEqualTo(404);
    }

    @Test
    void deletedAccountsSessionIsRejectedAndInvalidated() {
        String session = http.devLogin("deletedaccountssessionisreject@example.com", "루나");
        users.delete(users.findByGoogleSubject("dev:deletedaccountssessionisreject@example.com")
                .orElseThrow()
                .id());

        HttpResponse<String> response = http.get("/api/rooms", session);

        assertThat(response.statusCode()).isEqualTo(404);
        assertThat(http.send("POST", "/api/auth/refresh", session, null, true).statusCode())
                .isEqualTo(401);
        // Re-creating an account with the same subject does not revive the old session.
        http.devLogin("deletedaccountssessionisreject@example.com", "루나");
        assertThat(http.get("/api/rooms", session).statusCode()).isEqualTo(404);
        assertThat(http.send("POST", "/api/auth/refresh", session, null, true).statusCode())
                .isEqualTo(401);
    }
}
