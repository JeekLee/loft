package com.jeeklee.loft.playback.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.jeeklee.loft.api.LoftApplication;
import com.jeeklee.loft.api.error.ErrorResponseAccessDeniedHandler;
import com.jeeklee.loft.api.error.ErrorResponseAuthenticationEntryPoint;
import com.jeeklee.loft.api.error.ErrorResponseWriter;
import com.jeeklee.loft.identity.api.dev.DevLoginController;
import com.jeeklee.loft.identity.api.security.SecurityConfig;
import com.jeeklee.loft.identity.api.support.IdentityTestConfig;
import com.jeeklee.loft.identity.api.support.InMemoryUserRepository;
import com.jeeklee.loft.playback.application.port.MediaUrls.ItemMedia;
import com.jeeklee.loft.playback.application.port.UploadLookup.UploadRef;
import com.jeeklee.loft.playback.application.port.YouTubeMetadata.VideoInfo;
import com.jeeklee.loft.playback.domain.model.ChannelId;
import com.jeeklee.loft.playback.domain.model.LyricsKind;
import com.jeeklee.loft.playback.domain.model.MemberId;
import com.jeeklee.loft.playback.domain.model.UploadId;
import com.jeeklee.loft.playback.domain.model.VideoId;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * The playback HTTP contract (M5 plan P5, the shape P8/P9's MSW mocks mirror) through the real security chain
 * (session, CSRF, onboarding gate, {@code /api/admin/**}), the rate limiter and the error mapping, over playback's
 * real use cases on in-memory ports ({@link PlaybackFakes}). The wiring on the real database and adapters:
 * {@code PlaybackApiIT}; switched off: {@link PlaybackControllerDisabledWebTest}.
 */
@WebMvcTest(controllers = {PlaybackController.class, AdminHallPlaylistController.class, DevLoginController.class})
@ContextConfiguration(classes = LoftApplication.class)
@Import({
    SecurityConfig.class,
    IdentityTestConfig.class,
    ErrorResponseWriter.class,
    ErrorResponseAuthenticationEntryPoint.class,
    ErrorResponseAccessDeniedHandler.class,
    CurrentActor.class,
    PlaybackFakes.class,
})
@ActiveProfiles("dev")
@TestPropertySource(
        properties = {
            "loft.features.playback=true",
            "loft.identity.admin-bootstrap.email=" + PlaybackControllerWebTest.BOSS
        })
class PlaybackControllerWebTest {

    static final String BOSS = "boss@example.com";
    static final ChannelId PUBLIC_1 = ChannelId.studio("public-1");
    static final Instant EXPIRES = Instant.parse("2026-01-01T01:00:00Z");
    private static final AtomicInteger EMAILS = new AtomicInteger();

    @Autowired
    MockMvc mvc;

    @Autowired
    InMemoryUserRepository users;

    @Autowired
    PlaybackFakes fakes;

    @BeforeEach
    void reset() {
        users.clear();
        fakes.reset();
        fakes.youtube.videos.put(new VideoId("dQw4w9WgXcQ"), new VideoInfo("Never", OptionalLong.of(213_000)));
        fakes.youtube.videos.put(new VideoId("aaaaaaaaaaa"), new VideoInfo("Unknown length", OptionalLong.empty()));
        for (int i = 0; i < 10; i++) {
            fakes.youtube.videos.put(
                    new VideoId(String.format("vid%08d", i)), new VideoInfo("Song " + i, OptionalLong.of(60_000)));
        }
    }

    /** A signed-in, onboarded user (a fresh account each time, so rate budgets never carry over). */
    record User(MockHttpSession session, String id) {}

    @Nested
    class Security {

        @Test
        void anonymousCallersAre401() throws Exception {
            expectError(mvc.perform(get("/api/studios/public-1/playback")), 401, "COM-401");
            expectError(
                    mvc.perform(post("/api/studios/public-1/queue")
                            .with(xsrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}")),
                    401,
                    "COM-401");
            expectError(mvc.perform(get("/api/playback/items/" + UUID.randomUUID() + "/media")), 401, "COM-401");
            expectError(mvc.perform(get("/api/admin/hall-playlist")), 401, "COM-401");
        }

        @Test
        void nonAdminsAre403OnEveryHallPlaylistRoute() throws Exception {
            User luna = login("루나");
            String item = UUID.randomUUID().toString();
            expectError(mvc.perform(get("/api/admin/hall-playlist").session(luna.session())), 403, "COM-403");
            expectError(
                    send(post("/api/admin/hall-playlist"), luna, "{\"uploadId\":\"" + item + "\"}"), 403, "COM-403");
            expectError(send(delete("/api/admin/hall-playlist/" + item), luna, null), 403, "COM-403");
            expectError(
                    send(put("/api/admin/hall-playlist/" + item + "/position"), luna, "{\"index\":0}"), 403, "COM-403");
            expectError(send(put("/api/admin/hall-playlist/delay"), luna, "{\"delayMs\":600}"), 403, "COM-403");
        }

        @Test
        void withoutTheCsrfHeaderAChangeIs403() throws Exception {
            User luna = insidePublic1("루나");
            expectError(
                    mvc.perform(post("/api/studios/public-1/queue")
                            .session(luna.session())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(youtube("https://youtu.be/dQw4w9WgXcQ"))),
                    403,
                    "COM-403");
        }
    }

    @Nested
    class StudioQueue {

        @Test
        void someoneInsideSeesTheEmptyState() throws Exception {
            User luna = insidePublic1("루나");
            mvc.perform(get("/api/studios/public-1/playback").session(luna.session()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.channelId").value("studio:public-1"))
                    .andExpect(jsonPath("$.version").isNumber())
                    .andExpect(jsonPath("$.nowPlaying").value((Object) null))
                    .andExpect(jsonPath("$.upcoming").isEmpty())
                    .andExpect(jsonPath("$.listenerDelayMs").value(500));
        }

        @Test
        void someoneOutsideCannotReadTheStateButAnAdminCan() throws Exception {
            User luna = login("루나");
            expectError(mvc.perform(get("/api/studios/public-1/playback").session(luna.session())), 403, "PLY-005");
            User boss = loginAdmin();
            mvc.perform(get("/api/studios/public-1/playback").session(boss.session()))
                    .andExpect(status().isOk());
        }

        @Test
        void anUnknownOrMalformedStudioIsPly010() throws Exception {
            User luna = login("루나");
            expectError(
                    mvc.perform(get("/api/studios/" + UUID.randomUUID() + "/playback")
                            .session(luna.session())),
                    404,
                    "PLY-010");
            expectError(
                    mvc.perform(get("/api/studios/no_such!studio/playback").session(luna.session())), 404, "PLY-010");
        }

        @Test
        void addingAYouTubeLinkReturnsTheItemAndStartsIt() throws Exception {
            User luna = insidePublic1("루나");
            MvcResult added = send(
                            post("/api/studios/public-1/queue"),
                            luna,
                            youtube("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.id").isString())
                    .andExpect(jsonPath("$.source").value("YOUTUBE"))
                    .andExpect(jsonPath("$.sourceRef").value("dQw4w9WgXcQ"))
                    .andExpect(jsonPath("$.title").value("Never"))
                    .andExpect(jsonPath("$.durationMs").value(213_000))
                    .andExpect(jsonPath("$.thumbnailUrl").value("https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg"))
                    .andExpect(jsonPath("$.addedBy.userId").value(luna.id()))
                    .andExpect(jsonPath("$.addedBy.name").value("루나"))
                    .andExpect(jsonPath("$.perform").value(false))
                    .andExpect(jsonPath("$.lyricsKind").value("NONE"))
                    .andExpect(jsonPath("$.hasCover").value(false))
                    .andReturn();
            String itemId = JsonPath.read(added.getResponse().getContentAsString(), "$.id");

            mvc.perform(get("/api/studios/public-1/playback").session(luna.session()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.nowPlaying.item.id").value(itemId))
                    .andExpect(jsonPath("$.nowPlaying.startedAtServerMs").isNumber())
                    .andExpect(jsonPath("$.nowPlaying.delayMs").value(500))
                    .andExpect(jsonPath("$.upcoming").isEmpty());
        }

        @Test
        void withoutAKnownDurationTheBrowsersMeasureIsUsedAndNoneIsPly003() throws Exception {
            User luna = insidePublic1("루나");
            expectError(
                    send(post("/api/studios/public-1/queue"), luna, youtube("https://youtu.be/aaaaaaaaaaa")),
                    400,
                    "PLY-003");
            send(
                            post("/api/studios/public-1/queue"),
                            luna,
                            "{\"source\":\"YOUTUBE\",\"url\":\"https://youtu.be/aaaaaaaaaaa\",\"durationMs\":95000}")
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.durationMs").value(95_000));
            expectError(
                    send(
                            post("/api/studios/public-1/queue"),
                            luna,
                            "{\"source\":\"YOUTUBE\",\"url\":\"https://youtu.be/aaaaaaaaaaa\",\"durationMs\":1300000}"),
                    400,
                    "PLY-003");
        }

        @Test
        void youTubeRefusalsAreTheirCodes() throws Exception {
            User luna = insidePublic1("루나");
            expectError(
                    send(post("/api/studios/public-1/queue"), luna, youtube("https://example.com/watch?v=dQw4w9WgXcQ")),
                    400,
                    "PLY-001");
            expectError(
                    send(post("/api/studios/public-1/queue"), luna, youtube("https://youtu.be/bbbbbbbbbbb")),
                    400,
                    "PLY-002");
            fakes.youtube.down = true;
            expectError(
                    send(post("/api/studios/public-1/queue"), luna, youtube("https://youtu.be/dQw4w9WgXcQ")),
                    503,
                    "PLY-011");
        }

        @Test
        void addingFromOutsideIsPly005() throws Exception {
            User luna = login("루나");
            expectError(
                    send(post("/api/studios/public-1/queue"), luna, youtube("https://youtu.be/dQw4w9WgXcQ")),
                    403,
                    "PLY-005");
        }

        @Test
        void aSixthWaitingSongIsPly004() throws Exception {
            User luna = insidePublic1("루나");
            for (int i = 0; i < 6; i++) { // one plays, five wait
                send(post("/api/studios/public-1/queue"), luna, youtube(String.format("https://youtu.be/vid%08d", i)))
                        .andExpect(status().isCreated());
            }
            expectError(
                    send(post("/api/studios/public-1/queue"), luna, youtube("https://youtu.be/vid00000006")),
                    409,
                    "PLY-004");
        }

        @Test
        void addingAnOwnUploadCarriesItsLyricsAndCover() throws Exception {
            User luna = insidePublic1("루나");
            UploadId upload = upload(luna, LyricsKind.LRC);
            send(
                            post("/api/studios/public-1/queue"),
                            luna,
                            "{\"source\":\"UPLOAD\",\"uploadId\":\"" + upload.value() + "\",\"perform\":true}")
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.source").value("UPLOAD"))
                    .andExpect(jsonPath("$.sourceRef").value(upload.value()))
                    .andExpect(jsonPath("$.thumbnailUrl").value((Object) null))
                    .andExpect(jsonPath("$.perform").value(true))
                    .andExpect(jsonPath("$.lyricsKind").value("LRC"))
                    .andExpect(jsonPath("$.hasCover").value(true));
        }

        @Test
        void uploadRefusalsAreTheirCodes() throws Exception {
            User luna = insidePublic1("루나");
            User sol = insidePublic1("솔라");
            UploadId plain = upload(luna, LyricsKind.TEXT);
            UploadId sols = upload(sol, LyricsKind.NONE);
            expectError(addUpload(luna, plain, true), 400, "PLY-008");
            expectError(addUpload(luna, sols, false), 404, "PLY-013");
            expectError(addUpload(luna, UploadId.of(UUID.randomUUID()), false), 404, "PLY-013");
            expectError(
                    send(
                            post("/api/studios/public-1/queue"),
                            luna,
                            "{\"source\":\"UPLOAD\",\"uploadId\":\"not-a-uuid\"}"),
                    404,
                    "PLY-013");
        }

        @Test
        void aMalformedBodyIsCom400() throws Exception {
            User luna = insidePublic1("루나");
            expectError(send(post("/api/studios/public-1/queue"), luna, "{\"source\":\"UPLOAD\"}"), 400, "COM-400");
            expectError(send(post("/api/studios/public-1/queue"), luna, "{\"source\":\"YOUTUBE\"}"), 400, "COM-400");
            expectError(
                    send(post("/api/studios/public-1/queue"), luna, "{\"source\":\"SPOTIFY\",\"url\":\"x\"}"),
                    400,
                    "COM-400");
            expectError(send(post("/api/studios/public-1/queue"), luna, "{}"), 400, "COM-400");
            expectError(send(put("/api/studios/public-1/playback/delay"), luna, "{}"), 400, "COM-400");
        }

        @Test
        void removeMoveAndSkipFollowTheRules() throws Exception {
            User luna = insidePublic1("루나");
            User sol = insidePublic1("솔라");
            String a = addVideo(luna, 0);
            String b = addVideo(luna, 1);
            String c = addVideo(sol, 2);

            // public studio: someone else's song is the adder's and the admins' only
            expectError(send(delete("/api/studios/public-1/queue/" + b), sol, null), 403, "PLY-006");
            expectError(
                    send(post("/api/studios/public-1/playback/skip"), sol, "{\"itemId\":\"" + a + "\"}"),
                    403,
                    "PLY-006");

            send(put("/api/studios/public-1/queue/" + c + "/position"), sol, "{\"index\":0}")
                    .andExpect(status().isNoContent());
            mvc.perform(get("/api/studios/public-1/playback").session(luna.session()))
                    .andExpect(jsonPath("$.upcoming[0].id").value(c))
                    .andExpect(jsonPath("$.upcoming[1].id").value(b));

            send(delete("/api/studios/public-1/queue/" + b), luna, null).andExpect(status().isNoContent());
            expectError(send(delete("/api/studios/public-1/queue/" + b), luna, null), 404, "PLY-007");
            expectError(send(delete("/api/studios/public-1/queue/not-an-id"), luna, null), 404, "PLY-007");

            send(post("/api/studios/public-1/playback/skip"), luna, "{\"itemId\":\"" + a + "\"}")
                    .andExpect(status().isNoContent());
            mvc.perform(get("/api/studios/public-1/playback").session(luna.session()))
                    .andExpect(jsonPath("$.nowPlaying.item.id").value(c));
            // a stale skip (the song already moved on) moves nothing
            expectError(
                    send(post("/api/studios/public-1/playback/skip"), luna, "{\"itemId\":\"" + a + "\"}"),
                    404,
                    "PLY-007");
        }

        @Test
        void anAdminActsOnAPublicStudioFromOutside() throws Exception {
            User luna = insidePublic1("루나");
            String a = addVideo(luna, 0);
            String b = addVideo(luna, 1);
            User boss = loginAdmin();

            send(delete("/api/studios/public-1/queue/" + b), boss, null).andExpect(status().isNoContent());
            send(post("/api/studios/public-1/playback/skip"), boss, "{\"itemId\":\"" + a + "\"}")
                    .andExpect(status().isNoContent());
        }

        @Test
        void theDelayIsTheOwnersOrForPublicStudiosTheAdmins() throws Exception {
            User owner = login("주인");
            User guest = login("손님");
            String studio = UUID.randomUUID().toString();
            fakes.studios.allocate(studio, owner.id());

            send(put("/api/studios/" + studio + "/playback/delay"), owner, "{\"delayMs\":750}")
                    .andExpect(status().isNoContent());
            expectError(
                    send(put("/api/studios/" + studio + "/playback/delay"), guest, "{\"delayMs\":750}"),
                    403,
                    "PLY-006");
            expectError(
                    send(put("/api/studios/" + studio + "/playback/delay"), owner, "{\"delayMs\":375}"),
                    400,
                    "PLY-009");
            expectError(send(put("/api/studios/public-1/playback/delay"), owner, "{\"delayMs\":750}"), 403, "PLY-006");

            // Ruling R29: the owner reads the state from outside (the settings page); a guest outside does not.
            mvc.perform(get("/api/studios/" + studio + "/playback").session(owner.session()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.channelId").value("studio:" + studio))
                    .andExpect(jsonPath("$.listenerDelayMs").value(750));
            expectError(
                    mvc.perform(get("/api/studios/" + studio + "/playback").session(guest.session())), 403, "PLY-005");

            User boss = loginAdmin();
            send(put("/api/studios/public-1/playback/delay"), boss, "{\"delayMs\":1500}")
                    .andExpect(status().isNoContent());
            mvc.perform(get("/api/studios/public-1/playback").session(boss.session()))
                    .andExpect(jsonPath("$.listenerDelayMs").value(1500));
        }
    }

    @Nested
    class Media {

        @Test
        void theAudienceGetsAnUploadsUrlsAndOthersDoNot() throws Exception {
            User luna = insidePublic1("루나");
            UploadId upload = upload(luna, LyricsKind.LRC);
            fakes.media.put(
                    upload,
                    new ItemMedia(
                            "https://media.test/a.mp3",
                            "https://media.test/a.jpg",
                            "[00:01.00]la",
                            LyricsKind.LRC,
                            EXPIRES,
                            null,
                            null));
            String item = JsonPath.read(
                    addUpload(luna, upload, false)
                            .andExpect(status().isCreated())
                            .andReturn()
                            .getResponse()
                            .getContentAsString(),
                    "$.id");

            mvc.perform(get("/api/playback/items/" + item + "/media").session(luna.session()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.audioUrl").value("https://media.test/a.mp3"))
                    .andExpect(jsonPath("$.coverUrl").value("https://media.test/a.jpg"))
                    .andExpect(jsonPath("$.lyrics").value("[00:01.00]la"))
                    .andExpect(jsonPath("$.lyricsKind").value("LRC"))
                    .andExpect(jsonPath("$.expiresAt").value("2026-01-01T01:00:00Z"))
                    .andExpect(jsonPath("$.encoderDelaySamples").value(org.hamcrest.Matchers.nullValue()))
                    .andExpect(jsonPath("$.encoderPaddingSamples").value(org.hamcrest.Matchers.nullValue()))
                    .andExpect(jsonPath("$.length()").value(7));

            User outsider = login("바깥");
            expectError(
                    mvc.perform(get("/api/playback/items/" + item + "/media").session(outsider.session())),
                    403,
                    "PLY-005");
            mvc.perform(get("/api/playback/items/" + item + "/media")
                            .session(loginAdmin().session()))
                    .andExpect(status().isOk());
        }

        @Test
        void aYouTubeOrUnknownItemHasNoMedia() throws Exception {
            User luna = insidePublic1("루나");
            String video = addVideo(luna, 0);
            expectError(
                    mvc.perform(get("/api/playback/items/" + video + "/media").session(luna.session())),
                    404,
                    "PLY-007");
            expectError(
                    mvc.perform(get("/api/playback/items/" + UUID.randomUUID() + "/media")
                            .session(luna.session())),
                    404,
                    "PLY-007");
            expectError(mvc.perform(get("/api/playback/items/nope/media").session(luna.session())), 404, "PLY-007");
        }

        @Test
        void withoutMediaForTheUploadItIsPly007() throws Exception {
            User luna = insidePublic1("루나");
            UploadId upload = upload(luna, LyricsKind.NONE);
            String item = JsonPath.read(
                    addUpload(luna, upload, false).andReturn().getResponse().getContentAsString(), "$.id");
            expectError(
                    mvc.perform(get("/api/playback/items/" + item + "/media").session(luna.session())), 404, "PLY-007");
        }
    }

    @Nested
    class HallPlaylist {

        @Test
        void anAdminManagesTheHallPlaylist() throws Exception {
            User boss = loginAdmin();
            UploadId u1 = upload(boss, LyricsKind.NONE);
            UploadId u2 = upload(boss, LyricsKind.TEXT);

            String first = JsonPath.read(
                    send(post("/api/admin/hall-playlist"), boss, "{\"uploadId\":\"" + u1.value() + "\"}")
                            .andExpect(status().isCreated())
                            .andExpect(jsonPath("$.source").value("UPLOAD"))
                            .andReturn()
                            .getResponse()
                            .getContentAsString(),
                    "$.id");
            String second = JsonPath.read(
                    send(post("/api/admin/hall-playlist"), boss, "{\"uploadId\":\"" + u2.value() + "\"}")
                            .andExpect(status().isCreated())
                            .andReturn()
                            .getResponse()
                            .getContentAsString(),
                    "$.id");

            send(put("/api/admin/hall-playlist/" + second + "/position"), boss, "{\"index\":0}")
                    .andExpect(status().isNoContent());
            send(put("/api/admin/hall-playlist/delay"), boss, "{\"delayMs\":800}")
                    .andExpect(status().isNoContent());
            mvc.perform(get("/api/admin/hall-playlist").session(boss.session()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.channelId").value("hall"))
                    .andExpect(jsonPath("$.listenerDelayMs").value(800))
                    .andExpect(jsonPath("$.upcoming[0].id").value(second))
                    .andExpect(jsonPath("$.upcoming[1].id").value(first));

            send(delete("/api/admin/hall-playlist/" + first), boss, null).andExpect(status().isNoContent());
            expectError(send(delete("/api/admin/hall-playlist/" + first), boss, null), 404, "PLY-007");
            expectError(send(put("/api/admin/hall-playlist/delay"), boss, "{\"delayMs\":1550}"), 400, "PLY-009");
        }

        @Test
        void theHallAcceptsYouTubeAndRejectsInvalidOrUnplayableLinks() throws Exception {
            User boss = loginAdmin();
            String url = "https://youtu.be/dQw4w9WgXcQ";
            fakes.youtube.videos.put(new VideoId("dQw4w9WgXcQ"), new VideoInfo("Hall video", OptionalLong.of(60_000)));
            send(
                            post("/api/admin/hall-playlist"),
                            boss,
                            "{\"source\":\"YOUTUBE\",\"url\":\"" + url + "\",\"durationMs\":1}")
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.durationMs").value(60_000));
            expectError(
                    send(
                            post("/api/admin/hall-playlist"),
                            boss,
                            "{\"source\":\"YOUTUBE\",\"url\":\"https://example.com\"}"),
                    400,
                    "PLY-001");
            expectError(
                    send(
                            post("/api/admin/hall-playlist"),
                            boss,
                            "{\"source\":\"YOUTUBE\",\"url\":\"https://youtu.be/abcdefghijk\"}"),
                    400,
                    "PLY-002");
            expectError(
                    send(post("/api/admin/hall-playlist"), boss, "{\"uploadId\":\"" + UUID.randomUUID() + "\"}"),
                    404,
                    "PLY-013");
            // a malformed upload id names no upload either
            expectError(send(post("/api/admin/hall-playlist"), boss, "{\"uploadId\":\"not-a-uuid\"}"), 404, "PLY-013");
        }
    }

    @Nested
    class RateLimits {

        @Test
        void theEleventhAddInAMinuteIs429() throws Exception {
            User luna = insidePublic1("루나");
            for (int i = 0; i < 10; i++) {
                expectError(send(post("/api/studios/public-1/queue"), luna, youtube("not a link")), 400, "PLY-001");
            }
            expectError(send(post("/api/studios/public-1/queue"), luna, youtube("not a link")), 429, "COM-429")
                    .andExpect(header().exists("Retry-After"));
        }

        @Test
        void theThirtyFirstChangeInAMinuteIs429() throws Exception {
            User luna = insidePublic1("루나");
            String missing = UUID.randomUUID().toString();
            for (int i = 0; i < 30; i++) {
                // remove, move and skip share one budget
                MockHttpServletRequestBuilder request = switch (i % 3) {
                    case 0 -> delete("/api/studios/public-1/queue/" + missing);
                    case 1 -> put("/api/studios/public-1/queue/" + missing + "/position");
                    default -> post("/api/studios/public-1/playback/skip");
                };
                String body = i % 3 == 0 ? null : i % 3 == 1 ? "{\"index\":0}" : "{\"itemId\":\"" + missing + "\"}";
                expectError(send(request, luna, body), 404, "PLY-007");
            }
            expectError(send(delete("/api/studios/public-1/queue/" + missing), luna, null), 429, "COM-429");
        }

        @Test
        void theEleventhDelayChangeInAMinuteIs429() throws Exception {
            User boss = loginAdmin();
            for (int i = 0; i < 10; i++) {
                send(put("/api/studios/public-1/playback/delay"), boss, "{\"delayMs\":600}")
                        .andExpect(status().isNoContent());
            }
            expectError(send(put("/api/admin/hall-playlist/delay"), boss, "{\"delayMs\":600}"), 429, "COM-429");
        }

        @Test
        void theSixtyFirstMediaRequestInAMinuteIs429() throws Exception {
            User luna = insidePublic1("루나");
            String missing = "/api/playback/items/" + UUID.randomUUID() + "/media";
            for (int i = 0; i < 60; i++) {
                expectError(mvc.perform(get(missing).session(luna.session())), 404, "PLY-007");
            }
            expectError(mvc.perform(get(missing).session(luna.session())), 429, "COM-429")
                    .andExpect(header().exists("Retry-After"));
        }
    }

    // --- helpers

    private User login(String name) throws Exception {
        return login("user" + EMAILS.incrementAndGet() + "@example.com", name);
    }

    private User loginAdmin() throws Exception {
        return login(BOSS, "보스");
    }

    private User login(String email, String name) throws Exception {
        String body = "{\"email\":\"" + email + "\",\"name\":\"" + name + "\",\"avatar\":true}";
        MvcResult result = mvc.perform(post("/api/dev/login")
                        .with(xsrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isNoContent())
                .andReturn();
        MockHttpSession session = (MockHttpSession) result.getRequest().getSession(false);
        assertThat(session).isNotNull();
        String id = users.findByGoogleSubject("dev:" + email).orElseThrow().id().value();
        return new User(session, id);
    }

    private User insidePublic1(String name) throws Exception {
        User user = login(name);
        fakes.audience.enter(user.id(), PUBLIC_1);
        return user;
    }

    private UploadId upload(User owner, LyricsKind lyrics) {
        UploadId id = UploadId.of(UUID.randomUUID());
        fakes.uploads.put(id, new UploadRef(new MemberId(owner.id()), "My song", 120_000, lyrics, true));
        return id;
    }

    private String addVideo(User user, int n) throws Exception {
        MvcResult result = send(
                        post("/api/studios/public-1/queue"),
                        user,
                        youtube(String.format("https://youtu.be/vid%08d", n)))
                .andExpect(status().isCreated())
                .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.id");
    }

    private ResultActions addUpload(User user, UploadId upload, boolean perform) throws Exception {
        return send(
                post("/api/studios/public-1/queue"),
                user,
                "{\"source\":\"UPLOAD\",\"uploadId\":\"" + upload.value() + "\",\"perform\":" + perform + "}");
    }

    private ResultActions send(MockHttpServletRequestBuilder request, User user, String body) throws Exception {
        request.session(user.session()).with(xsrf());
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mvc.perform(request);
    }

    private static String youtube(String url) {
        return "{\"source\":\"YOUTUBE\",\"url\":\"" + url + "\"}";
    }

    private static ResultActions expectError(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status))
                .andExpect(jsonPath("$.code").value(code));
    }

    static RequestPostProcessor xsrf() {
        return request -> {
            request.setCookies(new Cookie("XSRF-TOKEN", "test-xsrf-token"));
            request.addHeader("X-XSRF-TOKEN", "test-xsrf-token");
            return request;
        };
    }
}
