package com.jeeklee.loft.playback.infrastructure.youtube;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.playback.application.port.YouTubeMetadata;
import com.jeeklee.loft.playback.application.port.YouTubeMetadata.VideoInfo;
import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.playback.domain.model.VideoId;
import com.jeeklee.loft.shared.exception.AbstractException;
import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.OptionalLong;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The Data API and oEmbed adapters against a local fake server (no real network): normal, 404, 401, no embed, timeout. */
class YouTubeMetadataTest {

    private static final VideoId VIDEO = new VideoId("dQw4w9WgXcQ");
    private static final String KEY = "secret-api-key-123";

    private FakeYouTubeServer server;

    @BeforeEach
    void start() throws IOException {
        server = new FakeYouTubeServer();
    }

    @AfterEach
    void stop() {
        server.close();
    }

    @Nested
    class DataApi {

        private YouTubeMetadata adapter() {
            return new YouTubeConfig()
                    .youTubeMetadata(new YouTubeProperties(
                            KEY, server.url("/youtube/v3"), server.url("/oembed"), Duration.ofMillis(500)));
        }

        @Test
        void readsTitleAndIsoDurationWithTheKeyOnTheRightRequest() {
            server.answer(200, video("true", "public", "PT4M13S", null));

            VideoInfo info = adapter().lookup(VIDEO);

            assertThat(info).isEqualTo(new VideoInfo("Never Gonna Give You Up", OptionalLong.of(253_000)));
            URI request = server.requests().get(0);
            assertThat(request.getPath()).isEqualTo("/youtube/v3/videos");
            assertThat(request.getQuery())
                    .contains("part=snippet,contentDetails,status")
                    .contains("id=dQw4w9WgXcQ")
                    .contains("key=" + KEY);
        }

        @Test
        void aLiveVideoHasZeroDurationWhichTheServiceRefuses() {
            server.answer(200, video("true", "public", "P0D", null));

            assertThat(adapter().lookup(VIDEO).durationMs()).hasValue(0);
        }

        @Test
        void noSuchVideoIsPly002() {
            server.answer(200, "{\"items\":[]}");
            assertFails(PlaybackErrorCode.VIDEO_NOT_PLAYABLE, () -> adapter().lookup(VIDEO));
            server.answer(404, "{}");
            assertFails(PlaybackErrorCode.VIDEO_NOT_PLAYABLE, () -> adapter().lookup(VIDEO));
        }

        @Test
        void notEmbeddablePrivateOrAgeRestrictedIsPly002() {
            server.answer(200, video("false", "public", "PT3M", null));
            assertFails(PlaybackErrorCode.VIDEO_NOT_PLAYABLE, () -> adapter().lookup(VIDEO));
            server.answer(200, video("true", "private", "PT3M", null));
            assertFails(PlaybackErrorCode.VIDEO_NOT_PLAYABLE, () -> adapter().lookup(VIDEO));
            server.answer(200, video("true", "public", "PT3M", "ytAgeRestricted"));
            assertFails(PlaybackErrorCode.VIDEO_NOT_PLAYABLE, () -> adapter().lookup(VIDEO));
        }

        @Test
        void anUnlistedVideoPlays() {
            server.answer(200, video("true", "unlisted", "PT3M", null));

            assertThat(adapter().lookup(VIDEO).durationMs()).hasValue(180_000);
        }

        @ParameterizedTest
        @ValueSource(ints = {400, 401, 403, 429, 500, 503})
        void aRefusedKeyQuotaOrServerErrorIsPly011AndNeverLeaksTheKey(int status) {
            server.answer(status, "{\"error\":{\"message\":\"API key not valid\"}}");

            assertThatThrownBy(() -> adapter().lookup(VIDEO))
                    .isInstanceOf(AbstractException.class)
                    .satisfies(e -> assertThat(((AbstractException) e).errorCode())
                            .isEqualTo(PlaybackErrorCode.YOUTUBE_UNAVAILABLE))
                    .satisfies(YouTubeMetadataTest::keyNowhere);
        }

        @Test
        void aTimeoutIsPly011() {
            server.answer(200, video("true", "public", "PT3M", null));
            server.delay(2_000);

            long started = System.nanoTime();
            assertThatThrownBy(() -> adapter().lookup(VIDEO))
                    .satisfies(e -> assertThat(((AbstractException) e).errorCode())
                            .isEqualTo(PlaybackErrorCode.YOUTUBE_UNAVAILABLE))
                    .satisfies(YouTubeMetadataTest::keyNowhere);
            assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofMillis(1_500));
        }

        @Test
        void aSlowDrippingBodyIsCutAtTheTimeout() {
            server.answer(200, video("true", "public", "PT3M", null)); // ~250 bytes = ~25 s at 100 ms each
            server.drip(true);

            long started = System.nanoTime();
            assertFails(PlaybackErrorCode.YOUTUBE_UNAVAILABLE, () -> adapter().lookup(VIDEO));
            assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofMillis(1_500));
        }

        @Test
        void brokenJsonIsPly011() {
            server.answer(200, "{not json");

            assertFails(PlaybackErrorCode.YOUTUBE_UNAVAILABLE, () -> adapter().lookup(VIDEO));
        }
    }

    @Nested
    class OEmbed {

        private YouTubeMetadata adapter() {
            return new YouTubeConfig()
                    .youTubeMetadata(new YouTubeProperties(
                            "  ", server.url("/youtube/v3"), server.url("/oembed"), Duration.ofMillis(500)));
        }

        @Test
        void readsTheTitleAndLeavesTheDurationToTheBrowser() {
            server.answer(200, "{\"title\":\"Never Gonna Give You Up\",\"thumbnail_url\":\"https://evil/x.jpg\"}");

            VideoInfo info = adapter().lookup(VIDEO);

            assertThat(info).isEqualTo(new VideoInfo("Never Gonna Give You Up", OptionalLong.empty()));
            URI request = server.requests().get(0);
            assertThat(request.getPath()).isEqualTo("/oembed");
            assertThat(request.getQuery())
                    .contains("url=https://www.youtube.com/watch?v=dQw4w9WgXcQ")
                    .contains("format=json");
        }

        @ParameterizedTest
        @ValueSource(ints = {400, 401, 403, 404})
        void unknownPrivateOrNotEmbeddableIsPly002(int status) {
            server.answer(status, "Unauthorized");

            assertFails(PlaybackErrorCode.VIDEO_NOT_PLAYABLE, () -> adapter().lookup(VIDEO));
        }

        @ParameterizedTest
        @ValueSource(ints = {429, 500, 502})
        void otherFailuresArePly011(int status) {
            server.answer(status, "oops");

            assertFails(PlaybackErrorCode.YOUTUBE_UNAVAILABLE, () -> adapter().lookup(VIDEO));
        }

        @Test
        void aTimeoutIsPly011() {
            server.delay(2_000);

            assertFails(PlaybackErrorCode.YOUTUBE_UNAVAILABLE, () -> adapter().lookup(VIDEO));
        }
    }

    @Test
    void anUnreachableServerIsPly011() {
        URI closed = server.url("/youtube/v3");
        server.close();
        YouTubeMetadata adapter =
                new YouTubeConfig().youTubeMetadata(new YouTubeProperties(KEY, closed, closed, Duration.ofMillis(500)));

        assertThatThrownBy(() -> adapter.lookup(VIDEO))
                .satisfies(e -> assertThat(((AbstractException) e).errorCode())
                        .isEqualTo(PlaybackErrorCode.YOUTUBE_UNAVAILABLE))
                .satisfies(YouTubeMetadataTest::keyNowhere);
    }

    @Test
    void thePropertiesNeverPrintTheKey() {
        YouTubeProperties properties =
                new YouTubeProperties(KEY, URI.create("https://a"), URI.create("https://b"), Duration.ofSeconds(3));

        assertThat(properties.toString()).doesNotContain(KEY).contains("apiKey=<set>");
    }

    private static void keyNowhere(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            assertThat(String.valueOf(t.getMessage())).doesNotContain(KEY);
        }
        assertThat(e.getCause()).isNull();
    }

    private static void assertFails(PlaybackErrorCode code, ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOf(AbstractException.class)
                .extracting(e -> ((AbstractException) e).errorCode())
                .isEqualTo(code);
    }

    private static String video(String embeddable, String privacy, String duration, String rating) {
        String contentRating = rating == null ? "{}" : "{\"ytRating\":\"" + rating + "\"}";
        return """
                {"items":[{"id":"dQw4w9WgXcQ",
                  "snippet":{"title":"Never Gonna Give You Up"},
                  "contentDetails":{"duration":"%s","contentRating":%s},
                  "status":{"embeddable":%s,"privacyStatus":"%s"}}]}
                """.formatted(duration, contentRating, embeddable, privacy);
    }
}
