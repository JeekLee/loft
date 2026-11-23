package com.jeeklee.loft.playback.domain.model;

import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.channel.ChannelKind;
import com.jeeklee.loft.playback.domain.model.channel.ListenerDelay;
import com.jeeklee.loft.playback.domain.model.channel.NowPlaying;
import com.jeeklee.loft.playback.domain.model.channel.QueueItem;
import com.jeeklee.loft.playback.domain.model.channel.Timeline;
import com.jeeklee.loft.playback.domain.model.channel.Transition;

import static com.jeeklee.loft.playback.domain.PlaybackAssertions.assertFails;
import static com.jeeklee.loft.playback.domain.model.Items.song;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** The timeline maths on explicit server times (M5 plan P4, ruling R5/R6). */
class TimelineTest {

    private static final ChannelId STUDIO = ChannelId.studio("public-1");
    private static final ListenerDelay D500 = new ListenerDelay(500);
    private static final ListenerDelay D1000 = new ListenerDelay(1_000);
    private static final long T0 = 1_000_000L;

    private final QueueItem a = song(STUDIO, 1, 10_000);
    private final QueueItem b = song(STUDIO, 2, 20_000);
    private final QueueItem c = song(STUDIO, 3, 30_000);

    @Test
    void anOccupiedIdleChannelStartsAnAddedItemOneAndAHalfSecondsAhead() {
        Transition t = Timeline.idle(ChannelKind.QUEUE, true).onItemAdded(T0, List.of(a), D500);

        assertThat(t.changed()).isTrue();
        assertThat(t.finished()).isEmpty();
        assertThat(t.timeline().nowPlaying()).isEqualTo(new NowPlaying(a.id(), T0 + 1_500, 10_000, 500));
    }

    @Test
    void anEmptyChannelDoesNotStartAnAddedItem() {
        Transition t = Timeline.idle(ChannelKind.QUEUE, false).onItemAdded(T0, List.of(a), D500);

        assertThat(t.changed()).isFalse();
        assertThat(t.timeline().playing()).isFalse();
    }

    @Test
    void addingWhilePlayingChangesNothing() {
        Timeline playing = started(List.of(a), D500);

        Transition t = playing.onItemAdded(T0 + 5, List.of(a, b), D500);

        assertThat(t.changed()).isFalse();
        assertThat(t.timeline()).isEqualTo(playing);
    }

    @Test
    void theNextItemStartsExactlyAtTheEndPlusTheLead() {
        Timeline playing = started(List.of(a, b), D500);
        long end = T0 + 1_500 + 10_000;

        assertThat(playing.onDue(end - 1, List.of(a, b), D500).changed()).isFalse();
        Transition t = playing.onDue(end, List.of(a, b), D500);

        assertThat(t.finished()).contains(a.id());
        assertThat(t.timeline().nowPlaying()).isEqualTo(new NowPlaying(b.id(), end + 1_500, 20_000, 500));
    }

    @Test
    void aLateTimerStillStartsFromNowNotFromTheEnd() {
        Timeline playing = started(List.of(a, b), D500);
        long end = T0 + 1_500 + 10_000;

        Transition t = playing.onDue(end + 300, List.of(a, b), D500);

        assertThat(t.timeline().nowPlaying().startedAtMs()).isEqualTo(end + 300 + 1_500);
    }

    @Test
    void theLastItemEndingLeavesTheQueueIdle() {
        Timeline playing = started(List.of(a), D500);

        Transition t = playing.onDue(T0 + 11_500, List.of(a), D500);

        assertThat(t.finished()).contains(a.id());
        assertThat(t.changed()).isTrue();
        assertThat(t.timeline().playing()).isFalse();
    }

    @Test
    void aLongerDelayAppliesFromTheNextItemOnly() {
        Timeline playing = started(List.of(a, b), D500);

        // The setting went to 1000 while a plays: a keeps 500, b starts with 1000.
        assertThat(playing.nowPlaying().delayMs()).isEqualTo(500);
        Transition t = playing.onDue(T0 + 11_500, List.of(a, b), D1000);

        assertThat(t.timeline().nowPlaying().delayMs()).isEqualTo(1_000);
        assertThat(t.timeline().nowPlaying().startedAtMs()).isEqualTo(T0 + 11_500 + 1_500);
    }

    @Test
    void aShorterDelayNeverLetsTheNextItemOverlapThePreviousOnTheListenersSide() {
        Timeline playing = started(List.of(a, b), D1000);
        long prevEnd = T0 + 11_500;

        Transition t = playing.onDue(prevEnd, List.of(a, b), D500);

        NowPlaying next = t.timeline().nowPlaying();
        assertThat(next.delayMs()).isEqualTo(500);
        assertThat(next.startedAtMs()).isGreaterThanOrEqualTo(prevEnd + 500);
        // Listeners hear a until prevEnd + 1000 and b from startedAt + 500.
        assertThat(next.startedAtMs() + next.delayMs()).isGreaterThanOrEqualTo(prevEnd + 1_000);
    }

    @Test
    void theBoundaryTermBindsWhenTheDelayDropsByMoreThanTheLead() {
        // Not reachable with D in 400-1500 (the drop is at most 1100 < 1500), so build the state directly.
        Timeline stopped = new Timeline(ChannelKind.QUEUE, true, null, null, T0, 1_500 + 2_000);

        Transition t = stopped.onItemAdded(T0, List.of(a), new ListenerDelay(1_500));

        assertThat(t.timeline().nowPlaying().startedAtMs()).isEqualTo(T0 + 2_000);
    }

    @Test
    void anEmptiedChannelStopsAndTheCutItemCountsAsPlayed() {
        Timeline playing = started(List.of(a, b), D500);

        Transition emptied = playing.onOccupancy(false, T0 + 4_000, List.of(a, b), D500);

        assertThat(emptied.finished()).contains(a.id());
        assertThat(emptied.changed()).isTrue();
        assertThat(emptied.timeline().playing()).isFalse();
        assertThat(emptied.timeline().occupied()).isFalse();

        // The queue dropped a; the next entrant starts b from 0.
        Transition filled = emptied.timeline().onOccupancy(true, T0 + 60_000, List.of(b), D500);

        assertThat(filled.finished()).isEmpty();
        assertThat(filled.timeline().nowPlaying()).isEqualTo(new NowPlaying(b.id(), T0 + 61_500, 20_000, 500));
    }

    @Test
    void anEmptyIdleChannelFillingWithNothingQueuedStaysIdle() {
        Transition filled = Timeline.idle(ChannelKind.QUEUE, false).onOccupancy(true, T0, List.of(), D500);

        assertThat(filled.changed()).isTrue();
        assertThat(filled.timeline().occupied()).isTrue();
        assertThat(filled.timeline().playing()).isFalse();
    }

    @Test
    void sameOccupancyAgainChangesNothing() {
        Timeline playing = started(List.of(a), D500);

        assertThat(playing.onOccupancy(true, T0 + 10, List.of(a), D500).changed())
                .isFalse();
    }

    @Test
    void removingThePlayingItemIsASkip() {
        Timeline playing = started(List.of(a, b), D500);

        Transition t = playing.onItemRemoved(a.id(), T0 + 3_000, List.of(b), D500);

        assertThat(t.finished()).contains(a.id());
        assertThat(t.timeline().nowPlaying()).isEqualTo(new NowPlaying(b.id(), T0 + 4_500, 20_000, 500));
    }

    @Test
    void removingAWaitingItemDoesNotTouchTheTimeline() {
        Timeline playing = started(List.of(a, b), D500);

        Transition t = playing.onItemRemoved(b.id(), T0 + 3_000, List.of(a), D500);

        assertThat(t.changed()).isFalse();
        assertThat(t.timeline()).isEqualTo(playing);
    }

    @Test
    void skipStartsTheNextItem() {
        Timeline playing = started(List.of(a, b, c), D500);

        Transition t = playing.onSkip(a.id(), T0 + 2_000, List.of(a, b, c), D500);

        assertThat(t.finished()).contains(a.id());
        assertThat(t.timeline().nowPlaying().itemId()).isEqualTo(b.id());
        assertThat(t.timeline().nowPlaying().startedAtMs()).isEqualTo(T0 + 3_500);
    }

    @Test
    void anEndAndASkipInTheSameInstantMoveOnOnceAndTheStaleSkipIsPly007() {
        Timeline playing = started(List.of(a, b, c), D500);
        long end = T0 + 11_500;

        Transition ended = playing.onDue(end, List.of(a, b, c), D500);
        // The skip was aimed at a, which already ended: refused, b keeps playing.
        assertFails(PlaybackErrorCode.ITEM_NOT_FOUND, () -> ended.timeline().onSkip(a.id(), end, List.of(b, c), D500));

        assertThat(ended.timeline().nowPlaying().itemId()).isEqualTo(b.id());
    }

    @Test
    void twoSkipsOfTheSameItemMoveOnOnce() {
        Timeline playing = started(List.of(a, b, c), D500);

        Transition first = playing.onSkip(a.id(), T0 + 2_000, List.of(a, b, c), D500);

        assertFails(
                PlaybackErrorCode.ITEM_NOT_FOUND,
                () -> first.timeline().onSkip(a.id(), T0 + 2_000, List.of(b, c), D500));
    }

    @Test
    void aSkipWhileIdleIsPly007() {
        assertFails(
                PlaybackErrorCode.ITEM_NOT_FOUND,
                () -> Timeline.idle(ChannelKind.QUEUE, true).onSkip(a.id(), T0, List.of(a), D500));
    }

    @Test
    void aTimerFiringAfterASkipDoesNothing() {
        Timeline playing = started(List.of(a, b), D500);
        Transition skipped = playing.onSkip(a.id(), T0 + 2_000, List.of(a, b), D500);

        // a's old end: b started at T0+3500 and lasts 20 s, so nothing is due.
        Transition stale = skipped.timeline().onDue(T0 + 11_500, List.of(b), D500);

        assertThat(stale.changed()).isFalse();
    }

    @Nested
    class Playlist {

        private final ChannelId hall = ChannelId.HALL;
        private final QueueItem p1 = song(hall, 1, 10_000);
        private final QueueItem p2 = song(hall, 2, 10_000);
        private final QueueItem p3 = song(hall, 3, 10_000);

        @Test
        void wrapsToTheFirstItemAfterTheLast() {
            List<QueueItem> items = List.of(p1, p2, p3);
            Timeline t = Timeline.idle(ChannelKind.PLAYLIST, true)
                    .onItemAdded(T0, items, D500)
                    .timeline();
            assertThat(t.playingId()).isEqualTo(p1.id());

            t = t.onDue(t.nowPlaying().endsAtMs(), items, D500).timeline();
            assertThat(t.playingId()).isEqualTo(p2.id());
            t = t.onDue(t.nowPlaying().endsAtMs(), items, D500).timeline();
            assertThat(t.playingId()).isEqualTo(p3.id());
            Transition wrapped = t.onDue(t.nowPlaying().endsAtMs(), items, D500);

            assertThat(wrapped.timeline().playingId()).isEqualTo(p1.id());
            assertThat(wrapped.finished()).contains(p3.id());
        }

        @Test
        void aSingleItemPlaylistRepeatsIt() {
            Timeline t = Timeline.idle(ChannelKind.PLAYLIST, true)
                    .onItemAdded(T0, List.of(p1), D500)
                    .timeline();

            Transition again = t.onDue(t.nowPlaying().endsAtMs(), List.of(p1), D500);

            assertThat(again.timeline().playingId()).isEqualTo(p1.id());
            assertThat(again.timeline().nowPlaying().startedAtMs())
                    .isEqualTo(t.nowPlaying().endsAtMs() + 1_500);
        }

        @Test
        void removingThePlayingItemPlaysTheOneAfterIt() {
            Timeline t = Timeline.idle(ChannelKind.PLAYLIST, true)
                    .onItemAdded(T0, List.of(p1, p2, p3), D500)
                    .timeline();
            t = t.onDue(t.nowPlaying().endsAtMs(), List.of(p1, p2, p3), D500).timeline();
            assertThat(t.playingId()).isEqualTo(p2.id());

            Transition removed = t.onItemRemoved(p2.id(), T0 + 20_000, List.of(p1, p3), D500);

            assertThat(removed.timeline().playingId()).isEqualTo(p3.id());
        }

        @Test
        void removingTheLastPlayedItemWhileIdleKeepsTheCursorsPlace() {
            Timeline t = Timeline.idle(ChannelKind.PLAYLIST, true)
                    .onItemAdded(T0, List.of(p1, p2, p3), D500)
                    .timeline();
            // p1 playing; the hall empties (p1 counts as played), then p1 is deleted.
            t = t.onOccupancy(false, T0 + 3_000, List.of(p1, p2, p3), D500).timeline();
            t = t.onItemRemoved(p1.id(), T0 + 4_000, List.of(p2, p3), D500).timeline();

            Transition filled = t.onOccupancy(true, T0 + 5_000, List.of(p2, p3), D500);

            assertThat(filled.timeline().playingId()).isEqualTo(p2.id());
        }

        @Test
        void removingTheLastItemWhilePlayingItWrapsToTheFirst() {
            Timeline t = Timeline.idle(ChannelKind.PLAYLIST, true)
                    .onItemAdded(T0, List.of(p1, p2, p3), D500)
                    .timeline();
            t = t.onSkip(p1.id(), T0 + 100, List.of(p1, p2, p3), D500).timeline();
            t = t.onSkip(p2.id(), T0 + 200, List.of(p1, p2, p3), D500).timeline();
            assertThat(t.playingId()).isEqualTo(p3.id());

            Transition removed = t.onItemRemoved(p3.id(), T0 + 300, List.of(p1, p2), D500);

            assertThat(removed.timeline().playingId()).isEqualTo(p1.id());
        }

        @Test
        void theCursorFollowsRenumberedPositionsSoRemovingAMovedPlayingItemWrapsCorrectly() {
            QueueItem p4 = song(hall, 4, 10_000);
            List<QueueItem> items = List.of(p1, p2, p3, p4);
            Timeline t = Timeline.idle(ChannelKind.PLAYLIST, true)
                    .onItemAdded(T0, items, D500)
                    .timeline();
            t = t.onSkip(p1.id(), T0 + 100, items, D500).timeline();
            assertThat(t.playingId()).isEqualTo(p2.id());

            // The admin moves the playing p2 to the end: positions are renumbered A1 C2 D3 B4.
            List<QueueItem> moved = List.of(p1, p3.withPosition(2), p4.withPosition(3), p2.withPosition(4));
            t = t.followCursor(moved);
            assertThat(t.cursor()).isEqualTo(new Timeline.Cursor(p2.id(), 4));

            // Removing it now plays what follows it in the new order: nothing, so wrap to the first.
            Transition removed = t.onItemRemoved(p2.id(), T0 + 200, moved.subList(0, 3), D500);

            assertThat(removed.timeline().playingId()).isEqualTo(p1.id());
        }

        @Test
        void followCursorWithoutTheCursorsItemChangesNothing() {
            Timeline t = Timeline.idle(ChannelKind.PLAYLIST, true)
                    .onItemAdded(T0, List.of(p1, p2), D500)
                    .timeline();

            assertThat(t.followCursor(List.of(p2))).isEqualTo(t);
            assertThat(Timeline.idle(ChannelKind.PLAYLIST, true)
                            .followCursor(List.of(p1))
                            .cursor())
                    .isNull();
        }

        @Test
        void theHallEmptyingAndFillingResumesAfterTheCutItem() {
            List<QueueItem> items = List.of(p1, p2, p3);
            Timeline t = Timeline.idle(ChannelKind.PLAYLIST, true)
                    .onItemAdded(T0, items, D500)
                    .timeline();

            Transition emptied = t.onOccupancy(false, T0 + 3_000, items, D500);
            assertThat(emptied.finished()).contains(p1.id());
            Transition filled = emptied.timeline().onOccupancy(true, T0 + 9_000, items, D500);

            assertThat(filled.timeline().playingId()).isEqualTo(p2.id());
        }
    }

    private Timeline started(List<QueueItem> items, ListenerDelay delay) {
        Transition t = Timeline.idle(ChannelKind.QUEUE, true).onItemAdded(T0, items, delay);
        assertThat(t.timeline().nowPlaying().startedAtMs()).isEqualTo(T0 + 1_500);
        assertThat(t.finished()).isEqualTo(Optional.empty());
        return t.timeline();
    }
}
