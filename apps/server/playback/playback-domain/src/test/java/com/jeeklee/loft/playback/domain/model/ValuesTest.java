package com.jeeklee.loft.playback.domain.model;

import static com.jeeklee.loft.playback.domain.PlaybackAssertions.assertFails;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ValuesTest {

    @ParameterizedTest
    @ValueSource(ints = {400, 450, 500, 1_000, 1_450, 1_500})
    void delaysFrom400To1500InStepsOf50AreValid(int ms) {
        assertThat(new ListenerDelay(ms).ms()).isEqualTo(ms);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 350, 399, 425, 501, 1_501, 1_550, -500})
    void otherDelaysArePly009(int ms) {
        assertFails(PlaybackErrorCode.INVALID_DELAY, () -> new ListenerDelay(ms));
    }

    @Test
    void theDefaultDelayIs500() {
        assertThat(ListenerDelay.DEFAULT.ms()).isEqualTo(500);
    }

    @Test
    void durationsFromOneSecondToTwentyMinutes() {
        assertThat(new SongDuration(1_000).ms()).isEqualTo(1_000);
        assertThat(new SongDuration(1_200_000).ms()).isEqualTo(1_200_000);
        assertFails(PlaybackErrorCode.DURATION_OUT_OF_RANGE, () -> new SongDuration(999));
        assertFails(PlaybackErrorCode.DURATION_OUT_OF_RANGE, () -> new SongDuration(1_200_001));
        assertFails(PlaybackErrorCode.DURATION_OUT_OF_RANGE, () -> SongDuration.ofMillis(0));
        assertFails(PlaybackErrorCode.DURATION_OUT_OF_RANGE, () -> SongDuration.ofMillis(Long.MAX_VALUE));
    }

    @Test
    void channelIds() {
        assertThat(ChannelId.studio("public-1").value()).isEqualTo("studio:public-1");
        assertThat(ChannelId.studio("public-1").kind()).isEqualTo(ChannelKind.QUEUE);
        assertThat(ChannelId.studio("0190f5c4-0000-7000-8000-000000000001").studioId())
                .contains("0190f5c4-0000-7000-8000-000000000001");
        assertThat(ChannelId.HALL.kind()).isEqualTo(ChannelKind.PLAYLIST);
        assertThat(ChannelId.HALL.studioId()).isEmpty();
        assertThat(new ChannelId("hall")).isEqualTo(ChannelId.HALL);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "Hall",
                "studio:",
                "studio:a b",
                "floor:2",
                "studio:../x",
                "studio:1234567890123456789012345678901234567"
            })
    void malformedChannelsArePly010(String value) {
        assertFails(PlaybackErrorCode.CHANNEL_NOT_FOUND, () -> new ChannelId(value));
    }

    @Test
    void videoIdsAreElevenUrlSafeCharactersAndGiveAnYtimgThumbnail() {
        assertThat(new VideoId("a-b_C123456").thumbnailUrl())
                .isEqualTo("https://i.ytimg.com/vi/a-b_C123456/hqdefault.jpg");
        assertFails(PlaybackErrorCode.INVALID_YOUTUBE_URL, () -> new VideoId("a/b_C123456"));
    }

    @Test
    void titlesAreStrippedAndCut() {
        assertThat(QueueItem.title("  hello ", "x")).isEqualTo("hello");
        assertThat(QueueItem.title("   ", "fallback")).isEqualTo("fallback");
        assertThat(QueueItem.title("가".repeat(250), "x")).hasSize(200);
    }

    @Test
    void performIsForUploadsOnly() {
        QueueItem youtube = Items.song(ChannelId.HALL, 1, 5_000);

        assertFails(
                PlaybackErrorCode.PERFORM_NEEDS_LRC,
                () -> new QueueItem(
                        youtube.id(),
                        youtube.channelId(),
                        1,
                        ItemSource.YOUTUBE,
                        "dQw4w9WgXcQ",
                        "t",
                        youtube.duration(),
                        null,
                        Items.ALICE,
                        "alice",
                        true,
                        youtube.createdAt()));
    }
}
