package com.jeeklee.loft.playback.application.service;

import static com.jeeklee.loft.playback.application.service.PlaybackAssertions.assertFails;
import static com.jeeklee.loft.playback.application.service.PlaybackFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import org.junit.jupiter.api.Test;

class SoundCloudResolveTest {
    @Test
    void preservesPrivateAndUpstreamErrorsAndHallPermissions() {
        PlaybackFixture f = new PlaybackFixture();
        for (var code : new PlaybackErrorCode[] {
            PlaybackErrorCode.INVALID_SOUNDCLOUD_URL, PlaybackErrorCode.SOUNDCLOUD_UNAVAILABLE
        }) {
            var service = new SoundCloudResolveService(f.queue, url -> {
                throw com.jeeklee.loft.shared.exception.ExceptionCreator.create(code);
            });
            assertFails(
                    PlaybackErrorCode.NOT_ALLOWED,
                    () -> service.resolve(
                            ALICE,
                            com.jeeklee.loft.playback.domain.model.channel.ChannelId.HALL,
                            "https://soundcloud.com/a/b"));
            assertFails(
                    code,
                    () -> service.resolve(
                            ADMIN,
                            com.jeeklee.loft.playback.domain.model.channel.ChannelId.HALL,
                            "https://soundcloud.com/a/b"));
        }
    }

    @Test
    void resolvesShareTextAndCanonicalTrackUsingExistingParserAndMetadata() {
        PlaybackFixture f = new PlaybackFixture();
        f.audience.enter(ALICE.id(), PUBLIC_1);
        var service = new SoundCloudResolveService(
                f.queue,
                url -> new com.jeeklee.loft.playback.application.port.SoundCloudMetadata.TrackInfo(
                        "123", "https://soundcloud.com/artist/track", "Track", "Artist", null));
        for (String input : new String[] {
            "https://on.soundcloud.com/abc",
            "Listen to 산책 by 가수\nhttps://on.soundcloud.com/abc",
            "https://soundcloud.com/artist/track"
        }) {
            assertThat(service.resolve(ALICE, PUBLIC_1, input).url()).isEqualTo("https://soundcloud.com/artist/track");
        }
        assertFails(
                PlaybackErrorCode.INVALID_SOUNDCLOUD_URL,
                () -> service.resolve(ALICE, PUBLIC_1, "https://soundcloud.com/a/sets/b"));
        assertFails(
                PlaybackErrorCode.INVALID_SOUNDCLOUD_URL,
                () -> service.resolve(ALICE, PUBLIC_1, "https://soundcloud.com/artist"));
        assertFails(
                PlaybackErrorCode.NOT_INSIDE, () -> service.resolve(BOB, PUBLIC_1, "https://on.soundcloud.com/abc"));
    }
}
