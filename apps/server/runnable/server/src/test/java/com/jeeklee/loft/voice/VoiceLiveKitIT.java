package com.jeeklee.loft.voice;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import io.livekit.server.RoomServiceClient;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import livekit.LivekitModels.ParticipantInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;

/**
 * V4 against a real LiveKit ({@code livekit/livekit-server:v1.13.11 --dev}, the version infra runs): a token from
 * {@code POST /api/voice/token} joins the room {@code loft-loft} over LiveKit's signal WebSocket with the user id as
 * identity and the nickname name as name; deleting the account removes the participant (RoomService); the
 * endpoint's rate limit (10/min per user, Ruling R11) answers 429 {@code COM-429} with {@code Retry-After}.
 *
 * <p>The signal connection is enough for LiveKit to accept and list the participant (it checks the token and its
 * grants there); no media is sent. Own context (the container's URL), kept small: one container per class.
 */
@IntegrationTest
@ActiveProfiles("dev")
class VoiceLiveKitIT {

    /** {@code --dev} mode's built-in key pair (not a secret). */
    static final String DEV_KEY = "devkey";

    static final String DEV_SECRET = "secret";

    static final GenericContainer<?> LIVEKIT = new GenericContainer<>("livekit/livekit-server:v1.13.11")
            .withCommand("--dev", "--bind", "0.0.0.0")
            .withExposedPorts(7880)
            .waitingFor(Wait.forHttp("/").forPort(7880).forStatusCode(200));

    static {
        LIVEKIT.start();
    }

    static final Pattern TOKEN = Pattern.compile("\"token\":\"([^\"]+)\"");
    static final Pattern URL = Pattern.compile("\"url\":\"([^\"]+)\"");

    @DynamicPropertySource
    static void liveKit(DynamicPropertyRegistry registry) {
        registry.add("loft.voice.livekit.url", () -> "ws://" + LIVEKIT.getHost() + ":" + LIVEKIT.getMappedPort(7880));
        registry.add("loft.voice.livekit.api-key", () -> DEV_KEY);
        registry.add("loft.voice.livekit.api-secret", () -> DEV_SECRET);
    }

    @LocalServerPort
    int port;

    @Autowired
    UserRepository users;

    @Autowired
    MeterRegistry meters;

    LoftHttp http;
    RoomServiceClient rooms;
    WebSocket signal;

    @BeforeEach
    void setUp() {
        http = new LoftHttp(port);
        rooms = RoomServiceClient.create(
                "http://" + LIVEKIT.getHost() + ":" + LIVEKIT.getMappedPort(7880), DEV_KEY, DEV_SECRET, false);
    }

    @AfterEach
    void closeSignal() {
        if (signal != null) {
            signal.abort();
        }
    }

    @Test
    void aTokenFromTheEndpointJoinsTheBuildingRoomAndDeletingTheAccountRemovesIt() throws Exception {
        String session = http.devLogin("luna@example.com", "루나");
        String userId = users.findByGoogleSubject("dev:luna@example.com")
                .orElseThrow()
                .id()
                .value();

        HttpResponse<String> response = http.send("POST", "/api/voice/token", session, null, true);
        assertThat(response.statusCode()).isEqualTo(200);
        String token = group(TOKEN, response.body());
        String url = group(URL, response.body());
        assertThat(url).isEqualTo("ws://" + LIVEKIT.getHost() + ":" + LIVEKIT.getMappedPort(7880));

        signal = joinSignal(url, token);

        awaitTrue(() -> participants().stream().anyMatch(p -> p.getIdentity().equals(userId)));
        ParticipantInfo luna = participants().stream()
                .filter(p -> p.getIdentity().equals(userId))
                .findFirst()
                .orElseThrow();
        assertThat(luna.getName()).isEqualTo("루나");
        assertThat(luna.getPermission().getCanPublish()).isTrue();
        assertThat(luna.getPermission().getCanSubscribe()).isTrue();
        assertThat(luna.getPermission().getCanPublishData()).isFalse();
        assertThat(luna.getPermission().getCanUpdateMetadata()).isFalse();
        assertThat(luna.getPermission().getCanPublishSourcesList())
                .containsExactly(livekit.LivekitModels.TrackSource.MICROPHONE);

        double removedBefore = removedCount();
        assertThat(http.send("DELETE", "/api/me", session, null, true).statusCode())
                .isEqualTo(204);

        awaitTrue(() -> participants().stream().noneMatch(p -> p.getIdentity().equals(userId)));
        awaitTrue(() -> removedCount() == removedBefore + 1);
    }

    @Test
    void aForgedTokenIsRefusedByLiveKit() throws Exception {
        String session = http.devLogin("luna@example.com", "루나");
        String token = group(
                TOKEN,
                http.send("POST", "/api/voice/token", session, null, true).body());
        // Flip one character of the signature: LiveKit must reject it (it checks our signature, not just the shape).
        char last = token.charAt(token.length() - 2);
        String forged =
                token.substring(0, token.length() - 2) + (last == 'A' ? 'B' : 'A') + token.charAt(token.length() - 1);

        HttpResponse<String> validate = HttpClient.newHttpClient()
                .send(
                        java.net.http.HttpRequest.newBuilder(URI.create("http://" + LIVEKIT.getHost() + ":"
                                        + LIVEKIT.getMappedPort(7880) + "/rtc/validate?access_token="
                                        + URLEncoder.encode(forged, StandardCharsets.UTF_8)))
                                .build(),
                        HttpResponse.BodyHandlers.ofString());
        assertThat(validate.statusCode()).isEqualTo(401);
    }

    @Test
    void moreThanTenTokensAMinuteIs429WithRetryAfter() {
        String session = http.devLogin("luna@example.com", "루나");
        for (int i = 0; i < 10; i++) {
            assertThat(http.send("POST", "/api/voice/token", session, null, true)
                            .statusCode())
                    .as("call %d", i + 1)
                    .isEqualTo(200);
        }

        HttpResponse<String> limited = http.send("POST", "/api/voice/token", session, null, true);

        assertThat(limited.statusCode()).isEqualTo(429);
        assertThat(limited.body()).contains("\"code\":\"COM-429\"");
        long retryAfter =
                Long.parseLong(limited.headers().firstValue("Retry-After").orElseThrow());
        assertThat(retryAfter).isBetween(1L, 60L);
        // Per user: someone else still gets a token.
        String other = http.devLogin("sol@example.com", "솔라");
        assertThat(http.send("POST", "/api/voice/token", other, null, true).statusCode())
                .isEqualTo(200);
    }

    private List<ParticipantInfo> participants() {
        try {
            var response = rooms.listParticipants("loft-loft").execute();
            return response.isSuccessful() && response.body() != null ? response.body() : List.of();
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private double removedCount() {
        Counter counter = meters.find("loft.voice.livekit.calls")
                .tag("call", "removeParticipant")
                .tag("outcome", "removed")
                .counter();
        return counter == null ? 0 : counter.count();
    }

    /** Opens LiveKit's signal WebSocket like a browser SDK does, and waits for the first server message. */
    private static WebSocket joinSignal(String url, String token) throws Exception {
        CountDownLatch joined = new CountDownLatch(1);
        URI uri = URI.create(url + "/rtc?access_token=" + URLEncoder.encode(token, StandardCharsets.UTF_8)
                + "&auto_subscribe=1&sdk=js&version=2.15.0&protocol=16");
        WebSocket socket = HttpClient.newHttpClient()
                .newWebSocketBuilder()
                .buildAsync(uri, new WebSocket.Listener() {
                    @Override
                    public CompletionStage<?> onBinary(WebSocket webSocket, ByteBuffer data, boolean last) {
                        joined.countDown();
                        webSocket.request(1);
                        return null;
                    }
                })
                .get(10, TimeUnit.SECONDS);
        assertThat(joined.await(10, TimeUnit.SECONDS))
                .as("LiveKit join response")
                .isTrue();
        return socket;
    }

    private static String group(Pattern pattern, String body) {
        Matcher matcher = pattern.matcher(body);
        assertThat(matcher.find()).as("%s in %s", pattern, body).isTrue();
        return matcher.group(1);
    }

    private static void awaitTrue(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (!condition.getAsBoolean()) {
            assertThat(System.nanoTime()).as("condition within 10 s").isLessThan(deadline);
            Thread.sleep(50);
        }
    }
}
