package com.jeeklee.loft.playback.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.playback.application.port.SoundCloudMetadata;
import com.jeeklee.loft.studio.application.service.StudioAllocationService;
import com.jeeklee.loft.studio.application.service.StudioApplicationService;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import com.jeeklee.loft.support.PlaybackAudienceTestConfig;
import java.net.http.HttpResponse;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@IntegrationTest
@Import(PlaybackAudienceTestConfig.class)
@ActiveProfiles("e2e")
@TestPropertySource(properties = "loft.identity.admin-bootstrap.email=owner@example.com")
class StudioPlaylistApiIT {
    @MockitoBean
    SoundCloudMetadata soundcloud;

    @Autowired
    PlaybackAudienceTestConfig.Audience audience;

    @Autowired
    StudioApplicationService applications;

    @Autowired
    StudioAllocationService allocation;

    @Autowired
    ObjectMapper json;

    @Autowired
    org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Autowired
    com.jeeklee.loft.playback.application.service.PlaybackEngine engine;

    @LocalServerPort
    int port;

    LoftHttp http;
    String admin;

    @AfterEach
    void resetAudience() {
        audience.reset();
    }

    @BeforeEach
    void setup() {
        audience.reset();
        http = new LoftHttp(port);
        admin = http.devLogin("owner@example.com", "사장님");
        when(soundcloud.lookup(any())).thenAnswer(call -> {
            var url = call.getArgument(0, com.jeeklee.loft.playback.domain.model.channel.SoundCloudUrl.class);
            return new SoundCloudMetadata.TrackInfo(
                    url.value().endsWith("second") ? "2" : "1", url.value(), "Song", "Artist", null);
        });
    }

    @Test
    void publicPlaylistPermissionsDuplicatesPerformAndPlaybackFields() throws Exception {
        String guest = http.devLogin("playlist-guest@example.com", "손님");
        String path = "/api/studios/public-1/playlist";
        code(http.get(path, guest), 403, "PLY-005");
        code(send("POST", path, guest, song()), 403, "PLY-006");
        code(http.get("/api/admin/studio-playlists", guest), 403, "COM-403");
        var first = send("POST", path, admin, song());
        assertThat(first.statusCode()).as(first.body()).isEqualTo(201);
        String id = json.readTree(first.body()).path("id").asText();
        code(send("POST", path, admin, song()), 409, "PLY-016");
        code(send("POST", path, admin, song().replace("}", ",\"perform\":true}")), 400, "PLY-017");
        code(
                send("POST", path, admin, "{\"source\":\"UPLOAD\",\"uploadId\":\"" + UUID.randomUUID() + "\"}"),
                404,
                "PLY-013");
        audience.inside(true);
        assertThat(http.get(path, guest).statusCode()).isEqualTo(200);
        code(send("DELETE", path + "/" + id, guest, null), 403, "PLY-006");
        code(send("PUT", path + "/" + id + "/position", guest, "{\"index\":1}"), 403, "PLY-006");
        code(http.get(path + "/soundcloud/resolve?url=https://soundcloud.com/artist/song", guest), 403, "PLY-006");
        var second = send("POST", path, admin, song().replace("/song", "/second"));
        assertThat(second.statusCode()).as(second.body()).isEqualTo(201);
        // Feed the same authoritative occupancy transition the world adapter emits.
        audience.occupied(true);
        engine.occupancyChanged(com.jeeklee.loft.playback.domain.model.channel.ChannelId.studio("public-1"), true);
        send("PUT", path + "/" + id + "/position", admin, "{\"index\":0}");
        JsonNode playback =
                json.readTree(http.get("/api/studios/public-1/playback", admin).body());
        assertThat(playback.at("/nowPlaying/fromPlaylist").asBoolean()).isTrue();
        assertThat(playback.path("playlistIndex").asInt()).isEqualTo(1);
        assertThat(playback.path("playlistNext")).hasSize(1);
        assertThat(playback.path("playlistSize").asInt()).isEqualTo(2);
        assertThat(playback.path("upcoming")).isEmpty();
        String skip = "/api/studios/public-1/playback/skip";
        String expected = "{\"itemId\":\"" + id + "\"}";
        code(send("POST", skip, guest, expected), 403, "PLY-006");
        audience.inside(false);
        assertThat(send("POST", skip, admin, expected).statusCode()).isEqualTo(204);

        JsonNode summary =
                json.readTree(http.get("/api/admin/studio-playlists", admin).body());
        assertThat(summary).hasSize(2);
        assertThat(summary.get(0).path("count").asInt()).isEqualTo(2);
        assertThat(send("DELETE", path + "/" + id, admin, null).statusCode()).isEqualTo(204);
        String secondId = json.readTree(second.body()).path("id").asText();
        assertThat(send("DELETE", path + "/" + secondId, admin, null).statusCode())
                .isEqualTo(204);
    }

    @Test
    void allocatedOwnerCanManageOutsideButAdminAndGuestCannot() throws Exception {
        String owner = http.devLogin("playlist-owner@example.com", "주인");
        String guest = http.devLogin("playlist-outsider@example.com", "방문자");
        var ownerId = new MemberId(
                json.readTree(http.get("/api/me", owner).body()).path("id").asText());
        var approved = allocation.approve(
                applications.submit(ownerId, "재생목록", ""),
                new MemberId(UUID.randomUUID().toString()));
        String path = "/api/studios/" + approved.studioId().value() + "/playlist";
        var added = send("POST", path, owner, song());
        assertThat(added.statusCode()).as(added.body()).isEqualTo(201);
        assertThat(http.get(path, owner).statusCode()).isEqualTo(200);
        code(http.get(path, guest), 403, "PLY-005");
        code(send("POST", path, admin, song()), 403, "PLY-006");
        audience.inside(true);
        assertThat(http.get(path, guest).statusCode()).isEqualTo(200);
        code(send("POST", path, guest, song()), 403, "PLY-006");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"return", "revoke", "delete"})
    void endedAllocationClearsBothLanesAndReallocationHasFreshUnblockedChannel(String mode) throws Exception {
        String owner = http.devLogin("playlist-ended-" + mode + "@example.com", "이전주인");
        MemberId ownerId = new MemberId(
                json.readTree(http.get("/api/me", owner).body()).path("id").asText());
        MemberId approver = new MemberId(UUID.randomUUID().toString());
        var oldStudio = allocation.approve(applications.submit(ownerId, "이전 방", ""), approver);
        String oldPath = "/api/studios/" + oldStudio.studioId().value();
        assertThat(send("POST", oldPath + "/playlist", owner, song()).statusCode())
                .isEqualTo(201);
        audience.inside(true);
        assertThat(send("POST", oldPath + "/queue", owner, song()).statusCode()).isEqualTo(201);
        switch (mode) {
            case "return" -> allocation.returnStudio(ownerId);
            case "revoke" -> allocation.revoke(oldStudio.studioId(), approver, "회수");
            case "delete" ->
                assertThat(send("DELETE", "/api/me", owner, null).statusCode()).isEqualTo(204);
            default -> throw new AssertionError(mode);
        }
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM loft.playback_item WHERE channel_id = ?",
                        Integer.class,
                        "studio:" + oldStudio.studioId().value()))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM loft.playback_channel WHERE channel_id = ?",
                        Integer.class,
                        "studio:" + oldStudio.studioId().value()))
                .isZero();
        String nextOwner = http.devLogin("playlist-next-" + mode + "@example.com", "새주인");
        MemberId nextId = new MemberId(
                json.readTree(http.get("/api/me", nextOwner).body()).path("id").asText());
        var newStudio = allocation.approve(applications.submit(nextId, "새 방", ""), approver);
        assertThat(newStudio.location()).isEqualTo(oldStudio.location());
        assertThat(newStudio.studioId()).isNotEqualTo(oldStudio.studioId());
        String path = "/api/studios/" + newStudio.studioId().value() + "/playlist";
        var empty = http.get(path, nextOwner);
        assertThat(empty.statusCode()).as(empty.body()).isEqualTo(200);
        assertThat(json.readTree(empty.body()).path("items")).isEmpty();
        assertThat(send("POST", path, nextOwner, song()).statusCode()).isEqualTo(201);
    }

    private HttpResponse<String> send(String method, String path, String cookie, String body) {
        return http.send(method, path, cookie, body, true);
    }

    private static String song() {
        return "{\"source\":\"SOUNDCLOUD\",\"url\":\"https://soundcloud.com/artist/song\",\"durationMs\":60000}";
    }

    private static void code(HttpResponse<String> response, int status, String code) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        assertThat(response.body()).contains("\"code\":\"" + code + "\"");
    }
}
