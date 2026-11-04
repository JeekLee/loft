package com.jeeklee.loft.playback.domain.model;

import static com.jeeklee.loft.playback.domain.PlaybackAssertions.assertFails;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class YouTubeUrlTest {

    @ParameterizedTest
    @ValueSource(
            strings = {
                "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
                "https://youtube.com/watch?v=dQw4w9WgXcQ&t=42s",
                "https://m.youtube.com/watch?feature=share&v=dQw4w9WgXcQ",
                "http://www.youtube.com/watch?v=dQw4w9WgXcQ&list=PL123",
                "www.youtube.com/watch?v=dQw4w9WgXcQ",
                "https://youtu.be/dQw4w9WgXcQ",
                "https://youtu.be/dQw4w9WgXcQ?si=abcdef",
                "youtu.be/dQw4w9WgXcQ",
                "https://www.youtube.com/shorts/dQw4w9WgXcQ",
                "https://youtube.com/shorts/dQw4w9WgXcQ/",
                "https://music.youtube.com/watch?v=dQw4w9WgXcQ&feature=share",
                "https://www.youtube.com/embed/dQw4w9WgXcQ",
                "https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ?start=3",
                "  https://WWW.YOUTUBE.COM/watch?v=dQw4w9WgXcQ  "
            })
    void acceptedShapesGiveTheVideoId(String url) {
        assertThat(YouTubeUrl.parse(url)).isEqualTo(new VideoId("dQw4w9WgXcQ"));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "   ",
                "dQw4w9WgXcQ",
                "https://www.youtube.com/watch?v=short",
                "https://www.youtube.com/watch?v=dQw4w9WgXcQx",
                "https://www.youtube.com/watch?v=dQw4w9WgXc!",
                "https://www.youtube.com/watch",
                "https://www.youtube.com/watch?vv=dQw4w9WgXcQ",
                "https://www.youtube.com/channel/UCdQw4w9WgXcQ",
                "https://www.youtube.com/playlist?list=PLdQw4w9WgXcQ",
                "https://youtu.be/",
                "https://youtu.be/dQw4w9WgXcQ/extra",
                "https://evil.example/watch?v=dQw4w9WgXcQ",
                "https://youtube.com.evil.example/watch?v=dQw4w9WgXcQ",
                "https://user@www.youtube.com/watch?v=dQw4w9WgXcQ",
                "javascript:alert(1)",
                "ftp://www.youtube.com/watch?v=dQw4w9WgXcQ",
                "https://music.youtube.com/shorts/x",
                "https://www.youtube.com/embed/",
                "https://www.youtube.com/watch?v=dQw4w9WgXcQ%20"
            })
    void anythingElseIsPly001(String url) {
        assertFails(PlaybackErrorCode.INVALID_YOUTUBE_URL, () -> YouTubeUrl.parse(url));
    }

    @org.junit.jupiter.api.Test
    void overlongInputIsPly001() {
        String url = "https://youtu.be/dQw4w9WgXcQ?x=" + "a".repeat(YouTubeUrl.MAX_LENGTH);

        assertFails(PlaybackErrorCode.INVALID_YOUTUBE_URL, () -> YouTubeUrl.parse(url));
    }
}
