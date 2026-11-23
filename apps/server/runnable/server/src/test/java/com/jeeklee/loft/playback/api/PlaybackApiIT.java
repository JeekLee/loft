package com.jeeklee.loft.playback.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.playback.application.port.SoundCloudMetadata;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import com.jeeklee.loft.support.PlaybackAudienceTestConfig;
import java.net.http.HttpResponse;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * The playback HTTP endpoints on the real app (M5 P5): real sessions and security chain, PostgreSQL, the identity
 * adapter for the caller's name and role, and the world and upload adapters (M5 P6; no test client joins the world
 * here, so nobody is inside any channel; the audience and media paths are in {@code PlaybackRealtimeIT}). The full contract over fakes: {@link PlaybackControllerWebTest}.
 * Shares a primary test audience with the playlist/library API suites; real-world audience tests stay separate (KI-008, KI-069).
 */
@IntegrationTest
@Import(PlaybackAudienceTestConfig.class)
@ActiveProfiles("e2e")
@TestPropertySource(properties = "loft.identity.admin-bootstrap.email=owner@example.com")
class PlaybackApiIT {

    @MockitoBean
    SoundCloudMetadata soundcloud;

    @Autowired
    PlaybackAudienceTestConfig.Audience audience;

    @LocalServerPort
    int port;

    LoftHttp http;

    String admin;

    @AfterEach
    void resetAudience() {
        audience.reset();
    }

    @BeforeEach
    void logIn() {
        audience.reset();
        http = new LoftHttp(port);
        admin = http.devLogin("owner@example.com", "사장님");
    }

    @Test
    void anonymousCallsAre401() {
        assertCode(http.get("/api/studios/public-1/playback", null), 401, "COM-401");
        assertCode(http.send("POST", "/api/studios/public-1/queue", null, soundcloud(), true), 401, "COM-401");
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
        assertCode(http.send("POST", "/api/studios/public-1/queue", luna, soundcloud(), true), 403, "PLY-005");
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
                        "{\"source\":\"SOUNDCLOUD\",\"uploadId\":\"" + UUID.randomUUID() + "\"}",
                        true),
                400,
                "COM-400");
        assertCode(http.get("/api/playback/items/" + UUID.randomUUID() + "/media", admin), 404, "PLY-007");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "Listen to 산책 by 최강성윤 on #SoundCloud\nhttps://m.soundcloud.com/artist/track?si=1",
                "Listen to 산책\r\nhttps://soundcloud.com/artist/track\r\n뒤의 설명",
                "산책 https://soundcloud.com/artist/track.,;:!?)]}>\"'，。；：！？）］｝＞＂＇",
                "https://example.com/first 산책 https://soundcloud.com/artist/track"
            })
    void soundCloudQueueAndHallContract(String share) {
        audienceInside(true);
        assertSoundCloudQueueAndHallContract(share);
    }

    @Test
    void schedulerReadCannotRedirectAudienceGrant() throws Exception {
        Runnable pendingGrant = () -> audienceInside(true);
        var scheduler = Thread.ofPlatform()
                .start(() -> audience.isOccupied(
                        com.jeeklee.loft.playback.domain.model.channel.ChannelId.studio("public-2")));
        scheduler.join();
        pendingGrant.run();
        assertSoundCloudQueueAndHallContract("Listen to 산책\r\nhttps://soundcloud.com/artist/track\r\n뒤의 설명");
    }

    private void assertSoundCloudQueueAndHallContract(String share) {
        org.mockito.Mockito.when(soundcloud.lookup(org.mockito.ArgumentMatchers.any()))
                .thenAnswer(call -> {
                    var url = call.getArgument(0, com.jeeklee.loft.playback.domain.model.channel.SoundCloudUrl.class);
                    return new com.jeeklee.loft.playback.application.port.SoundCloudMetadata.TrackInfo(
                            "12345", url.value(), "Track", "Artist", "https://i1.sndcdn.com/art.jpg");
                });
        String luna = http.devLogin("soundcloud@example.com", "음악");
        String body = sc(share, ",\"durationMs\":120000");
        var added = http.send("POST", "/api/studios/public-2/queue", luna, body, true);
        assertThat(added.statusCode()).as(added.body()).isEqualTo(201);
        assertThat(added.body())
                .contains(
                        "\"source\":\"SOUNDCLOUD\"",
                        "\"sourceRef\":\"12345\"",
                        "\"sourceUrl\":\"https://soundcloud.com/artist/track\"",
                        "\"title\":\"Artist - Track\"",
                        "\"durationMs\":120000");
        assertCode(http.send("POST", "/api/admin/hall-playlist", luna, body, true), 403, "COM-403");
        var hall = http.send("POST", "/api/admin/hall-playlist", admin, body, true);
        assertThat(hall.statusCode()).as(hall.body()).isEqualTo(201);
        assertThat(hall.body()).contains("\"sourceUrl\":\"https://soundcloud.com/artist/track\"");
        // Restore the shared hall so the original empty-hall test remains independent.
        String id = com.jayway.jsonpath.JsonPath.read(hall.body(), "$.id");
        assertThat(http.send("DELETE", "/api/admin/hall-playlist/" + id, admin, null, true)
                        .statusCode())
                .isEqualTo(204);
    }

    @Test
    void soundCloudInvalidPrivateAndLengthFailures() {
        audienceInside(true);
        String luna = http.devLogin("soundcloud-validation@example.com", "검사");
        for (String duration : new String[] {"", ",\"durationMs\":999", ",\"durationMs\":1200001"}) {
            assertCode(
                    http.send(
                            "POST",
                            "/api/studios/public-1/queue",
                            luna,
                            sc("https://soundcloud.com/a/b", duration),
                            true),
                    400,
                    "PLY-003");
        }
        assertCode(
                http.send(
                        "POST",
                        "/api/studios/public-1/queue",
                        luna,
                        sc("Listen to 산책\nhttps://soundcloud.com/a/sets/b", ",\"durationMs\":1000"),
                        true),
                400,
                "PLY-014");
        org.mockito.Mockito.when(soundcloud.lookup(org.mockito.ArgumentMatchers.any()))
                .thenThrow(com.jeeklee.loft.shared.exception.ExceptionCreator.create(
                        com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode.INVALID_SOUNDCLOUD_URL));
        assertCode(
                http.send(
                        "POST",
                        "/api/studios/public-1/queue",
                        luna,
                        sc("https://soundcloud.com/a/private", ",\"durationMs\":1000"),
                        true),
                400,
                "PLY-014");
        assertCode(
                http.send(
                        "POST",
                        "/api/studios/public-1/queue",
                        luna,
                        sc("https://soundcloud.com/a/b", ",\"durationMs\":1000,\"perform\":true"),
                        true),
                400,
                "PLY-008");
    }

    @ParameterizedTest
    @ValueSource(strings = {"산책 by 최강성윤", "Listen https://soundcloud.com/a/sets/b"})
    void invalidShareTextKeepsExistingError(String share) {
        audienceInside(true);
        for (String endpoint : new String[] {"/api/studios/public-1/queue", "/api/admin/hall-playlist"}) {
            assertCode(http.send("POST", endpoint, admin, sc(share, ",\"durationMs\":120000"), true), 400, "PLY-014");
        }
    }

    /** A permission update is one volatile write; schedulers cannot redirect it to occupancy. */
    void audienceInside(boolean value) {
        audience.inside(value);
    }

    private static String sc(String url, String duration) {
        return "{\"source\":\"SOUNDCLOUD\",\"url\":\""
                + url.replace("\\", "\\\\")
                        .replace("\"", "\\\"")
                        .replace("\r", "\\r")
                        .replace("\n", "\\n") + "\"" + duration + "}";
    }

    private static String soundcloud() {
        return "{\"source\":\"SOUNDCLOUD\",\"url\":\"https://soundcloud.com/artist/dQw4w9WgXcQ\"}";
    }

    private static void assertCode(HttpResponse<String> response, int status, String code) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        assertThat(response.body()).contains("\"code\":\"" + code + "\"");
    }
}
