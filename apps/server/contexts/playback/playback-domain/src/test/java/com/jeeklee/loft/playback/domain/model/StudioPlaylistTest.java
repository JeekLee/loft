package com.jeeklee.loft.playback.domain.model;

import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.channel.ChannelKind;
import com.jeeklee.loft.playback.domain.model.channel.ItemSource;
import com.jeeklee.loft.playback.domain.model.channel.Lane;
import com.jeeklee.loft.playback.domain.model.channel.ListenerDelay;
import com.jeeklee.loft.playback.domain.model.channel.PlaybackChannel;
import com.jeeklee.loft.playback.domain.model.channel.QueueItem;
import com.jeeklee.loft.playback.domain.model.channel.Timeline;
import com.jeeklee.loft.playback.domain.model.common.UploadId;

import static com.jeeklee.loft.playback.domain.model.Items.song;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class StudioPlaylistTest {
    private static final ChannelId STUDIO = ChannelId.studio("public-1");
    private static final ListenerDelay DELAY = ListenerDelay.DEFAULT;
    private final QueueItem a = song(STUDIO, 1, 1000).withLane(Lane.PLAYLIST);
    private final QueueItem b = song(STUDIO, 2, 1000).withLane(Lane.PLAYLIST);
    private final QueueItem queue = song(STUDIO, 3, 1000);

    @Test
    void queueDoesNotInterruptAndPlaylistResumesAfterCursorAndLoops() {
        var items = List.of(a, b);
        Timeline first = Timeline.idle(ChannelKind.QUEUE, true, null)
                .onItemAdded(0, items, DELAY)
                .timeline();
        assertThat(first.playingId()).isEqualTo(a.id());
        assertThat(first.nowPlaying().fromPlaylist()).isTrue();
        items = List.of(a, b, queue);
        assertThat(first.onItemAdded(1, items, DELAY).timeline()).isEqualTo(first);
        Timeline queued =
                first.onDue(first.nowPlaying().endsAtMs(), items, DELAY).timeline();
        assertThat(queued.playingId()).isEqualTo(queue.id());
        assertThat(queued.playlistCursor()).isEqualTo(first.playlistCursor());
        Timeline resumed =
                queued.onDue(queued.nowPlaying().endsAtMs(), items, DELAY).timeline();
        assertThat(resumed.playingId()).isEqualTo(b.id());
        assertThat(resumed.onDue(resumed.nowPlaying().endsAtMs(), List.of(a, b), DELAY)
                        .timeline()
                        .playingId())
                .isEqualTo(a.id());
    }

    @Test
    void emptyRoomAndRestartResumeAfterLastStartedItem() {
        Timeline playing = Timeline.idle(ChannelKind.QUEUE, true, null)
                .onItemAdded(0, List.of(a, b), DELAY)
                .timeline();
        Timeline empty = playing.onOccupancy(false, 1, List.of(a, b), DELAY).timeline();
        assertThat(empty.playing()).isFalse();
        assertThat(empty.onOccupancy(true, 2, List.of(a, b), DELAY).timeline().playingId())
                .isEqualTo(b.id());
        Timeline restarted = Timeline.idle(ChannelKind.QUEUE, false, playing.playlistCursor());
        assertThat(restarted
                        .onOccupancy(true, 3, List.of(a, b), DELAY)
                        .timeline()
                        .playingId())
                .isEqualTo(b.id());
    }

    @Test
    void removingPlayingPlaylistAdvancesAndMovingItFollowsTheNewOrder() {
        QueueItem c = song(STUDIO, 3, 1000).withLane(Lane.PLAYLIST);
        var channel = new PlaybackChannel(STUDIO, DELAY, List.of(a, b, c));
        Timeline playing = Timeline.idle(ChannelKind.QUEUE, true, null)
                .onItemAdded(0, channel.items(), DELAY)
                .timeline();
        var moved = channel.move(a.id(), 1, a.id());
        Timeline followed = playing.followCursor(moved.items());
        assertThat(followed.nowPlaying()).isEqualTo(playing.nowPlaying());
        assertThat(followed.onDue(playing.nowPlaying().endsAtMs(), moved.items(), DELAY)
                        .timeline()
                        .playingId())
                .isEqualTo(c.id());
        assertThat(playing.onItemRemoved(a.id(), 1, channel.remove(a.id()).items(), DELAY)
                        .timeline()
                        .playingId())
                .isEqualTo(b.id());
    }

    @Test
    void playlistPreviewWrapsOnceExcludesPlayingAndIsEmptyForOneSong() {
        QueueItem c = song(STUDIO, 3, 1000).withLane(Lane.PLAYLIST);
        Timeline playing = Timeline.idle(ChannelKind.QUEUE, true, null)
                .onItemAdded(0, List.of(a, b, c), DELAY)
                .timeline();
        assertThat(playing.playlistNext(List.of(a, b, c))).containsExactly(b, c);
        assertThat(playing.playlistNext(List.of(a))).isEmpty();
    }

    @Test
    void capsArePerLaneAndPlaylistRejectsDuplicateSourcesAndPerform() {
        var channel = PlaybackChannel.empty(STUDIO);
        for (int i = 0; i < 50; i++) {
            QueueItem unique = Items.upload(STUDIO, i, UploadId.of(java.util.UUID.randomUUID()))
                    .withLane(Lane.PLAYLIST);
            channel = channel.add(unique, i == 0 ? null : channel.items().get(0).id());
        }
        var full = channel;
        com.jeeklee.loft.playback.domain.PlaybackAssertions.assertFails(
                com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode.QUEUE_FULL, () -> full.add(a, null));
        var withQueue = full.add(queue, null);
        assertThat(withQueue.upcoming(null)).containsExactly(withQueue.item(queue.id()));
        assertThat(withQueue.playlistItems()).hasSize(50);
        QueueItem duplicate = song(STUDIO, 4, 1000).withLane(Lane.PLAYLIST);
        var one = PlaybackChannel.empty(STUDIO).add(a, null);
        com.jeeklee.loft.playback.domain.PlaybackAssertions.assertFails(
                com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode.DUPLICATE_SOURCE,
                () -> one.add(duplicate, null));
        com.jeeklee.loft.playback.domain.PlaybackAssertions.assertFails(
                com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode.PLAYLIST_PERFORM,
                () -> new QueueItem(
                        queue.id(),
                        STUDIO,
                        0,
                        ItemSource.UPLOAD,
                        "upload",
                        "song",
                        queue.duration(),
                        null,
                        queue.addedBy(),
                        queue.addedByName(),
                        true,
                        queue.createdAt(),
                        null,
                        Lane.PLAYLIST));
    }

    @Test
    void hallMoveStillRenumbersPositionsAfterAnItemWasRemoved() {
        QueueItem first = song(ChannelId.HALL, 1, 1000);
        QueueItem last = song(ChannelId.HALL, 3, 1000);
        var hall = new PlaybackChannel(ChannelId.HALL, DELAY, List.of(first, last));
        assertThat(hall.move(last.id(), 0, first.id()).items())
                .extracting(QueueItem::position)
                .containsExactly(1L, 2L);
    }
}
