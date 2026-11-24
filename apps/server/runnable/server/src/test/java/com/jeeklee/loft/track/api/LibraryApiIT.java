package com.jeeklee.loft.track.api;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.*;
import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.playback.application.port.*;
import com.jeeklee.loft.playback.application.service.QueueService;
import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.support.*;
import com.jeeklee.loft.track.application.dto.CoverInput;
import com.jeeklee.loft.track.application.dto.TrackMeta;
import com.jeeklee.loft.track.application.service.*;
import com.jeeklee.loft.track.application.testing.Mp3Fixtures;
import java.io.ByteArrayInputStream;
import java.net.http.HttpResponse;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@IntegrationTest
@Import(PlaybackAudienceTestConfig.class)
@ActiveProfiles("e2e")
@TestPropertySource(properties = "loft.identity.admin-bootstrap.email=owner@example.com")
class LibraryApiIT {
    static final ObjectMapper JSON = new ObjectMapper();
    static final String BASE = "/api/library";

    @MockitoBean
    SoundCloudMetadata soundcloud;

    @Autowired
    PlaybackAudienceTestConfig.Audience audience;

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    UserRepository users;

    @Autowired
    TrackService uploads;

    @Autowired
    QueueService queues;

    @Autowired
    com.jeeklee.loft.track.application.service.LibraryService library;

    @Autowired
    com.jeeklee.loft.playback.application.service.StudioPlaylistService playlists;

    @Autowired
    com.jeeklee.loft.studio.application.service.StudioAllocationService allocation;

    @Autowired
    com.jeeklee.loft.studio.application.service.StudioApplicationService applications;

    @Autowired
    com.jeeklee.loft.playback.application.service.PlaybackEngine engine;

    LoftHttp http;
    String session;
    String owner;

    @BeforeEach
    void setup() {
        audience.reset();
        http = new LoftHttp(port);
        session = http.devLogin("library@example.com", "가방");
        owner = users.findByGoogleSubject("dev:library@example.com")
                .orElseThrow()
                .id()
                .value();
        audience.inside(true);
        metadata();
        cleanPublic("public-1");
        cleanPublic("public-2");
    }

    @AfterEach
    void cleanup() {
        try {
            cleanPublic("public-1");
            cleanPublic("public-2");
        } finally {
            audience.reset();
        }
    }

    void cleanPublic(String studio) {
        audience.inside(true);
        var actor = new com.jeeklee.loft.playback.application.dto.Actor(
                new com.jeeklee.loft.playback.domain.model.common.MemberId(owner), "가방", true);
        var channel = ChannelId.studio(studio);
        for (var item : playlists.get(actor, channel).items()) playlists.remove(actor, channel, item.id());
        var state = queues.state(actor, channel);
        for (var item : state.upcoming()) queues.remove(actor, channel, item.id());
        if (state.nowPlaying() != null)
            queues.remove(actor, channel, state.nowPlaying().item().id());
    }

    void metadata() {
        doReturn(new SoundCloudMetadata.TrackInfo(
                        "12345", "https://soundcloud.com/artist/track", "산책 by Artist", " Artist ", null))
                .when(soundcloud)
                .lookup(any());
    }

    HttpResponse<String> send(String method, String path, Object body) {
        return http.send(method, BASE + path, session, body == null ? null : json(body), true);
    }

    HttpResponse<String> save(List<String> folders) {
        return send(
                "POST",
                "/items/soundcloud",
                Map.of("url", "https://soundcloud.com/a/b", "durationMs", 120000, "folderIds", folders));
    }

    String folder(String name, String parent) {
        Map<String, Object> body = new HashMap<>();
        body.put("name", name);
        body.put("parentId", parent);
        var r = send("POST", "/folders", body);
        assertThat(r.statusCode()).as(r.body()).isEqualTo(201);
        return tree(r).path("id").asText();
    }

    static String json(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    static JsonNode tree(HttpResponse<String> r) {
        try {
            return JSON.readTree(r.body());
        } catch (Exception e) {
            throw new IllegalStateException(r.body(), e);
        }
    }

    static void code(HttpResponse<String> r, int status, String code) {
        assertThat(r.statusCode()).as(r.body()).isEqualTo(status);
        assertThat(tree(r).path("code").asText()).isEqualTo(code);
        assertThat(tree(r).path("timestamp").asText()).endsWith("Z");
    }

    String bagSong(String key) {
        return bagSong(owner, key);
    }

    String bagSong(String user, String key) {
        String url = "https://soundcloud.com/artist/" + key;
        return library.saveSoundCloud(
                        UUID.fromString(user),
                        new com.jeeklee.loft.track.application.port.TrackPlayback.Resolved(
                                url, key, key, "Artist", null),
                        120000,
                        List.of())
                .item()
                .id()
                .toString();
    }

    void distinctMetadata() {
        doAnswer(call -> {
                    String url = call.getArgument(0, com.jeeklee.loft.playback.domain.model.channel.SoundCloudUrl.class)
                            .value();
                    return new SoundCloudMetadata.TrackInfo(
                            url.substring(url.lastIndexOf('/') + 1), url, "Song", "Artist", null);
                })
                .when(soundcloud)
                .lookup(any());
    }

    HttpResponse<String> batch(String studio, String target, List<String> ids) {
        return send("POST", "/items/enqueue-batch", Map.of("studioId", studio, "target", target, "itemIds", ids));
    }

    @Test
    void batchQueuePartialSuccessAndSourceDuplicatesLeaveSingleAddUnchanged() {
        distinctMetadata();
        for (int i = 0; i < 3; i++) {
            String id = bagSong("waiting" + i);
            assertThat(send("POST", "/items/" + id + "/enqueue", Map.of("studioId", "public-1"))
                            .statusCode())
                    .isEqualTo(201);
        }
        List<String> ids = java.util.stream.IntStream.range(0, 7)
                .mapToObj(i -> bagSong("batch" + i))
                .toList();
        var response = batch("public-1", "QUEUE", ids);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        JsonNode result = tree(response);
        assertThat(result.path("added")).hasSize(2);
        assertThat(result.at("/added/0/itemId").asText()).isEqualTo(ids.get(0));
        assertThat(result.at("/added/1/itemId").asText()).isEqualTo(ids.get(1));
        assertThat(result.path("skipped")).hasSize(5);
        for (int i = 0; i < 5; i++) {
            assertThat(result.at("/skipped/" + i + "/itemId").asText()).isEqualTo(ids.get(i + 2));
            assertThat(result.at("/skipped/" + i + "/reason").asText()).isEqualTo("QUEUE_FULL");
        }
        var repeat = tree(batch("public-1", "QUEUE", List.of(ids.get(0), ids.get(0))));
        assertThat(repeat.path("added")).isEmpty();
        assertThat(repeat.path("skipped")).hasSize(1);
        assertThat(repeat.at("/skipped/0/reason").asText()).isEqualTo("DUPLICATE");
    }

    @Test
    void batchPlaylistAdminOwnBagDedupeAndFiftyCap() throws Exception {
        distinctMetadata();
        session = http.devLogin("owner@example.com", "사장님");
        String adminId =
                JSON.readTree(http.get("/api/me", session).body()).path("id").asText();
        List<String> ids = java.util.stream.IntStream.range(0, 50)
                .mapToObj(i -> bagSong(adminId, "default" + i))
                .toList();
        var first = batch("public-1", "PLAYLIST", Collections.nCopies(51, ids.get(0)));
        assertThat(first.statusCode()).as(first.body()).isEqualTo(200);
        assertThat(tree(first).path("added")).hasSize(1);
        var rest = batch("public-1", "PLAYLIST", ids);
        assertThat(tree(rest).path("added")).hasSize(49);
        assertThat(tree(rest).at("/skipped/0/reason").asText()).isEqualTo("DUPLICATE");
        var full = batch("public-1", "PLAYLIST", List.of(bagSong(adminId, "overflow")));
        assertThat(tree(full).at("/skipped/0/reason").asText()).isEqualTo("QUEUE_FULL");
        JsonNode summaries =
                JSON.readTree(http.get("/api/admin/studio-playlists", session).body());
        assertThat(summaries.get(0).path("studioId").asText()).isEqualTo("public-1");
        assertThat(summaries.get(0).path("name").asText()).isNotBlank();
        assertThat(summaries.get(0).path("count").asInt()).isEqualTo(50);
    }

    @Test
    void adminBatchUsesOwnUploadAndQueueAndPlaylistHaveIndependentSources() throws Exception {
        session = http.devLogin("owner@example.com", "사장님");
        String adminId =
                JSON.readTree(http.get("/api/me", session).body()).path("id").asText();
        var upload = uploads.upload(
                new com.jeeklee.loft.track.domain.model.common.MemberId(adminId),
                new ByteArrayInputStream(Mp3Fixtures.cbr(2300)),
                "batch.mp3",
                new TrackMeta("기본 곡"),
                null);
        String id = tree(send(
                        "POST",
                        "/items/upload",
                        Map.of("uploadId", upload.uploadId().value(), "folderIds", List.of())))
                .path("id")
                .asText();
        var playlist = tree(batch("public-1", "PLAYLIST", List.of(id)));
        assertThat(playlist.path("added")).hasSize(1);
        assertThat(playlist.at("/added/0/queued/perform").asBoolean()).isFalse();
        var queue = tree(batch("public-1", "QUEUE", List.of(id)));
        assertThat(queue.path("added")).hasSize(1);
        assertThat(tree(batch("public-1", "QUEUE", List.of(id)))
                        .at("/skipped/0/reason")
                        .asText())
                .isEqualTo("DUPLICATE");
        // Legacy single-add still allows duplicates of the same upload.
        assertThat(send("POST", "/items/" + id + "/enqueue", Map.of("studioId", "public-1"))
                        .statusCode())
                .isEqualTo(201);
    }

    @Test
    void batchQueueSkipsTheCurrentlyPlayingSource() {
        distinctMetadata();
        String id = bagSong("playing");
        assertThat(tree(batch("public-1", "QUEUE", List.of(id))).path("added")).hasSize(1);
        var channel = ChannelId.studio("public-1");
        audience.occupied(true);
        try {
            engine.occupancyChanged(channel, true);
            assertThat(engine.stateOf(channel).nowPlaying()).isNotNull();
            assertThat(tree(batch("public-1", "QUEUE", List.of(id)))
                            .at("/skipped/0/reason")
                            .asText())
                    .isEqualTo("DUPLICATE");
        } finally {
            audience.occupied(false);
            engine.occupancyChanged(channel, false);
        }
    }

    @Test
    void twoRacingBatchesCannotBothAddTheSameSource() throws Exception {
        String id = bagSong("racing");
        var ready = new CountDownLatch(2);
        doAnswer(call -> {
                    ready.countDown();
                    assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
                    return new SoundCloudMetadata.TrackInfo(
                            "racing", "https://soundcloud.com/artist/racing", "Song", "Artist", null);
                })
                .when(soundcloud)
                .lookup(any());
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var one = pool.submit(() -> batch("public-1", "QUEUE", List.of(id)));
            var two = pool.submit(() -> batch("public-1", "QUEUE", List.of(id)));
            JsonNode a = tree(one.get(15, TimeUnit.SECONDS)), b = tree(two.get(15, TimeUnit.SECONDS));
            assertThat(a.path("added").size() + b.path("added").size()).isEqualTo(1);
            assertThat(a.path("skipped").size() + b.path("skipped").size()).isEqualTo(1);
            JsonNode skipped = a.path("skipped").isEmpty() ? b.path("skipped") : a.path("skipped");
            assertThat(skipped.get(0).path("reason").asText()).isEqualTo("DUPLICATE");
        }
    }

    @Test
    void batchWholeRequestRefusalsAndAllocatedOwnerOutside() {
        distinctMetadata();
        String id = bagSong("owned");
        code(batch("public-1", "QUEUE", List.of()), 400, "LIB-011");
        code(
                batch(
                        "public-1",
                        "QUEUE",
                        java.util.stream.IntStream.range(0, 51)
                                .mapToObj(i -> UUID.randomUUID().toString())
                                .toList()),
                400,
                "LIB-011");
        code(batch("missing", "QUEUE", List.of(id)), 404, "PLY-010");
        audience.inside(false);
        code(batch("public-1", "QUEUE", List.of(id)), 403, "PLY-005");
        code(batch("public-1", "PLAYLIST", List.of(id)), 403, "PLY-006");
        var member = new com.jeeklee.loft.studio.domain.model.common.MemberId(owner);
        var studio = allocation.approve(
                applications.submit(member, "내 방", ""),
                new com.jeeklee.loft.studio.domain.model.common.MemberId(
                        UUID.randomUUID().toString()));
        var result = batch(studio.studioId().value(), "PLAYLIST", List.of(id));
        assertThat(result.statusCode()).as(result.body()).isEqualTo(200);
        assertThat(tree(result).path("added")).hasSize(1);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM loft.playback_item WHERE channel_id = 'studio:public-1'", Integer.class))
                .isZero();
    }

    @Test
    void batchMixedReasonsMarkUnplayableAndPreserveCodes() {
        distinctMetadata();
        String good = bagSong("good"), bad = bagSong("bad"), unavailable = bagSong("outage");
        String missing = UUID.randomUUID().toString();
        doAnswer(call -> {
                    String url = call.getArgument(0, com.jeeklee.loft.playback.domain.model.channel.SoundCloudUrl.class)
                            .value();
                    if (url.endsWith("bad")) throw ExceptionCreator.create(PlaybackErrorCode.INVALID_SOUNDCLOUD_URL);
                    if (url.endsWith("outage")) throw ExceptionCreator.create(PlaybackErrorCode.SOUNDCLOUD_UNAVAILABLE);
                    return new SoundCloudMetadata.TrackInfo("good", url, "Song", "Artist", null);
                })
                .when(soundcloud)
                .lookup(any());
        var result = batch("public-1", "QUEUE", List.of(good, missing, bad, unavailable));
        assertThat(result.statusCode()).as(result.body()).isEqualTo(200);
        assertThat(tree(result).path("added")).hasSize(1);
        assertThat(tree(result).at("/skipped/0/reason").asText()).isEqualTo("NOT_FOUND");
        assertThat(tree(result).at("/skipped/1/code").asText()).isEqualTo("PLY-014");
        assertThat(tree(result).at("/skipped/2/reason").asText()).isEqualTo("UNAVAILABLE");
        assertThat(tree(batch("public-1", "QUEUE", List.of(bad)))
                        .at("/skipped/0/code")
                        .asText())
                .isEqualTo("LIB-009");
    }

    @Test
    void singleAddConsumesLastSlotWhileBatchMetadataIsOutsideLock() throws Exception {
        distinctMetadata();
        for (int i = 0; i < 4; i++) {
            String id = bagSong("prefill" + i);
            assertThat(send("POST", "/items/" + id + "/enqueue", Map.of("studioId", "public-1"))
                            .statusCode())
                    .isEqualTo(201);
        }
        String delayed = bagSong("delayed"), single = bagSong("single");
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        doAnswer(call -> {
                    String url = call.getArgument(0, com.jeeklee.loft.playback.domain.model.channel.SoundCloudUrl.class)
                            .value();
                    if (url.endsWith("delayed")) {
                        entered.countDown();
                        assertThat(release.await(10, TimeUnit.SECONDS)).isTrue();
                    }
                    return new SoundCloudMetadata.TrackInfo(
                            url.substring(url.lastIndexOf('/') + 1), url, "Song", "Artist", null);
                })
                .when(soundcloud)
                .lookup(any());
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var pending = executor.submit(() -> batch("public-1", "QUEUE", List.of(delayed)));
            try {
                assertThat(entered.await(10, TimeUnit.SECONDS)).isTrue();
                assertThat(send("POST", "/items/" + single + "/enqueue", Map.of("studioId", "public-1"))
                                .statusCode())
                        .isEqualTo(201);
            } finally {
                release.countDown();
            }
            assertThat(tree(pending.get(10, TimeUnit.SECONDS))
                            .at("/skipped/0/reason")
                            .asText())
                    .isEqualTo("QUEUE_FULL");
        }
    }

    @Test
    void folderCrudTreeCycleDepthNamesAndMembershipCleanup() {
        String top = folder(" 상위 ", null);
        String child = folder("하위", top);
        code(send("POST", "/folders", Map.of("name", "상위")), 409, "LIB-003");
        code(send("PATCH", "/folders/" + top, Map.of("name", "a\nb")), 400, "LIB-002");
        code(send("PATCH", "/folders/" + top, Map.of("name", "🎵".repeat(41))), 400, "LIB-002");
        assertThat(send("PATCH", "/folders/" + child, Map.of("name", "변경")).statusCode())
                .isEqualTo(200);
        code(send("POST", "/folders/" + top + "/move", Map.of("parentId", child)), 409, "LIB-005");
        code(send("POST", "/folders/" + top + "/move", Map.of("parentId", top)), 409, "LIB-005");
        String bottom = child;
        for (int depth = 3; depth <= 10; depth++) bottom = folder("깊이" + depth, bottom);
        code(send("POST", "/folders", Map.of("name", "초과", "parentId", bottom)), 409, "LIB-004");
        String another = folder("별도", null);
        code(send("POST", "/folders/" + top + "/move", Map.of("parentId", another)), 409, "LIB-004");
        String item = tree(save(List.of(child))).path("id").asText();
        assertThat(send("DELETE", "/folders/" + top, null).statusCode()).isEqualTo(204);
        JsonNode bag = tree(http.get(BASE, session));
        assertThat(bag.path("items")).hasSize(1);
        assertThat(bag.path("items").get(0).path("id").asText()).isEqualTo(item);
        assertThat(bag.path("items").get(0).path("folderIds")).isEmpty();
        assertThat(send("POST", "/folders/" + another + "/move", Collections.singletonMap("parentId", null))
                        .statusCode())
                .isEqualTo(200);
    }

    @Test
    void folderCapIsEnforced() {
        for (int i = 0; i < 200; i++)
            jdbc.update(
                    "INSERT INTO loft.library_folder(id,owner_id,name,depth,created_at) VALUES (?::uuid,?,?,1,now())",
                    UUID.randomUUID().toString(),
                    owner,
                    "f" + i);
        code(send("POST", "/folders", Map.of("name", "extra")), 409, "LIB-006");
    }

    @Test
    void savesCanonicalMetadataDedupesUnionsAndReplacesMemberships() {
        String a = folder("a", null), b = folder("b", null);
        var resolved = send("POST", "/soundcloud/resolve", Map.of("input", "Listen https://m.soundcloud.com/a/b"));
        assertThat(resolved.statusCode()).isEqualTo(200);
        assertThat(tree(resolved).path("title").asText()).isEqualTo("산책");
        assertThat(tree(resolved).path("artist").asText()).isEqualTo("Artist");
        var first = save(List.of(a));
        assertThat(first.statusCode()).as(first.body()).isEqualTo(201);
        String id = tree(first).path("id").asText();
        String time = tree(first).path("folderAddedAt").path(a).asText();
        when(soundcloud.lookup(any()))
                .thenReturn(new SoundCloudMetadata.TrackInfo(
                        "12345",
                        "https://soundcloud.com/canonical/new",
                        "New by Artist",
                        "Artist",
                        "https://i.sndcdn.com/a.jpg"));
        var second = save(List.of(a, b));
        assertThat(second.statusCode()).as(second.body()).isEqualTo(200);
        assertThat(tree(second).path("id").asText()).isEqualTo(id);
        assertThat(tree(second).path("folderIds")).hasSize(2);
        assertThat(tree(second).path("folderAddedAt").path(a).asText()).isEqualTo(time);
        assertThat(tree(second).path("title").asText()).isEqualTo("New");
        assertThat(tree(second).path("url").asText()).isEqualTo("https://soundcloud.com/canonical/new");
        var replaced = send("PUT", "/items/" + id + "/folders", Map.of("folderIds", List.of(b)));
        assertThat(tree(replaced).path("folderIds")).hasSize(1);
        assertThat(send("DELETE", "/items/" + id + "/folders/" + b, null).statusCode())
                .isEqualTo(204);
        UUID trackId = jdbc.queryForObject("select track_id from loft.library_tracks where id=?::uuid", UUID.class, id);
        assertThat(send("DELETE", "/items/" + id, null).statusCode()).isEqualTo(204);
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.soundcloud_tracks where id=?", Integer.class, trackId))
                .isZero();
        assertThat(jdbc.queryForObject("select count(*) from loft.tracks where id=?", Integer.class, trackId))
                .isZero();

        assertThat(tree(http.get(BASE, session)).path("items")).isEmpty();
    }

    @Test
    void invalidDurationForeignFoldersAndCaps() {
        for (int ms : List.of(0, 999, 1200001))
            code(
                    send(
                            "POST",
                            "/items/soundcloud",
                            Map.of("url", "https://soundcloud.com/a/b", "durationMs", ms, "folderIds", List.of())),
                    400,
                    "LIB-010");
        code(save(List.of(UUID.randomUUID().toString())), 404, "LIB-001");
        for (int i = 0; i < 1000; i++) {
            UUID id = UUID.randomUUID();
            jdbc.update(
                    "INSERT INTO loft.tracks(id,owner_id,kind,title,duration_ms,created_at) VALUES (?,?::uuid,'SOUNDCLOUD','t',120000,now())",
                    id,
                    owner);
            jdbc.update(
                    "INSERT INTO loft.soundcloud_tracks(id,owner_id,soundcloud_id,url,playable) VALUES (?,?::uuid,?,'https://soundcloud.com/a/b',true)",
                    id,
                    owner,
                    "" + i);
            jdbc.update(
                    "INSERT INTO loft.library_tracks(id,owner_id,track_id,created_at) VALUES (?,?,?,now())",
                    UUID.randomUUID(),
                    owner,
                    id);
        }
        code(save(List.of()), 409, "LIB-007");
        when(soundcloud.lookup(any()))
                .thenReturn(new SoundCloudMetadata.TrackInfo("0", "https://soundcloud.com/a/b", "t", "a", null));
        assertThat(save(List.of()).statusCode()).isEqualTo(200);
        var unusedUpload = uploads.upload(
                new com.jeeklee.loft.track.domain.model.common.MemberId(owner),
                new ByteArrayInputStream(Mp3Fixtures.cbr(100)),
                "extra.mp3",
                new TrackMeta("extra"),
                null);
        assertThat(tree(http.get(BASE, session)).path("items")).hasSize(1001);
    }

    @Test
    void otherUsersCannotSeeOrMutateItemsOrFolders() {
        String f = folder("private", null);
        String id = tree(save(List.of(f))).path("id").asText();
        String other = http.devLogin("library-other@example.com", "다른사람");
        String mine = session;
        session = other;
        assertThat(tree(http.get(BASE, other)).path("items")).isEmpty();
        assertThat(tree(http.get(BASE, other)).path("folders")).isEmpty();
        code(send("PATCH", "/folders/" + f, Map.of("name", "x")), 404, "LIB-001");
        code(send("POST", "/folders/" + f + "/move", Map.of()), 404, "LIB-001");
        code(send("DELETE", "/folders/" + f, null), 404, "LIB-001");
        code(send("DELETE", "/items/" + id, null), 404, "LIB-001");
        code(send("PUT", "/items/" + id + "/folders", Map.of("folderIds", List.of())), 404, "LIB-001");
        code(send("POST", "/items/" + id + "/enqueue", Map.of("studioId", "public-1")), 404, "LIB-001");
        code(save(List.of(f)), 404, "LIB-001");
        var theirs = save(List.of());
        assertThat(theirs.statusCode()).isEqualTo(201);
        String theirItem = tree(theirs).path("id").asText();
        assertThat(theirItem).isNotEqualTo(id);
        UUID mineTrack =
                jdbc.queryForObject("select track_id from loft.library_tracks where id=?::uuid", UUID.class, id);
        UUID theirTrack =
                jdbc.queryForObject("select track_id from loft.library_tracks where id=?::uuid", UUID.class, theirItem);
        assertThat(theirTrack).isNotEqualTo(mineTrack);
        library.markUnplayable(UUID.fromString(owner), UUID.fromString(id), 0);
        assertThat(tree(http.get(BASE, other))
                        .path("items")
                        .get(0)
                        .path("playable")
                        .asBoolean())
                .isTrue();
        assertThat(send("DELETE", "/items/" + theirItem, null).statusCode()).isEqualTo(204);
        assertThat(jdbc.queryForObject("select count(*) from loft.tracks where id=?", Integer.class, theirTrack))
                .isZero();
        assertThat(jdbc.queryForObject("select count(*) from loft.tracks where id=?", Integer.class, mineTrack))
                .isEqualTo(1);
        session = mine;
        assertThat(tree(http.get(BASE, session)).path("items")).hasSize(1);
    }

    @Test
    void simultaneousDoubleSaveCreatesOneItemAndUnionsFolders() throws Exception {
        String a = folder("a", null), b = folder("b", null);
        try (var pool = Executors.newFixedThreadPool(2)) {
            CountDownLatch start = new CountDownLatch(1);
            var x = pool.submit(() -> {
                start.await();
                return save(List.of(a));
            });
            var y = pool.submit(() -> {
                start.await();
                return save(List.of(b));
            });
            start.countDown();
            List<Integer> statuses = List.of(
                    x.get(15, TimeUnit.SECONDS).statusCode(),
                    y.get(15, TimeUnit.SECONDS).statusCode());
            assertThat(statuses).containsExactlyInAnyOrder(201, 200);
        }
        var bag = tree(http.get(BASE, session));
        assertThat(bag.path("items")).hasSize(1);
        assertThat(bag.path("items").get(0).path("folderIds")).hasSize(2);
    }

    @Test
    void preExistingUploadsAreAutomaticLiveAndCleanedUpOnDelete() {
        var upload = uploads.upload(
                new com.jeeklee.loft.track.domain.model.common.MemberId(owner),
                new ByteArrayInputStream(Mp3Fixtures.cbr(2300)),
                "song.mp3",
                new TrackMeta("원래"),
                null);
        String uid = upload.uploadId().value();
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM loft.library_tracks WHERE owner_id=?", Integer.class, owner))
                .isEqualTo(1);
        String f = folder("mp3", null);
        var bag = tree(http.get(BASE, session));
        assertThat(bag.path("items")).hasSize(1);
        String item = bag.path("items").get(0).path("id").asText();
        var assigned = send("POST", "/items/upload", Map.of("uploadId", uid, "folderIds", List.of(f)));
        assertThat(assigned.statusCode()).isEqualTo(200);
        assertThat(tree(assigned).path("id").asText()).isEqualTo(item);
        code(send("DELETE", "/items/" + item, null), 409, "LIB-008");
        String other = http.devLogin("upload-other@example.com", "다름");
        code(
                http.send(
                        "POST",
                        BASE + "/items/upload",
                        other,
                        json(Map.of("uploadId", uid, "folderIds", List.of())),
                        true),
                404,
                "LIB-001");
        var changed = http.send("PATCH", "/api/uploads/" + uid, session, json(Map.of("title", "수정")), true);
        assertThat(changed.statusCode()).as(changed.body()).isEqualTo(200);
        var live = tree(http.get(BASE, session)).path("items").get(0);
        assertThat(live.path("title").asText()).isEqualTo("수정");
        assertThat(live.path("hasCover").asBoolean()).isFalse();
        var unusedCover = uploads.replaceCover(
                new com.jeeklee.loft.track.domain.model.common.MemberId(owner),
                upload.uploadId(),
                new CoverInput(new ByteArrayInputStream(Mp3Fixtures.png(300))));
        assertThat(tree(http.get(BASE, session))
                        .path("items")
                        .get(0)
                        .path("hasCover")
                        .asBoolean())
                .isTrue();
        assertThat(http.send("DELETE", "/api/uploads/" + uid, session, null, true)
                        .statusCode())
                .isEqualTo(204);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM loft.library_tracks WHERE track_id=?::uuid", Integer.class, uid))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM loft.library_membership WHERE library_track_id=?::uuid",
                        Integer.class,
                        item))
                .isZero();
    }

    @Test
    void enqueueSoundCloudAndUploadWithPerformUsesExistingPlaybackShape() {
        String id = tree(save(List.of())).path("id").asText();
        var queued = send("POST", "/items/" + id + "/enqueue", Map.of("studioId", "public-1"));
        assertThat(queued.statusCode()).as(queued.body()).isEqualTo(201);
        assertThat(tree(queued).path("sourceRef").asText()).isEqualTo("12345");
        assertThat(tree(queued).path("addedBy").path("id").asText()).isEqualTo(owner);
        assertThat(tree(queued).path("title").asText()).isEqualTo("Artist - 산책");
        var up = uploads.upload(
                new com.jeeklee.loft.track.domain.model.common.MemberId(owner),
                new ByteArrayInputStream(Mp3Fixtures.cbr(2300)),
                "song.mp3",
                new TrackMeta("perform"),
                null);
        String uploadId = tree(send(
                        "POST",
                        "/items/upload",
                        Map.of("uploadId", up.uploadId().value(), "folderIds", List.of())))
                .path("id")
                .asText();
        for (boolean perform : List.of(false, true)) {
            var r = send("POST", "/items/" + uploadId + "/enqueue", Map.of("studioId", "public-2", "perform", perform));
            assertThat(r.statusCode()).as(r.body()).isEqualTo(201);
            assertThat(tree(r).path("perform").asBoolean()).isEqualTo(perform);
            assertThat(tree(r).path("sourceRef").asText())
                    .isEqualTo(up.uploadId().value());
        }
    }

    @Test
    void queueFullAndOutsideErrorsMatchExistingQueue() {
        String id = tree(save(List.of())).path("id").asText();
        audience.inside(false);
        var bag = send("POST", "/items/" + id + "/enqueue", Map.of("studioId", "public-1"));
        var original = http.send(
                "POST",
                "/api/studios/public-1/queue",
                session,
                json(Map.of("source", "SOUNDCLOUD", "url", "https://soundcloud.com/a/b", "durationMs", 120000)),
                true);
        assertThat(bag.statusCode()).isEqualTo(original.statusCode());
        assertThat(tree(bag).path("code")).isEqualTo(tree(original).path("code"));
        code(bag, 403, "PLY-005");
        audience.inside(true);
        for (int i = 0; i < 5; i++)
            assertThat(send("POST", "/items/" + id + "/enqueue", Map.of("studioId", "public-1"))
                            .statusCode())
                    .isEqualTo(201);
        code(send("POST", "/items/" + id + "/enqueue", Map.of("studioId", "public-1")), 409, "PLY-004");
    }

    @Test
    void ownerAndRegularsPolicyStillAllowsAddingByNonRegular() {
        String admin = http.devLogin("owner@example.com", "사장");
        String studioOwner = http.devLogin("studio-library@example.com", "주인");
        var app = http.send(
                "POST", "/api/studio-applications", studioOwner, json(Map.of("name", "가방방", "intro", "")), true);
        assertThat(app.statusCode()).as(app.body()).isEqualTo(201);
        String application = tree(app).path("id").asText();
        var approved =
                http.send("POST", "/api/admin/studio-applications/" + application + "/approve", admin, null, true);
        assertThat(approved.statusCode()).as(approved.body()).isEqualTo(200);
        String studio = tree(approved).path("studioId").asText();
        assertThat(http.send(
                                "PUT",
                                "/api/studios/" + studio + "/playback/queue-policy",
                                studioOwner,
                                json(Map.of("policy", "OWNER_AND_REGULARS")),
                                true)
                        .statusCode())
                .isEqualTo(204);
        try {
            String id = tree(save(List.of())).path("id").asText();
            var r = send("POST", "/items/" + id + "/enqueue", Map.of("studioId", studio));
            assertThat(r.statusCode()).as(r.body()).isEqualTo(201);
        } finally {
            queues.clear(ChannelId.studio(studio));
        }
    }

    @Test
    void failedResolveNeverSavesAndAuthAndCsrfMatchTheOtherApis() {
        code(http.get(BASE, null), 401, "COM-401");
        code(http.send("POST", BASE + "/folders", session, json(Map.of("name", "folder")), false), 403, "COM-403");
        code(send("POST", "/soundcloud/resolve", Map.of("input", "https://soundcloud.com/a/sets/b")), 400, "PLY-014");
        doThrow(ExceptionCreator.create(PlaybackErrorCode.SOUNDCLOUD_UNAVAILABLE))
                .when(soundcloud)
                .lookup(any());
        code(save(List.of()), 503, "PLY-015");
        assertThat(tree(http.get(BASE, session)).path("items")).isEmpty();
    }

    @Test
    void movesPreserveSubtreeAndEnforceSiblingNamesAtTheDestination() {
        String a = folder("a", null), b = folder("b", null);
        String child = folder("same", a), grandchild = folder("grandchild", child);
        String duplicate = folder("same", b);
        code(send("POST", "/folders/" + child + "/move", Map.of("parentId", b)), 409, "LIB-003");
        assertThat(send("PATCH", "/folders/" + duplicate, Map.of("name", "other"))
                        .statusCode())
                .isEqualTo(200);
        var moved = send("POST", "/folders/" + child + "/move", Map.of("parentId", b));
        assertThat(moved.statusCode()).as(moved.body()).isEqualTo(200);
        assertThat(tree(moved).path("parentId").asText()).isEqualTo(b);
        assertThat(tree(http.get(BASE, session)).path("folders").toString()).contains(grandchild);
        assertThat(send("POST", "/folders/" + child + "/move", Collections.singletonMap("parentId", null))
                        .statusCode())
                .isEqualTo(200);
    }

    @Test
    void delayedFailureFromAnOldPermalinkCannotUndoSuccessfulRefresh() throws Exception {
        String id = tree(save(List.of())).path("id").asText();
        String oldUrl = "https://soundcloud.com/artist/track";
        String refreshedUrl = "https://soundcloud.com/artist/refreshed";
        CountDownLatch oldLookupStarted = new CountDownLatch(1);
        CountDownLatch releaseOldLookup = new CountDownLatch(1);
        doAnswer(call -> {
                    var url = call.getArgument(0, com.jeeklee.loft.playback.domain.model.channel.SoundCloudUrl.class);
                    if (url.value().equals(oldUrl)) {
                        oldLookupStarted.countDown();
                        if (!releaseOldLookup.await(15, TimeUnit.SECONDS))
                            throw new AssertionError("Old lookup was not released");
                        throw ExceptionCreator.create(PlaybackErrorCode.INVALID_SOUNDCLOUD_URL);
                    }
                    return new SoundCloudMetadata.TrackInfo(
                            "12345", refreshedUrl, "Recovered by Artist", "Artist", null);
                })
                .when(soundcloud)
                .lookup(any());
        try (var pool = Executors.newFixedThreadPool(2)) {
            var stale = pool.submit(() -> send("POST", "/items/" + id + "/enqueue", Map.of("studioId", "public-1")));
            try {
                assertThat(oldLookupStarted.await(5, TimeUnit.SECONDS)).isTrue();
                // This must commit before releasing external I/O: the owner DB lock cannot span the lookup.
                var refresh = pool.submit(() -> send(
                        "POST",
                        "/items/soundcloud",
                        Map.of("url", refreshedUrl, "durationMs", 120000, "folderIds", List.of())));
                var result = refresh.get(5, TimeUnit.SECONDS);
                assertThat(result.statusCode()).as(result.body()).isEqualTo(200);
                assertThat(tree(result).path("id").asText()).isEqualTo(id);
                assertThat(tree(result).path("playable").asBoolean()).isTrue();
            } finally {
                releaseOldLookup.countDown();
            }
            code(stale.get(5, TimeUnit.SECONDS), 400, "PLY-014");
        }
        var item = tree(http.get(BASE, session)).path("items").get(0);
        assertThat(item.path("url").asText()).isEqualTo(refreshedUrl);
        assertThat(item.path("playable").asBoolean()).isTrue();
        var queued = send("POST", "/items/" + id + "/enqueue", Map.of("studioId", "public-1"));
        assertThat(queued.statusCode()).as(queued.body()).isEqualTo(201);
        assertThat(tree(queued).path("sourceUrl").asText()).isEqualTo(refreshedUrl);
    }

    @Test
    void permanentFailureMarksButTransientFailureDoesNotAndResaveRestores() {
        String id = tree(save(List.of())).path("id").asText();
        doThrow(ExceptionCreator.create(PlaybackErrorCode.SOUNDCLOUD_UNAVAILABLE))
                .when(soundcloud)
                .lookup(any());
        code(send("POST", "/items/" + id + "/enqueue", Map.of("studioId", "public-1")), 503, "PLY-015");
        assertThat(tree(http.get(BASE, session))
                        .path("items")
                        .get(0)
                        .path("playable")
                        .asBoolean())
                .isTrue();
        doThrow(ExceptionCreator.create(PlaybackErrorCode.INVALID_SOUNDCLOUD_URL))
                .when(soundcloud)
                .lookup(any());
        code(send("POST", "/items/" + id + "/enqueue", Map.of("studioId", "public-1")), 400, "PLY-014");
        assertThat(tree(http.get(BASE, session))
                        .path("items")
                        .get(0)
                        .path("playable")
                        .asBoolean())
                .isFalse();
        code(send("POST", "/items/" + id + "/enqueue", Map.of("studioId", "public-1")), 409, "LIB-009");
        metadata();
        var restored = save(List.of());
        assertThat(restored.statusCode()).isEqualTo(200);
        assertThat(tree(restored).path("playable").asBoolean()).isTrue();
        assertThat(send("POST", "/items/" + id + "/enqueue", Map.of("studioId", "public-1"))
                        .statusCode())
                .isEqualTo(201);
    }
}
