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
import com.jeeklee.loft.api.error.ErrorResponseWriter;
import com.jeeklee.loft.identity.api.dev.DevLoginController;
import com.jeeklee.loft.identity.api.security.IdentityLoginConfig;
import com.jeeklee.loft.identity.api.support.IdentityTestConfig;
import com.jeeklee.loft.identity.api.support.InMemoryUserRepository;
import com.jeeklee.loft.playback.api.controller.AdminHallPlaylistController;
import com.jeeklee.loft.playback.api.controller.PlaybackController;
import com.jeeklee.loft.playback.api.controller.StudioPlaylistController;
import com.jeeklee.loft.playback.application.port.MediaUrls.ItemMedia;
import com.jeeklee.loft.playback.application.port.UploadLookup.UploadRef;
import com.jeeklee.loft.playback.application.service.*;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import com.jeeklee.loft.playback.domain.model.common.UploadId;
import com.jeeklee.loft.shared.support.security.handler.ErrorResponseAccessDeniedHandler;
import com.jeeklee.loft.shared.support.security.handler.ErrorResponseAuthenticationEntryPoint;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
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
 * {@code PlaybackApiIT}.
 */
@WebMvcTest(
        controllers = {
            PlaybackController.class,
            AdminHallPlaylistController.class,
            StudioPlaylistController.class,
            DevLoginController.class
        })
@ContextConfiguration(classes = LoftApplication.class)
@Import({
    IdentityLoginConfig.class,
    IdentityTestConfig.class,
    ErrorResponseWriter.class,
    ErrorResponseAuthenticationEntryPoint.class,
    ErrorResponseAccessDeniedHandler.class,
    PlaybackCaller.class,
    PlaybackRequestService.class,
    HallPlaylistRequests.class,
    StudioPlaylistRequests.class,
    PlaybackFakes.class,
})
@ActiveProfiles("dev")
@TestPropertySource(properties = {"loft.identity.admin-bootstrap.email=" + PlaybackControllerWebTest.BOSS})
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

    @Autowired
    com.fasterxml.jackson.databind.ObjectMapper objectMapper;

    @BeforeEach
    void reset() {
        users.clear();
        fakes.reset();
    }

    /** A signed-in, onboarded user (a fresh account each time, so rate budgets never carry over). */
    record User(MockHttpSession session, String id) {}

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"-0", "0", "1", "\"0\"", "\"1\""})
    void policyRetainsIntegerTokenAndQuotedOrdinalBinding(String token) throws Exception {
        String expected = objectMapper
                .readValue(token, com.jeeklee.loft.playback.domain.model.channel.QueuePolicy.class)
                .name();
        User owner = login("정책숫자");
        String studio = UUID.randomUUID().toString();
        fakes.studios.allocate(studio, owner.id());
        send(put("/api/studios/" + studio + "/playback/queue-policy"), owner, "{\"policy\":" + token + "}")
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/studios/" + studio + "/playback").session(owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.queuePolicy").value(expected));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(
            strings = {"-1", "2", "2147483647", "2147483648", "-2147483649", "\"-0\"", "\"01\"", "0.0"})
    void policyRejectsOutOfRangeAndNonOrdinalInputs(String token) throws Exception {
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                        objectMapper.readValue(token, com.jeeklee.loft.playback.domain.model.channel.QueuePolicy.class))
                .isInstanceOf(com.fasterxml.jackson.core.JsonProcessingException.class);
        User owner = login("정책거절");
        String studio = UUID.randomUUID().toString();
        fakes.studios.allocate(studio, owner.id());
        expectError(
                send(put("/api/studios/" + studio + "/playback/queue-policy"), owner, "{\"policy\":" + token + "}"),
                400,
                "COM-400");
    }

    static java.util.stream.Stream<org.junit.jupiter.params.provider.Arguments> sourceOrdinalCases() {
        return java.util.stream.Stream.of(
                        "/api/studios/public-1/queue", "/api/studios/public-1/playlist", "/api/admin/hall-playlist")
                .flatMap(path -> java.util.stream.Stream.of(
                                new String[] {"-0", "404", "PLY-013"},
                                new String[] {"0", "404", "PLY-013"},
                                new String[] {"1", "400", "PLY-014"},
                                new String[] {"\"0\"", "404", "PLY-013"},
                                new String[] {"\"1\"", "400", "PLY-014"},
                                new String[] {"-1", "400", "COM-400"},
                                new String[] {"2", "400", "COM-400"},
                                new String[] {"2147483647", "400", "COM-400"},
                                new String[] {"2147483648", "400", "COM-400"},
                                new String[] {"-2147483649", "400", "COM-400"},
                                new String[] {"\"-0\"", "400", "COM-400"},
                                new String[] {"\"01\"", "400", "COM-400"},
                                new String[] {"0.0", "400", "COM-400"})
                        .map(c -> org.junit.jupiter.params.provider.Arguments.of(
                                path, c[0], Integer.parseInt(c[1]), c[2])));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.MethodSource("sourceOrdinalCases")
    void allSourceRoutesRetainIntegerTokenBinding(String path, String token, int status, String code) throws Exception {
        if (code.equals("COM-400")) {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> objectMapper.readValue(
                            token, com.jeeklee.loft.playback.domain.model.channel.ItemSource.class))
                    .isInstanceOf(com.fasterxml.jackson.core.JsonProcessingException.class);
        } else {
            assertThat(objectMapper
                            .readValue(token, com.jeeklee.loft.playback.domain.model.channel.ItemSource.class)
                            .name())
                    .isEqualTo(code.equals("PLY-013") ? "UPLOAD" : "SOUNDCLOUD");
        }
        User admin = loginAdmin();
        fakes.audience.enter(admin.id(), PUBLIC_1);
        // The chosen branch rejects before any write: missing upload for zero, invalid URL for one.
        expectError(
                send(
                        post(path),
                        admin,
                        "{\"source\":" + token + ",\"uploadId\":\"" + UUID.randomUUID()
                                + "\",\"url\":\"not-a-url\",\"durationMs\":60000}"),
                status,
                code);
    }

    @Test
    void queuePolicyRequiresAllocatedOwnerCsrfAndThirtyPerMinute() throws Exception {
        User owner = login("주인");
        User guest = login("손님");
        String studio = UUID.randomUUID().toString();
        fakes.studios.allocate(studio, owner.id());
        String url = "/api/studios/" + studio + "/playback/queue-policy";
        String body = "{\"policy\":\"OWNER_AND_REGULARS\"}";
        expectError(send(put(url), guest, body), 403, "PLY-006");
        expectError(send(put("/api/studios/public-1/playback/queue-policy"), owner, body), 403, "PLY-006");
        expectError(
                mvc.perform(put(url).session(owner.session())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)),
                403,
                "COM-403");
        expectError(send(put(url), owner, "{}"), 400, "COM-400");
        expectError(send(put(url), owner, "{\"policy\":\"unknown\"}"), 400, "COM-400");
        // Invalid requests consume the same rate budget; use a fresh owner for the exact limit.
        User fresh = login("새주인");
        fakes.studios.allocate(studio, fresh.id());
        for (int i = 0; i < 30; i++) {
            send(put(url), fresh, body).andExpect(status().isNoContent());
        }
        expectError(send(put(url), fresh, body), 429, "COM-429");
        mvc.perform(get("/api/studios/" + studio + "/playback").session(fresh.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.queuePolicy").value("OWNER_AND_REGULARS"));
    }

    @Test
    void resolveUsesAddAuthorizationAndExistingErrorMapping() throws Exception {
        User outside = login("외부");
        expectError(
                mvc.perform(get("/api/studios/public-1/queue/soundcloud/resolve")
                        .param("input", "https://on.soundcloud.com/abc")
                        .session(outside.session())),
                403,
                "PLY-005");
        expectError(
                mvc.perform(get("/api/studios/unknown/queue/soundcloud/resolve")
                        .param("input", "https://on.soundcloud.com/abc")
                        .session(outside.session())),
                404,
                "PLY-010");
        expectError(
                mvc.perform(get("/api/admin/hall-playlist/soundcloud/resolve")
                        .param("input", "https://on.soundcloud.com/abc")
                        .session(outside.session())),
                403,
                "COM-403");
        User inside = insidePublic1("내부");
        for (String invalid :
                new String[] {"https://soundcloud.com/a/sets/b", "https://soundcloud.com/artist", "x".repeat(2049)}) {
            expectError(
                    mvc.perform(get("/api/studios/public-1/queue/soundcloud/resolve")
                            .param("input", invalid)
                            .session(inside.session())),
                    400,
                    "PLY-014");
        }
        fakes.metadataDown = true;
        expectError(
                mvc.perform(get("/api/studios/public-1/queue/soundcloud/resolve")
                        .param("input", "https://soundcloud.com/a/b")
                        .session(inside.session())),
                503,
                "PLY-015");
    }

    @Test
    void resolveRoutesShareTwentyRequestsThenReturn429() throws Exception {
        User admin = loginAdmin();
        fakes.audience.enter(admin.id(), PUBLIC_1);
        for (int i = 0; i < 20; i++) {
            String path = i % 2 == 0
                    ? "/api/studios/public-1/queue/soundcloud/resolve"
                    : "/api/admin/hall-playlist/soundcloud/resolve";
            mvc.perform(get(path).param("input", "https://soundcloud.com/a/b").session(admin.session()))
                    .andExpect(status().isOk());
        }
        expectError(
                        mvc.perform(get("/api/admin/hall-playlist/soundcloud/resolve")
                                .param("input", "https://soundcloud.com/a/b")
                                .session(admin.session())),
                        429,
                        "COM-429")
                .andExpect(header().exists("Retry-After"));
        // Resolving does not consume the add budget.
        send(post("/api/admin/hall-playlist"), admin, soundcloud("https://soundcloud.com/a/b"))
                .andExpect(status().isCreated());
    }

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
                            .content(soundcloud("https://soundcloud.com/artist/dQw4w9WgXcQ"))),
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
        void addingASoundCloudLinkReturnsTheItemAndStartsIt() throws Exception {
            User luna = insidePublic1("루나");
            MvcResult added = send(
                            post("/api/studios/public-1/queue"),
                            luna,
                            soundcloud("https://soundcloud.com/artist/track"))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.id").isString())
                    .andExpect(jsonPath("$.source").value("SOUNDCLOUD"))
                    .andExpect(jsonPath("$.sourceRef").value("12345"))
                    .andExpect(jsonPath("$.title").value("Artist - Track"))
                    .andExpect(jsonPath("$.durationMs").value(213_000))
                    .andExpect(jsonPath("$.thumbnailUrl").value("https://i1.sndcdn.com/art.jpg"))
                    .andExpect(jsonPath("$.addedBy.userId").value(luna.id()))
                    .andExpect(jsonPath("$.addedBy.name").value("루나"))
                    .andExpect(jsonPath("$.perform").value(false))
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
                    send(
                            post("/api/studios/public-1/queue"),
                            luna,
                            "{\"source\":\"SOUNDCLOUD\",\"url\":\"https://soundcloud.com/artist/track\"}"),
                    400,
                    "PLY-003");
            send(
                            post("/api/studios/public-1/queue"),
                            luna,
                            "{\"source\":\"SOUNDCLOUD\",\"url\":\"https://soundcloud.com/artist/aaaaaaaaaaa\",\"durationMs\":95000}")
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.durationMs").value(95_000));
            expectError(
                    send(
                            post("/api/studios/public-1/queue"),
                            luna,
                            "{\"source\":\"SOUNDCLOUD\",\"url\":\"https://soundcloud.com/artist/aaaaaaaaaaa\",\"durationMs\":1300000}"),
                    400,
                    "PLY-003");
        }

        @Test
        void soundCloudRefusalsAreTheirCodes() throws Exception {
            User luna = insidePublic1("루나");
            expectError(
                    send(
                            post("/api/studios/public-1/queue"),
                            luna,
                            soundcloud("https://example.com/watch?v=dQw4w9WgXcQ")),
                    400,
                    "PLY-014");
            expectError(
                    send(
                            post("/api/studios/public-1/queue"),
                            luna,
                            soundcloud("https://soundcloud.com/artist/bbbbbbbbbbb")),
                    400,
                    "PLY-014");

            fakes.metadataDown = true;
            expectError(
                    send(
                            post("/api/studios/public-1/queue"),
                            luna,
                            soundcloud("https://soundcloud.com/artist/dQw4w9WgXcQ")),
                    503,
                    "PLY-015");
        }

        @Test
        void addingFromOutsideIsPly005() throws Exception {
            User luna = login("루나");
            expectError(
                    send(
                            post("/api/studios/public-1/queue"),
                            luna,
                            soundcloud("https://soundcloud.com/artist/dQw4w9WgXcQ")),
                    403,
                    "PLY-005");
        }

        @Test
        void aSixthWaitingSongIsPly004() throws Exception {
            User luna = insidePublic1("루나");
            for (int i = 0; i < 6; i++) { // one plays, five wait
                send(
                                post("/api/studios/public-1/queue"),
                                luna,
                                soundcloud(String.format("https://soundcloud.com/artist/vid%08d", i)))
                        .andExpect(status().isCreated());
            }
            expectError(
                    send(
                            post("/api/studios/public-1/queue"),
                            luna,
                            soundcloud("https://soundcloud.com/artist/vid00000006")),
                    409,
                    "PLY-004");
        }

        @Test
        void addingAnOwnUploadCarriesItsCover() throws Exception {
            User luna = insidePublic1("루나");
            UploadId upload = upload(luna);
            send(
                            post("/api/studios/public-1/queue"),
                            luna,
                            "{\"source\":\"UPLOAD\",\"uploadId\":\"" + upload.value() + "\",\"perform\":true}")
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.source").value("UPLOAD"))
                    .andExpect(jsonPath("$.sourceRef").value(upload.value()))
                    .andExpect(jsonPath("$.thumbnailUrl").value((Object) null))
                    .andExpect(jsonPath("$.perform").value(true))
                    .andExpect(jsonPath("$.hasCover").value(true));
        }

        @Test
        void uploadRefusalsAreTheirCodes() throws Exception {
            User luna = insidePublic1("루나");
            User sol = insidePublic1("솔라");
            UploadId plain = upload(luna);
            UploadId sols = upload(sol);
            addUpload(luna, plain, true)
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.perform").value(true));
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
            expectError(send(post("/api/studios/public-1/queue"), luna, "{\"source\":\"SOUNDCLOUD\"}"), 400, "COM-400");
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
            UploadId upload = upload(luna);
            fakes.media.put(
                    upload, new ItemMedia("https://media.test/a.mp3", "https://media.test/a.jpg", EXPIRES, null, null));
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
                    .andExpect(jsonPath("$.expiresAt").value("2026-01-01T01:00:00Z"))
                    .andExpect(jsonPath("$.encoderDelaySamples").value(org.hamcrest.Matchers.nullValue()))
                    .andExpect(jsonPath("$.encoderPaddingSamples").value(org.hamcrest.Matchers.nullValue()))
                    .andExpect(jsonPath("$.length()").value(5));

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
        void aSoundCloudOrUnknownItemHasNoMedia() throws Exception {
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
            UploadId upload = upload(luna);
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
            UploadId u1 = upload(boss);
            UploadId u2 = upload(boss);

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
        void theHallAcceptsSoundCloudAndRejectsInvalidOrUnplayableLinks() throws Exception {
            User boss = loginAdmin();
            String url = "https://soundcloud.com/artist/dQw4w9WgXcQ";

            send(
                            post("/api/admin/hall-playlist"),
                            boss,
                            "{\"source\":\"SOUNDCLOUD\",\"url\":\"" + url + "\",\"durationMs\":60000}")
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.durationMs").value(60_000));
            expectError(
                    send(
                            post("/api/admin/hall-playlist"),
                            boss,
                            "{\"source\":\"SOUNDCLOUD\",\"url\":\"https://example.com\",\"durationMs\":60000}"),
                    400,
                    "PLY-014");
            expectError(
                    send(
                            post("/api/admin/hall-playlist"),
                            boss,
                            "{\"source\":\"SOUNDCLOUD\",\"url\":\"https://soundcloud.com/artist/abcdefghijk\",\"durationMs\":60000}"),
                    400,
                    "PLY-014");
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
                expectError(send(post("/api/studios/public-1/queue"), luna, soundcloud("not a link")), 400, "PLY-014");
            }
            expectError(send(post("/api/studios/public-1/queue"), luna, soundcloud("not a link")), 429, "COM-429")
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

    private UploadId upload(User owner) {
        UploadId id = UploadId.of(UUID.randomUUID());
        fakes.uploads.put(id, new UploadRef(new MemberId(owner.id()), "My song", 120_000, true));
        return id;
    }

    private String addVideo(User user, int n) throws Exception {
        MvcResult result = send(
                        post("/api/studios/public-1/queue"),
                        user,
                        soundcloud(String.format("https://soundcloud.com/artist/vid%08d", n)))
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

    private static String soundcloud(String url) {
        return "{\"source\":\"SOUNDCLOUD\",\"url\":\"" + url + "\",\"durationMs\":213000}";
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
