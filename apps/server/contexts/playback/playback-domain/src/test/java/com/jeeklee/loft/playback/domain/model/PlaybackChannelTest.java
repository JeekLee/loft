package com.jeeklee.loft.playback.domain.model;

import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.channel.ItemId;
import com.jeeklee.loft.playback.domain.model.channel.ListenerDelay;
import com.jeeklee.loft.playback.domain.model.channel.PlaybackChannel;
import com.jeeklee.loft.playback.domain.model.channel.QueueItem;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import com.jeeklee.loft.playback.domain.model.common.UploadId;

import static com.jeeklee.loft.playback.domain.PlaybackAssertions.assertFails;
import static com.jeeklee.loft.playback.domain.model.Items.ALICE;
import static com.jeeklee.loft.playback.domain.model.Items.BOB;
import static com.jeeklee.loft.playback.domain.model.Items.song;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PlaybackChannelTest {

    private static final ChannelId STUDIO = ChannelId.studio("public-1");

    @Test
    void addAppendsAfterTheLastPosition() {
        PlaybackChannel channel =
                PlaybackChannel.empty(STUDIO).add(song(STUDIO, 0, 5_000), null).add(song(STUDIO, 0, 5_000), null);

        assertThat(channel.items()).extracting(QueueItem::position).containsExactly(1L, 2L);
        assertThat(channel.nextPosition()).isEqualTo(3);
    }

    @Test
    void aQueueTakesFiftyWaitingItemsAndThePlayingOneIsNotCounted() {
        PlaybackChannel channel = PlaybackChannel.empty(STUDIO);
        MemberId[] adders = new MemberId[11];
        for (int i = 0; i < adders.length; i++) {
            adders[i] = MemberId.of(UUID.randomUUID());
        }
        for (int i = 0; i < 50; i++) {
            channel = channel.add(song(STUDIO, 0, 5_000, adders[i / 5]), null);
        }
        PlaybackChannel full = channel;
        assertFails(PlaybackErrorCode.QUEUE_FULL, () -> full.add(song(STUDIO, 0, 5_000, adders[10]), null));

        // While the first item plays, 49 wait: one more fits.
        ItemId playing = full.items().get(0).id();
        PlaybackChannel more = full.add(song(STUDIO, 0, 5_000, adders[10]), playing);
        assertThat(more.items()).hasSize(51);
        assertFails(PlaybackErrorCode.QUEUE_FULL, () -> more.add(song(STUDIO, 0, 5_000, adders[10]), playing));
    }

    @Test
    void oneAdderHasAtMostFiveWaitingItemsAndThePlayingOneIsNotCounted() {
        PlaybackChannel channel = PlaybackChannel.empty(STUDIO);
        for (int i = 0; i < 5; i++) {
            channel = channel.add(song(STUDIO, 0, 5_000, ALICE), null);
        }
        PlaybackChannel five = channel;

        assertFails(PlaybackErrorCode.QUEUE_FULL, () -> five.add(song(STUDIO, 0, 5_000, ALICE), null));
        assertThat(five.add(song(STUDIO, 0, 5_000, BOB), null).items()).hasSize(6);
        assertThat(five.add(song(STUDIO, 0, 5_000, ALICE), five.items().get(0).id())
                        .items())
                .hasSize(6);
    }

    @Test
    void theHallPlaylistHasNoPerAdderLimitButFiftyItems() {
        PlaybackChannel hall = PlaybackChannel.empty(ChannelId.HALL);
        for (int i = 0; i < 50; i++) {
            hall = hall.add(song(ChannelId.HALL, 0, 5_000, ALICE), null);
        }
        PlaybackChannel full = hall;

        assertFails(PlaybackErrorCode.QUEUE_FULL, () -> full.add(song(ChannelId.HALL, 0, 5_000, BOB), null));
        // The hall's playing item is part of the playlist and counts.
        assertFails(
                PlaybackErrorCode.QUEUE_FULL,
                () -> full.add(
                        song(ChannelId.HALL, 0, 5_000, BOB), full.items().get(0).id()));
    }

    @Test
    void moveReordersTheWaitingItemsAndKeepsThePlayingOneFirst() {
        PlaybackChannel channel = channelOf(4);
        List<QueueItem> before = channel.items();
        ItemId playing = before.get(0).id();

        PlaybackChannel moved = channel.move(before.get(3).id(), 0, playing);

        assertThat(moved.items())
                .extracting(QueueItem::id)
                .containsExactly(
                        playing,
                        before.get(3).id(),
                        before.get(1).id(),
                        before.get(2).id());
        assertThat(moved.items()).extracting(QueueItem::position).containsExactly(1L, 2L, 3L, 4L);
        assertThat(moved.upcoming(playing))
                .extracting(QueueItem::id)
                .containsExactly(
                        before.get(3).id(), before.get(1).id(), before.get(2).id());
    }

    @Test
    void moveClampsTheIndex() {
        PlaybackChannel channel = channelOf(3);
        List<QueueItem> before = channel.items();

        assertThat(channel.move(before.get(0).id(), 99, null).items())
                .extracting(QueueItem::id)
                .containsExactly(
                        before.get(1).id(), before.get(2).id(), before.get(0).id());
        assertThat(channel.move(before.get(2).id(), -3, null).items())
                .extracting(QueueItem::id)
                .containsExactly(
                        before.get(2).id(), before.get(0).id(), before.get(1).id());
    }

    @Test
    void thePlayingItemOfAQueueCannotMoveAndUnknownItemsArePly007() {
        PlaybackChannel channel = channelOf(3);
        ItemId playing = channel.items().get(0).id();

        assertFails(PlaybackErrorCode.ITEM_NOT_FOUND, () -> channel.move(playing, 2, playing));
        assertFails(PlaybackErrorCode.ITEM_NOT_FOUND, () -> channel.move(ItemId.of(UUID.randomUUID()), 0, null));
        assertFails(PlaybackErrorCode.ITEM_NOT_FOUND, () -> channel.remove(ItemId.of(UUID.randomUUID())));
    }

    @Test
    void thePlaylistMovesAnyItemInTheWholeList() {
        PlaybackChannel hall = PlaybackChannel.empty(ChannelId.HALL);
        for (int i = 0; i < 3; i++) {
            hall = hall.add(song(ChannelId.HALL, 0, 5_000), null);
        }
        List<QueueItem> before = hall.items();

        PlaybackChannel moved = hall.move(before.get(0).id(), 2, before.get(0).id());

        assertThat(moved.items())
                .extracting(QueueItem::id)
                .containsExactly(
                        before.get(1).id(), before.get(2).id(), before.get(0).id());
    }

    @Test
    void removeUploadDropsEveryItemOfThatUpload() {
        UploadId upload = UploadId.of(UUID.randomUUID());
        PlaybackChannel channel = PlaybackChannel.empty(STUDIO)
                .add(Items.upload(STUDIO, 0, upload), null)
                .add(song(STUDIO, 0, 5_000), null)
                .add(Items.upload(STUDIO, 0, upload), null);

        assertThat(channel.itemsOfUpload(upload)).hasSize(2);
        assertThat(channel.removeUpload(upload).items()).hasSize(1);
    }

    @Test
    void itemsOfAnotherChannelOrSharedPositionsAreRefused() {
        QueueItem a = song(STUDIO, 1, 5_000);
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> new PlaybackChannel(ChannelId.HALL, ListenerDelay.DEFAULT, List.of(a)))
                .isInstanceOf(IllegalArgumentException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> new PlaybackChannel(STUDIO, ListenerDelay.DEFAULT, List.of(a, song(STUDIO, 1, 5_000))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static PlaybackChannel channelOf(int n) {
        PlaybackChannel channel = PlaybackChannel.empty(STUDIO);
        for (int i = 0; i < n; i++) {
            channel = channel.add(song(STUDIO, 0, 5_000, MemberId.of(UUID.randomUUID())), null);
        }
        return channel;
    }
}
