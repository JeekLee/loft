package com.jeeklee.loft.moderation;

import static com.jeeklee.loft.moderation.ModerationItSupport.assertCode;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.moderation.ModerationItSupport.Login;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

/**
 * With the M3 flag off (ruling R17, the production default) the moderation endpoints do not exist: 404 for a
 * logged-in, onboarded user, even for an admin. Rate limits elsewhere stay on (not tested here).
 *
 * <p>Flag off means its own cached Spring context and Hikari pool (KI-008): put later flag-off checks (V4's
 * {@code /api/voice/token}) in this class, with exactly these properties, instead of adding contexts.
 */
@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(properties = {"loft.identity.admin-bootstrap.email=owner@example.com", "loft.features.voice=false"})
class ModerationFeatureFlagIT {

    @LocalServerPort
    int port;

    @Autowired
    UserRepository users;

    @Test
    void endpointsAre404WhileTheFlagIsOff() {
        LoftHttp http = new LoftHttp(port);
        ModerationItSupport support = new ModerationItSupport(http, users);
        Login owner = support.login("owner@example.com", "Boss");
        String someone = UUID.randomUUID().toString();

        assertCode(http.get("/api/me/blocks", owner.session()), 404, "COM-404");
        assertCode(http.send("PUT", "/api/me/blocks/" + someone, owner.session(), null, true), 404, "COM-404");
        assertCode(http.send("DELETE", "/api/me/blocks/" + someone, owner.session(), null, true), 404, "COM-404");
        assertCode(
                http.send(
                        "POST",
                        "/api/reports",
                        owner.session(),
                        "{\"targetUserId\":\"" + someone + "\",\"reason\":\"SPAM\"}",
                        true),
                404,
                "COM-404");
        assertCode(http.get("/api/admin/reports", owner.session()), 404, "COM-404");
        // The rest of the API is untouched.
        assertThat(http.get("/api/me", owner.session()).statusCode()).isEqualTo(200);
    }
}
