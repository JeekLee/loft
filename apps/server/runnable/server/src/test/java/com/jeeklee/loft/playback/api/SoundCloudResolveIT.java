package com.jeeklee.loft.playback.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import com.jeeklee.loft.support.PlaybackAudienceTestConfig;
import com.sun.net.httpserver.HttpServer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;

/** Real routes/security/service/parser/HTTP metadata adapter, with only SoundCloud's transport served locally. */
@IntegrationTest
@Import(PlaybackAudienceTestConfig.class)
@ActiveProfiles("e2e")
@TestPropertySource(properties = "loft.identity.admin-bootstrap.email=resolve-admin@example.com")
class SoundCloudResolveIT {
    private static final AtomicInteger EMBED_STATUS = new AtomicInteger(200);
    private static final AtomicInteger SHORT_CALLS = new AtomicInteger();
    private static final AtomicInteger EMBED_CALLS = new AtomicInteger();
    private static final HttpServer PROVIDER = provider();
    private static final String CANONICAL = "https://soundcloud.com/artist/track";
    private static final String[] ROUTES = {
        "/api/studios/public-1/queue/soundcloud/resolve", "/api/admin/hall-playlist/soundcloud/resolve"
    };

    @Autowired
    PlaybackAudienceTestConfig.Audience audience;

    @LocalServerPort
    int port;

    LoftHttp http;
    String admin;

    @DynamicPropertySource
    static void providerProperties(DynamicPropertyRegistry registry) {
        String base = "http://127.0.0.1:" + PROVIDER.getAddress().getPort();
        registry.add("loft.playback.soundcloud.oembed-url", () -> base + "/oembed");
        registry.add("loft.playback.soundcloud.short-url", () -> base);
    }

    @AfterEach
    void resetAudience() {
        audience.reset();
    }

    @BeforeEach
    void login() {
        audience.reset();
        EMBED_STATUS.set(200);
        SHORT_CALLS.set(0);
        EMBED_CALLS.set(0);
        http = new LoftHttp(port);
        admin = http.devLogin("resolve-admin@example.com", "사장님");
        audience.inside(true);
    }

    @AfterAll
    static void stopProvider() {
        PROVIDER.stop(0);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "https://on.soundcloud.com/abc",
                "Listen to 산책 by 가수 on #SoundCloud\r\nhttps://on.soundcloud.com/abc\r\n공유",
                "https://m.soundcloud.com/artist/track?si=1"
            })
    void bothRoutesResolveCanonicalTrack(String input) {
        for (String route : ROUTES) {
            var response = http.get(query(route, input), admin);
            assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
            assertThat(response.body())
                    .contains("\"url\":\"" + CANONICAL + "\"", "\"title\":\"산책\"", "\"artworkUrl\":null");
        }
        assertThat(SHORT_CALLS.get()).isEqualTo(input.contains("on.soundcloud.com") ? 2 : 0);
        assertThat(EMBED_CALLS.get()).isEqualTo(2);
    }

    @ParameterizedTest
    @ValueSource(ints = {403, 404})
    void bothRoutesRejectPrivateTrack(int status) {
        EMBED_STATUS.set(status);
        for (String route : ROUTES) assertCode(route, CANONICAL, admin, 400, "PLY-014");
    }

    @Test
    void rejectsSetsUsersAndOversizedInputWithoutProviderIo() {
        for (String route : ROUTES) {
            for (String input :
                    new String[] {"https://soundcloud.com/a/sets/b", "https://soundcloud.com/a", "x".repeat(2049)}) {
                assertCode(route, input, admin, 400, "PLY-014");
            }
        }
        assertThat(EMBED_CALLS.get()).isZero();
    }

    @Test
    void authMatchesAddAndUpstreamFailuresKeepTheExistingCode() {
        String member = http.devLogin("resolve-member@example.com", "멤버");
        audience.inside(false);
        assertCode(ROUTES[0], CANONICAL, member, 403, "PLY-005");
        assertCode(ROUTES[1], CANONICAL, member, 403, "COM-403");
        assertCode(ROUTES[0], CANONICAL, null, 401, "COM-401");
        assertThat(EMBED_CALLS.get()).isZero();
        EMBED_STATUS.set(503);
        assertCode(ROUTES[1], CANONICAL, admin, 503, "PLY-015");
    }

    private void assertCode(String route, String input, String cookie, int status, String code) {
        var response = http.get(query(route, input), cookie);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        assertThat(response.body()).contains("\"code\":\"" + code + "\"");
    }

    private static String query(String route, String input) {
        return route + "?input=" + URLEncoder.encode(input, StandardCharsets.UTF_8);
    }

    private static HttpServer provider() {
        try {
            var server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext("/", exchange -> {
                if (!exchange.getRequestURI().getPath().equals("/oembed")) {
                    SHORT_CALLS.incrementAndGet();
                    exchange.getResponseHeaders().add("Location", "https://m.soundcloud.com/artist/track?si=share");
                    exchange.sendResponseHeaders(302, -1);
                } else {
                    EMBED_CALLS.incrementAndGet();
                    byte[] body = """
                        {"title":"산책","html":"<iframe src='https://w.soundcloud.com/player/?url=https%3A%2F%2Fapi.soundcloud.com%2Ftracks%2F123'></iframe>"}
                        """.getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().add("Content-Type", "application/json");
                    exchange.sendResponseHeaders(EMBED_STATUS.get(), body.length);
                    exchange.getResponseBody().write(body);
                }
                exchange.close();
            });
            server.start();
            return server;
        } catch (java.io.IOException error) {
            throw new ExceptionInInitializerError(error);
        }
    }
}
