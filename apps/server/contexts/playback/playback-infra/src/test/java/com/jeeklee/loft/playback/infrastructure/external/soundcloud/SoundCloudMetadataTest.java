package com.jeeklee.loft.playback.infrastructure.external.soundcloud;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.playback.domain.model.channel.SoundCloudUrl;
import com.jeeklee.loft.playback.infrastructure.exception.SanitizedUpstreamFailure;
import com.jeeklee.loft.shared.exception.AbstractException;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SoundCloudMetadataTest {
    private static final SoundCloudUrl TRACK = SoundCloudUrl.parse("https://soundcloud.com/artist/track");
    private static final String BODY = body("579996300");

    private static String body(String id) {
        return """
                {"title":"Track", "author_name":"Artist", "thumbnail_url":"https://i1.sndcdn.com/cover.jpg",
                "html":"<iframe width=\\"100%\\" height=\\"400\\" scrolling=\\"no\\" frameborder=\\"no\\" allow=\\"autoplay; encrypted-media\\" src=\\"https://w.soundcloud.com/player/?visual=true&url=https%3A%2F%2Fapi.soundcloud.com%2Ftracks%2FTRACK_ID&show_artwork=true\\"></iframe>"}
                """.replace("TRACK_ID", id);
    }

    // Successful lookups get a generous deadline so a cold HTTP client on a busy build machine cannot time out.
    private static final Duration DEADLINE = Duration.ofSeconds(5);
    // Kept well below the fake server's 1 s delay so the deadline test still trips.
    private static final Duration SHORT_DEADLINE = Duration.ofMillis(300);

    private static OEmbedSoundCloudMetadata client(FakeSoundCloudServer server) {
        return client(server, DEADLINE);
    }

    private static OEmbedSoundCloudMetadata client(FakeSoundCloudServer server, Duration deadline) {
        return new OEmbedSoundCloudMetadata(new SoundCloudHttp(deadline), server.url("/oembed"), server.url(""));
    }

    @Test
    void invalidJsonKeepsSanitizedCauseTypeWithoutExposingIt() throws Exception {
        try (var server = new FakeSoundCloudServer()) {
            server.answer(200, "{broken secret response");
            assertThatThrownBy(() -> client(server).lookup(TRACK))
                    .isInstanceOf(AbstractException.class)
                    .hasCauseInstanceOf(SanitizedUpstreamFailure.class)
                    .satisfies(e -> assertThat(e.getCause())
                            .hasMessage("com.fasterxml.jackson.core.JsonParseException")
                            .hasNoCause())
                    .hasMessageNotContaining("secret");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"579996300", "465026904"})
    void readsPublicMetadataAndEncodedTrackId(String id) throws Exception {
        try (var server = new FakeSoundCloudServer()) {
            server.answer(200, body(id));
            var info = client(server).lookup(TRACK);
            assertThat(info.id()).isEqualTo(id);
            assertThat(info.title()).isEqualTo("Track");
            assertThat(info.author()).isEqualTo("Artist");
            assertThat(info.thumbnailUrl()).isEqualTo("https://i1.sndcdn.com/cover.jpg");
            assertThat(info.permalink()).isEqualTo(TRACK.value());
            assertThat(server.requests().getFirst().getRawQuery())
                    .contains("format=json", "url=https%3A%2F%2Fsoundcloud.com%2Fartist%2Ftrack");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "abc", "123abc", "123/extra", "123?secret_token=x", "123456789012345678901", "%ZZ"})
    void oddTrackIdsArePermanent(String id) throws Exception {
        try (var server = new FakeSoundCloudServer()) {
            server.answer(200, body(id));
            assertCode(() -> client(server).lookup(TRACK), "PLY-014");
        }
    }

    @Test
    void acceptsAlreadyDecodedTrackUrl() throws Exception {
        try (var server = new FakeSoundCloudServer()) {
            server.answer(
                    200,
                    BODY.replace("https%3A%2F%2Fapi.soundcloud.com%2Ftracks%2F", "https://api.soundcloud.com/tracks/"));
            assertThat(client(server).lookup(TRACK).id()).isEqualTo("579996300");
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {401, 403, 404})
    void privateOrUnknownIsPermanent(int status) throws Exception {
        try (var server = new FakeSoundCloudServer()) {
            server.answer(status, "{}");
            assertCode(() -> client(server).lookup(TRACK), "PLY-014");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "", "null"})
    void missingIdIsPermanent(String body) throws Exception {
        try (var server = new FakeSoundCloudServer()) {
            server.answer(200, body);
            assertCode(() -> client(server).lookup(TRACK), "PLY-014");
        }
    }

    @Test
    void upstreamFailureIsTransient() throws Exception {
        try (var server = new FakeSoundCloudServer()) {
            server.answer(503, "{}");
            assertCode(() -> client(server).lookup(TRACK), "PLY-015");
            assertThat(server.requests()).hasSize(1);
        }
    }

    @Test
    void timeoutAndDrippingBodyHaveAHardDeadline() throws Exception {
        try (var server = new FakeSoundCloudServer()) {
            server.answer(200, BODY);
            server.delay(1000);
            long start = System.nanoTime();
            assertCode(() -> client(server, SHORT_DEADLINE).lookup(TRACK), "PLY-015");
            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(2));
            server.delay(0);
            server.drip(true);
            start = System.nanoTime();
            assertCode(() -> client(server, SHORT_DEADLINE).lookup(TRACK), "PLY-015");
            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(2));
        }
    }

    @Test
    void resolvesExactlyOneWhitelistedRedirect() throws Exception {
        try (var shortServer = new FakeSoundCloudServer();
                var embedServer = new FakeSoundCloudServer()) {
            shortServer.answer(302, "{}");
            shortServer.redirect("https://m.soundcloud.com/artist/track?si=share");
            embedServer.answer(200, BODY);
            var client = new OEmbedSoundCloudMetadata(
                    new SoundCloudHttp(DEADLINE), embedServer.url("/oembed"), shortServer.url(""));
            var info = client.lookup(SoundCloudUrl.parse("https://on.soundcloud.com/abc"));
            assertThat(info.permalink()).isEqualTo(TRACK.value());
            assertThat(shortServer.requests()).hasSize(1);
            assertThat(embedServer.requests()).hasSize(1);
        }
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "https://evil.example/a/b",
                "Listen https://soundcloud.com/a/b",
                "(https://soundcloud.com/a/b)",
                "https://soundcloud.com/a/b https://soundcloud.com/c/d",
                "https://on.soundcloud.com/second",
                "https://soundcloud.com/a/sets/x",
                "https://soundcloud.com/a/b/s-secret"
            })
    void rejectsRedirectChainsAndNonTracks(String target) throws Exception {
        try (var server = new FakeSoundCloudServer()) {
            server.answer(302, "{}");
            server.redirect(target);
            assertCode(() -> client(server).lookup(SoundCloudUrl.parse("https://on.soundcloud.com/abc")), "PLY-014");
            assertThat(server.requests()).hasSize(1);
        }
    }

    private static void assertCode(Runnable action, String code) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(
                        AbstractException.class,
                        e -> assertThat(e.errorCode().getCode()).isEqualTo(code));
    }
}
