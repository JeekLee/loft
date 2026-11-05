package com.jeeklee.loft.playback.application.service;

import static com.jeeklee.loft.playback.application.service.PlaybackAssertions.assertFails;
import static com.jeeklee.loft.playback.application.service.PlaybackFixture.ADMIN;
import static com.jeeklee.loft.playback.application.service.PlaybackFixture.ALICE;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.playback.domain.model.ChannelId;
import com.jeeklee.loft.playback.domain.model.ItemSource;
import com.jeeklee.loft.playback.domain.model.LyricsKind;
import com.jeeklee.loft.playback.domain.model.UploadId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HallPlaylistServiceTest {

    private PlaybackFixture f;

    @BeforeEach
    void setUp() {
        f = new PlaybackFixture();
    }

    @Test
    void anAdminBuildsThePlaylistFromTheirUploads() {
        UploadId u1 = f.upload(ADMIN, 60_000, LyricsKind.LRC);
        UploadId u2 = f.upload(ADMIN, 60_000, LyricsKind.NONE);

        ItemView p1 = f.hall.add(ADMIN, u1);
        ItemView p2 = f.hall.add(ADMIN, u2);
        f.hall.move(ADMIN, p2.id(), 0);
        f.hall.setDelay(ADMIN, 800);

        PlaybackStateView state = f.hall.state(ADMIN);
        assertThat(state.channelId()).isEqualTo(ChannelId.HALL);
        assertThat(state.upcoming()).extracting(ItemView::id).containsExactly(p2.id(), p1.id());
        assertThat(state.listenerDelayMs()).isEqualTo(800);
        assertThat(p1.lyrics()).isEqualTo(LyricsKind.LRC);

        f.hall.remove(ADMIN, p2.id());
        assertThat(f.hall.state(ADMIN).upcoming()).extracting(ItemView::id).containsExactly(p1.id());
    }

    @Test
    void adminsCanAddYouTubeWithTheSameValidationAsStudioQueues() {
        String url = f.video(60_000);
        ItemView item = f.hall.add(ADMIN, ItemSource.YOUTUBE, url);
        assertThat(item.source()).isEqualTo(ItemSource.YOUTUBE);
        assertThat(item.durationMs()).isEqualTo(60_000);
        assertThat(f.hall.state(ADMIN).upcoming()).extracting(ItemView::id).containsExactly(item.id());
        assertFails(PlaybackErrorCode.NOT_ALLOWED, () -> f.hall.add(ALICE, ItemSource.YOUTUBE, url));
        assertFails(
                PlaybackErrorCode.INVALID_YOUTUBE_URL,
                () -> f.hall.add(ADMIN, ItemSource.YOUTUBE, "https://example.com"));
        assertFails(
                PlaybackErrorCode.VIDEO_NOT_PLAYABLE,
                () -> f.hall.add(ADMIN, ItemSource.YOUTUBE, "https://youtu.be/abcdefghijk"));
    }

    @Test
    void someoneElsesOrAnUnknownUploadIsPly013() {
        UploadId alices = f.upload(ALICE, 60_000, LyricsKind.NONE);

        assertFails(PlaybackErrorCode.UPLOAD_NOT_FOUND, () -> f.hall.add(ADMIN, alices));
        assertFails(PlaybackErrorCode.UPLOAD_NOT_FOUND, () -> f.hall.add(ADMIN, ItemSource.UPLOAD, "not-an-id"));
    }

    @Test
    void nonAdminsArePly006() {
        UploadId alices = f.upload(ALICE, 60_000, LyricsKind.NONE);

        assertFails(PlaybackErrorCode.NOT_ALLOWED, () -> f.hall.add(ALICE, alices));
        assertFails(PlaybackErrorCode.NOT_ALLOWED, () -> f.hall.setDelay(ALICE, 800));
        assertFails(PlaybackErrorCode.NOT_ALLOWED, () -> f.hall.setDelay(ALICE, 425)); // permission before value
        assertFails(PlaybackErrorCode.NOT_ALLOWED, () -> f.hall.state(ALICE));
    }

    @Test
    void theHallPlaysForPeopleOnTheGroundFloorAndRepeats() {
        UploadId u = f.upload(ADMIN, 10_000, LyricsKind.NONE);
        ItemView only = f.hall.add(ADMIN, u);
        f.audience.enter(ALICE.id(), ChannelId.HALL);
        f.engine.occupancyChanged(ChannelId.HALL, true);
        long first = f.state(ChannelId.HALL).nowPlaying().startedAtServerMs();

        f.scheduler.advanceTo(java.time.Instant.ofEpochMilli(first + 10_000));

        assertThat(f.playing(ChannelId.HALL)).isEqualTo(only.id());
        assertThat(f.state(ChannelId.HALL).nowPlaying().startedAtServerMs()).isEqualTo(first + 11_500);
        assertThat(f.state(ChannelId.HALL).upcoming()).hasSize(1);
    }
}
