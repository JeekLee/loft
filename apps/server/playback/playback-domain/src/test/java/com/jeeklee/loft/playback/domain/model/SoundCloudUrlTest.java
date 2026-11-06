package com.jeeklee.loft.playback.domain.model;

import static com.jeeklee.loft.playback.domain.PlaybackAssertions.assertFails;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import org.junit.jupiter.api.Test;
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

    @ParameterizedTest
    @ValueSource(
            strings = {
                "Listen to 산책 by 최강성윤 on #SoundCloud\nhttps://soundcloud.com/a/b",
                "Listen to 산책\r\nhttps://soundcloud.com/a/b 뒤의 설명",
                "https://example.com/first 산책 https://soundcloud.com/a/b.,;:!?)]}>\"'，。；：！？）］｝＞＂＇",
                "https://soundcloud.com/a/b https://soundcloud.com/c/d",
                "https://example.com?contact=@soundcloud.com/a/b 산책 https://soundcloud.com/a/b"
            })
    void extractsFirstSoundCloudUrl(String input) {
        assertThat(SoundCloudUrl.parse(input).value()).isEqualTo("https://soundcloud.com/a/b");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "산책 by 최강성윤",
                "Listen https://soundcloud.com/a/sets/b",
                "Listen https://soundcloud.com/a/likes",
                "Listen https://soundcloud.com/a/b?secret_token=s-x",
                "산책 https://soundcloud.com/a/b?note='x'&secret_token=s-x",
                "Listen soundcloud.com/a/b"
            })
    void rejectsInvalidShareText(String input) {
        assertFails(PlaybackErrorCode.INVALID_SOUNDCLOUD_URL, () -> SoundCloudUrl.parse(input));
    }

    @Test
    void extractsExampleShortLink() {
        var url = SoundCloudUrl.parse("Listen to GongGongGoo009 - 산책 by 최강성윤 on #SoundCloud\n"
                + "https://on.soundcloud.com/HJ5Z94RannNVZZIsOk");
        assertThat(url.value()).isEqualTo("https://on.soundcloud.com/HJ5Z94RannNVZZIsOk");
        assertThat(url.shortLink()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "https://soundcloud.com/a/sets/b https://soundcloud.com/a/b",
                "https://soundcloud.com.evil.com/a/b",
                "https://evil.com/?url=https://soundcloud.com/a/b",
                "산책 http://soundcloud.com/a/b https://soundcloud.com/c/d"
            })
    void doesNotSkipInvalidFirstLinkOrSalvageEmbeddedUrls(String input) {
        assertFails(PlaybackErrorCode.INVALID_SOUNDCLOUD_URL, () -> SoundCloudUrl.parse(input));
    }

    @Test
    void boundsEntireShareTextBeforeExtracting() {
        String link = "https://soundcloud.com/a/b";
        String bounded = "산".repeat(2048 - link.length() - 1) + " " + link;
        assertThat(SoundCloudUrl.parse(bounded).value()).isEqualTo(link);
        assertFails(PlaybackErrorCode.INVALID_SOUNDCLOUD_URL, () -> SoundCloudUrl.parse("산" + bounded));
    }
}
