package com.jeeklee.loft.playback.application.service;

import static com.jeeklee.loft.playback.application.service.PlaybackAssertions.assertFails;
import static com.jeeklee.loft.playback.application.service.PlaybackFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.playback.domain.model.QueueItem;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class StudioPlaylistServiceTest {
    private final PlaybackFixture f = new PlaybackFixture();

    @Test
    void playlistPersistsWhileQueueFinishesAndRestartResumesAfterStoredCursor() {
        f.engine.configureStudioPlaylist(true);
        var a = f.playlist.addUpload(OWNER, ALLOCATED, f.upload(OWNER, 1000), false);
        var b = f.playlist.addUpload(OWNER, ALLOCATED, f.upload(OWNER, 1000), false);
        f.audience.enter(ALICE.id(), ALLOCATED);
        f.engine.occupancyChanged(ALLOCATED, true);
        var state = f.state(ALLOCATED);
        assertThat(state.nowPlaying().item()).isEqualTo(a);
        assertThat(state.nowPlaying().fromPlaylist()).isTrue();
        assertThat(state.playlistSize()).isEqualTo(2);
        assertThat(state.playlistIndex()).isEqualTo(1);
        assertThat(state.playlistNext()).containsExactly(b);
        var queued = f.add(ALICE, ALLOCATED, 1000);
        assertThat(f.playing(ALLOCATED)).isEqualTo(a.id());
        f.scheduler.advance(Duration.ofMillis(2500));
        assertThat(f.playing(ALLOCATED)).isEqualTo(queued.id());
        assertThat(f.state(ALLOCATED).nowPlaying().fromPlaylist()).isFalse();
        f.scheduler.advance(Duration.ofMillis(2500));
        assertThat(f.playing(ALLOCATED)).isEqualTo(b.id());
        assertThat(f.channels.stored(ALLOCATED).items())
                .extracting(QueueItem::id)
                .containsExactly(a.id(), b.id());
        var restarted = new PlaybackFixture(f.clock, f.channels);
        restarted.engine.configureStudioPlaylist(true);
        restarted.audience.enter(ALICE.id(), ALLOCATED);
        assertThat(restarted.state(ALLOCATED).nowPlaying().item().id()).isEqualTo(a.id());
        assertThat(restarted.channels.stored(ALLOCATED).playlistCursor().itemId())
                .isEqualTo(a.id());
    }

    @Test
    void managersOnlyIncludingSkipRegardlessOfQueueRights() {
        f.engine.configureStudioPlaylist(true);
        var upload = f.upload(OWNER, 1000);
        var item = f.playlist.addUpload(OWNER, ALLOCATED, upload, false);
        assertFails(PlaybackErrorCode.NOT_INSIDE, () -> f.playlist.get(ALICE, ALLOCATED));
        assertFails(PlaybackErrorCode.NOT_ALLOWED, () -> f.playlist.addUpload(ADMIN, ALLOCATED, upload, false));
        assertFails(PlaybackErrorCode.UPLOAD_NOT_FOUND, () -> f.playlist.addUpload(ADMIN, PUBLIC_1, upload, false));
        assertFails(PlaybackErrorCode.PLAYLIST_PERFORM, () -> f.playlist.addUpload(OWNER, ALLOCATED, upload, true));
        assertFails(PlaybackErrorCode.DUPLICATE_SOURCE, () -> f.playlist.addUpload(OWNER, ALLOCATED, upload, false));
        assertThat(f.playlist.addUpload(OWNER, ALLOCATED, upload, false, true).status())
                .isEqualTo(StudioPlaylistService.AddStatus.DUPLICATE);
        f.audience.enter(ALICE.id(), ALLOCATED);
        f.engine.occupancyChanged(ALLOCATED, true);
        assertThat(f.playlist.get(ALICE, ALLOCATED).items()).hasSize(1);
        assertFails(PlaybackErrorCode.NOT_ALLOWED, () -> f.queue.skip(ALICE, ALLOCATED, item.id()));
        assertFails(PlaybackErrorCode.NOT_ALLOWED, () -> f.queue.skip(ADMIN, ALLOCATED, item.id()));
        assertFails(PlaybackErrorCode.ITEM_NOT_FOUND, () -> f.queue.remove(OWNER, ALLOCATED, item.id()));
        f.queue.skip(OWNER, ALLOCATED, item.id());
        assertThat(f.playing(ALLOCATED)).isEqualTo(item.id());
    }

    @Test
    void uploadDeletionAdvancesAndCloseClearsBothLanesAndCursor() {
        f.engine.configureStudioPlaylist(true);
        var upload = f.upload(OWNER, 1000);
        f.playlist.addUpload(OWNER, ALLOCATED, upload, false);
        var b = f.playlist.addUpload(OWNER, ALLOCATED, f.upload(OWNER, 1000), false);
        f.audience.enter(ALICE.id(), ALLOCATED);
        f.engine.occupancyChanged(ALLOCATED, true);
        f.uploads.remove(upload);
        f.queue.removeUpload(upload);
        assertThat(f.playing(ALLOCATED)).isEqualTo(b.id());
        f.add(ALICE, ALLOCATED, 1000);
        f.engine.close(ALLOCATED);
        assertThat(f.channels.stored(ALLOCATED).items()).isEmpty();
        assertThat(f.channels.stored(ALLOCATED).playlistCursor()).isNull();
    }

    @Test
    void disabledEngineIgnoresStoredPlaylistAndEmitsEmptyAdditiveFields() {
        f.playlist.addUpload(OWNER, ALLOCATED, f.upload(OWNER, 1000), false);
        f.audience.enter(ALICE.id(), ALLOCATED);
        f.engine.occupancyChanged(ALLOCATED, true);
        var state = f.state(ALLOCATED);
        assertThat(state.nowPlaying()).isNull();
        assertThat(state.upcoming()).isEmpty();
        assertThat(state.playlistNext()).isEmpty();
        assertThat(state.playlistIndex()).isZero();
        assertThat(state.playlistSize()).isZero();
    }
}
