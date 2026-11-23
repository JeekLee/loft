package com.jeeklee.loft.moderation;

import static com.jeeklee.loft.moderation.ModerationItSupport.assertCode;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.api.realtime.WorldRuntime;
import com.jeeklee.loft.api.realtime.WorldSocketTestClient;
import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.moderation.ModerationItSupport.Login;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

/**
 * With the M3 flag off (ruling R17, the production default) the moderation endpoints do not exist: 404 for a
 * logged-in, onboarded user, even for an admin, and no VoiceAudibleSet reaches a world socket. Rate limits elsewhere
 * stay on (not tested here).
 *
 * <p>Flag off means its own cached Spring context and Hikari pool (KI-008): put later flag-off checks (V4's
 * {@code /api/voice/token}) in this class, with exactly these properties, instead of adding contexts. {@code
 * MessageFeatureFlagIT} (M22) declares the same properties to share this context.
 */
@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(
        properties = {
            "loft.identity.admin-bootstrap.email=owner@example.com",
            "loft.features.voice=false",
            "loft.features.messages=false"
        })
class ModerationFeatureFlagIT {

    @LocalServerPort
    int port;

    @Autowired
    UserRepository users;

    @Autowired
    WorldRuntime world;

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

    /** M3 V5: the world still computes audible sets, but none reaches the wire while voice is off. */
    @Test
    void noVoiceFramesWhileTheFlagIsOff() throws Exception {
        LoftHttp http = new LoftHttp(port);
        WorldSocketTestClient luna = WorldSocketTestClient.connect(port, http.devLogin("luna@example.com", "루나"));
        WorldSocketTestClient sol = WorldSocketTestClient.connect(port, http.devLogin("sol@example.com", "솔라"));
        String lunaId = luna.join().getSnapshot().getSelfUserId();
        String solId = sol.join().getSnapshot().getSelfUserId();
        try {
            luna.next(ServerMessage::hasPresenceJoined); // both are in, 32 px apart: they would hear each other
            luna.assertNothing(ServerMessage::hasVoiceAudibleSet, 1000);
            assertThat(sol.received()).noneMatch(ServerMessage::hasVoiceAudibleSet);
        } finally {
            luna.close();
            sol.close();
            world.tell(new WorldCommand.Leave(new ParticipantId(lunaId)));
            world.tell(new WorldCommand.Leave(new ParticipantId(solId)));
        }
    }
}
