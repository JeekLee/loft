package com.jeeklee.loft.playback.application.service;

import static com.jeeklee.loft.playback.application.service.PlaybackAssertions.assertFails;
import static com.jeeklee.loft.playback.application.service.PlaybackFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.playback.application.dto.ItemView;
import com.jeeklee.loft.playback.application.port.SoundCloudMetadata;
import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.playback.domain.model.channel.ItemSource;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SoundCloudQueueTest {
    @Test
    void usesAuthorAndTitleAndMeasuredLength() {
        PlaybackFixture f = new PlaybackFixture();
        f.audience.enter(ALICE.id(), PUBLIC_1);
        ItemView item = f.queue.addSoundCloud(ALICE, PUBLIC_1, "https://soundcloud.com/a/b", OptionalInt.of(123000));
        assertThat(item.source()).isEqualTo(ItemSource.SOUNDCLOUD);
        assertThat(item.title()).isEqualTo("Artist - Track");
        assertThat(item.durationMs()).isEqualTo(123000);
        assertThat(item.perform()).isFalse();
    }

    @ParameterizedTest
    @CsvSource({
        "WHATISMA HAPPINESS (Prod. by Add Blessed) by Small Kidd,Small Kidd,Small Kidd - WHATISMA HAPPINESS (Prod. by Add Blessed)",
        "Bassagong X BLNK - SlotMachine (prod.BLNK) by Legitgoons,Legitgoons,Legitgoons - Bassagong X BLNK - SlotMachine (prod.BLNK)",
        "Track,Artist,Artist - Track",
        "Track by Someone Else,Artist,Artist - Track by Someone Else",
        "  Track by ARTIST  ,  Artist  ,Artist - Track",
        "Track by Artist by Artist,Artist,Artist - Track by Artist"
    })
    void stripsExactlyOneTrailingMatchingAuthor(String title, String author, String expected) {
        PlaybackFixture f = new PlaybackFixture();
        SoundCloudMetadata metadata = url -> new SoundCloudMetadata.TrackInfo("123", url.value(), title, author, null);
        assertThat(QueueService.soundCloudItem(
                                ALICE,
                                PUBLIC_1,
                                "https://soundcloud.com/a/b",
                                OptionalInt.of(1000),
                                metadata,
                                new ItemIdGenerator(f.clock, new java.security.SecureRandom()),
                                f.clock)
                        .title())
                .isEqualTo(expected);
    }

    @Test
    void refusesMissingAndOutOfRangeLengthsBeforeMetadataAndChecksPermissionFirst() {
        PlaybackFixture f = new PlaybackFixture();
        assertFails(
                PlaybackErrorCode.NOT_INSIDE, () -> f.queue.addSoundCloud(ALICE, PUBLIC_1, "bad", OptionalInt.empty()));
        f.audience.enter(ALICE.id(), PUBLIC_1);
        for (OptionalInt length :
                new OptionalInt[] {OptionalInt.empty(), OptionalInt.of(999), OptionalInt.of(1200001)}) {
            assertFails(
                    PlaybackErrorCode.DURATION_OUT_OF_RANGE,
                    () -> f.queue.addSoundCloud(ALICE, PUBLIC_1, "https://soundcloud.com/a/b", length));
        }
        assertFails(
                PlaybackErrorCode.INVALID_SOUNDCLOUD_URL,
                () -> f.queue.addSoundCloud(ALICE, PUBLIC_1, "https://soundcloud.com/a/sets/b", OptionalInt.of(1000)));
    }

    @Test
    void hallAllowsOnlyAdmins() {
        PlaybackFixture f = new PlaybackFixture();
        assertFails(PlaybackErrorCode.NOT_ALLOWED, () -> f.hall.addSoundCloud(ALICE, "bad", OptionalInt.of(1000)));
        assertThat(f.hall.addSoundCloud(ADMIN, "https://soundcloud.com/a/b", OptionalInt.of(1000))
                        .source())
                .isEqualTo(ItemSource.SOUNDCLOUD);
    }

    @Test
    void soundCloudUsesTheExistingPerPersonQueueLimit() {
        PlaybackFixture f = new PlaybackFixture();
        f.audience.enter(ALICE.id(), PUBLIC_1);
        for (int i = 0; i < 6; i++) {
            f.queue.addSoundCloud(ALICE, PUBLIC_1, "https://soundcloud.com/a/b", OptionalInt.of(1000));
        }
        assertFails(
                PlaybackErrorCode.QUEUE_FULL,
                () -> f.queue.addSoundCloud(ALICE, PUBLIC_1, "https://soundcloud.com/a/b", OptionalInt.of(1000)));
    }

    @Test
    void emptyAuthorUsesTitleAloneAndLongTitlesAreTrimmed() {
        PlaybackFixture f = new PlaybackFixture();
        SoundCloudMetadata emptyAuthor =
                url -> new SoundCloudMetadata.TrackInfo("123", url.value(), "  Title  ", " ", null);
        assertThat(QueueService.soundCloudItem(
                                ALICE,
                                PUBLIC_1,
                                "https://soundcloud.com/a/b",
                                OptionalInt.of(1000),
                                emptyAuthor,
                                new ItemIdGenerator(f.clock, new java.security.SecureRandom()),
                                f.clock)
                        .title())
                .isEqualTo("Title");
        SoundCloudMetadata longTitle =
                url -> new SoundCloudMetadata.TrackInfo("123", url.value(), "가".repeat(250), "Artist", null);
        assertThat(QueueService.soundCloudItem(
                                ALICE,
                                PUBLIC_1,
                                "https://soundcloud.com/a/b",
                                OptionalInt.of(1000),
                                longTitle,
                                new ItemIdGenerator(f.clock, new java.security.SecureRandom()),
                                f.clock)
                        .title())
                .hasSize(200)
                .startsWith("Artist - ");
    }
}
