package com.jeeklee.loft.playback.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import java.net.http.HttpResponse;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

/**
 * The playback HTTP endpoints on the real app (M5 P5): real sessions and security chain, PostgreSQL, the identity
 * adapter for the caller's name and role, and the world and upload adapters (M5 P6; no test client joins the world
 * here, so nobody is inside any channel; the audience and media paths are in {@code PlaybackRealtimeIT}). The full contract over fakes: {@link PlaybackControllerWebTest}.
 * Same context configuration as {@code StudioApiIT}, so the context is shared (KI-008).
 */
@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(properties = "loft.identity.admin-bootstrap.email=owner@example.com")
class PlaybackApiIT {

    @LocalServerPort
    int port;

    LoftHttp http;

    String admin;

    @BeforeEach
    void logIn() {
        http = new LoftHttp(port);
        admin = http.devLogin("owner@example.com", "사장님");
    }

    @Test
    void anonymousCallsAre401() {
        assertCode(http.get("/api/studios/public-1/playback", null), 401, "COM-401");
        assertCode(http.send("POST", "/api/studios/public-1/queue", null, youtube(), true), 401, "COM-401");
        assertCode(http.get("/api/playback/items/" + UUID.randomUUID() + "/media", null), 401, "COM-401");
        assertCode(http.get("/api/admin/hall-playlist", null), 401, "COM-401");
    }

    @Test
    void theHallPlaylistIsTheAdminsOnly() {
        String luna = http.devLogin("luna@example.com", "루나");

        assertCode(http.get("/api/admin/hall-playlist", luna), 403, "COM-403");
        assertCode(http.send("PUT", "/api/admin/hall-playlist/delay", luna, "{\"delayMs\":600}", true), 403, "COM-403");

        HttpResponse<String> hall = http.get("/api/admin/hall-playlist", admin);
        assertThat(hall.statusCode()).isEqualTo(200);
        assertThat(hall.body())
                .contains("\"channelId\":\"hall\"")
                .contains("\"nowPlaying\":null")
                .contains("\"upcoming\":[]")
                .contains("\"listenerDelayMs\":500");
    }

    @Test
    void anAdminSetsAPublicStudiosDelayAndItIsStored() {
        assertThat(http.send("PUT", "/api/studios/public-1/playback/delay", admin, "{\"delayMs\":800}", true)
                        .statusCode())
                .isEqualTo(204);

        HttpResponse<String> state = http.get("/api/studios/public-1/playback", admin);
        assertThat(state.statusCode()).isEqualTo(200);
        assertThat(state.body()).contains("\"channelId\":\"studio:public-1\"").contains("\"listenerDelayMs\":800");
    }

    @Test
    void someoneOutsideCannotReadOrAddUntilTheWorldSaysTheyAreInside() {
        String luna = http.devLogin("luna@example.com", "루나");

        assertCode(http.get("/api/studios/public-1/playback", luna), 403, "PLY-005");
        assertCode(http.send("POST", "/api/studios/public-1/queue", luna, youtube(), true), 403, "PLY-005");
        assertCode(http.get("/api/studios/" + UUID.randomUUID() + "/playback", luna), 404, "PLY-010");
    }

    @Test
    void withoutTheUploadBcNoUploadOrMediaIsFound() {
        assertCode(
                http.send(
                        "POST",
                        "/api/admin/hall-playlist",
                        admin,
                        "{\"uploadId\":\"" + UUID.randomUUID() + "\"}",
                        true),
                404,
                "PLY-013");
        assertCode(
                http.send(
                        "POST",
                        "/api/admin/hall-playlist",
                        admin,
                        "{\"source\":\"YOUTUBE\",\"uploadId\":\"" + UUID.randomUUID() + "\"}",
                        true),
                400,
                "COM-400");
        assertCode(http.get("/api/playback/items/" + UUID.randomUUID() + "/media", admin), 404, "PLY-007");
    }

    private static String youtube() {
        return "{\"source\":\"YOUTUBE\",\"url\":\"https://youtu.be/dQw4w9WgXcQ\"}";
    }

    private static void assertCode(HttpResponse<String> response, int status, String code) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        assertThat(response.body()).contains("\"code\":\"" + code + "\"");
    }
}
