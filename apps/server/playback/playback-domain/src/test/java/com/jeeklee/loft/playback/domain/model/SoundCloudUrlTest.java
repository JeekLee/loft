package com.jeeklee.loft.playback.domain.model;

import static com.jeeklee.loft.playback.domain.PlaybackAssertions.assertFails;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SoundCloudUrlTest {
    @ParameterizedTest
    @ValueSource(
            strings = {
                "https://soundcloud.com/a/b",
                "https://WWW.SoundCloud.COM/a/b?x=1#t",
                "https://m.soundcloud.com/a/b"
            })
    void canonicalizes(String input) {
        assertThat(SoundCloudUrl.parse(input).value()).isEqualTo("https://soundcloud.com/a/b");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "https://soundcloud.com/a/sets/x",
                "https://soundcloud.com/a",
                "https://soundcloud.com/a/likes",
                "https://soundcloud.com/a/reposts",
                "https://soundcloud.com/a/tracks",
                "https://soundcloud.com/a/albums",
                "https://soundcloud.com/a/popular-tracks",
                "https://soundcloud.com/a/b/s-secret",
                "https://evil.example/a/b",
                "http://soundcloud.com/a/b",
                "https://user@soundcloud.com/a/b",
                "https://soundcloud.com:8080/a/b",
                "https://soundcloud.com/a/%62",
                "https://soundcloud.com/a/b?secret_token=s-xyz"
            })
    void rejectsNonPublicTracks(String input) {
        assertFails(PlaybackErrorCode.INVALID_SOUNDCLOUD_URL, () -> SoundCloudUrl.parse(input));
    }
}
