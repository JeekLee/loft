package com.jeeklee.loft.playback.application.service;

import static com.jeeklee.loft.playback.application.service.PlaybackAssertions.assertFails;
import static com.jeeklee.loft.playback.application.service.PlaybackFixture.ADMIN;
import static com.jeeklee.loft.playback.application.service.PlaybackFixture.ALICE;
import static com.jeeklee.loft.playback.application.service.PlaybackFixture.BOB;
import static com.jeeklee.loft.playback.application.service.PlaybackFixture.PUBLIC_1;
import static com.jeeklee.loft.playback.application.service.PlaybackFixture.PUBLIC_2;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.playback.application.dto.Actor;
import com.jeeklee.loft.playback.application.dto.ItemView;
import com.jeeklee.loft.playback.application.dto.NowPlayingView;
import com.jeeklee.loft.playback.application.dto.PlaybackStateView;
import com.jeeklee.loft.playback.application.enums.StudioSign;
import com.jeeklee.loft.playback.application.support.MutableClock;
import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.channel.QueueItem;
import com.jeeklee.loft.playback.domain.model.common.UploadId;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The timeline maths end to end through the engine, on a virtual clock and scheduler (M5 plan P4 "타임라인 수학",
 * Review Focus 2): every transition is published once with a strictly greater version, and the server moves on
 * exactly at the item's end.
 */
class PlaybackTimelineTest {

    private PlaybackFixture f;

    @BeforeEach
    void setUp() {
        f = new PlaybackFixture();
    }

    @Test
    void closingAStudioPublishesOffThroughTheSameSignFeed() {
        java.util.List<StudioSign> signs = new java.util.ArrayList<>();
        f = new PlaybackFixture(f.clock, f.channels, state -> signs.add(StudioSign.from(state)));
        enter(ALICE, PUBLIC_1);
        f.add(ALICE, PUBLIC_1, 60_000);
        assertThat(signs).endsWith(StudioSign.LISTEN);
        f.engine.close(PUBLIC_1);
        assertThat(signs).endsWith(StudioSign.OFF);
    }

    @Test
    void anOccupiedEmptyChannelStartsTheAddedItemOneAndAHalfSecondsAhead() {
        enter(ALICE, PUBLIC_1);
        long addedAt = f.now();

        ItemView item = f.add(ALICE, PUBLIC_1, 60_000);

        PlaybackStateView state = f.publisher.last(PUBLIC_1);
        assertThat(state.nowPlaying().item()).isEqualTo(item);
        assertThat(state.nowPlaying().startedAtServerMs()).isEqualTo(addedAt + 1_500);
        assertThat(state.nowPlaying().delayMs()).isEqualTo(500);
        assertThat(state.upcoming()).isEmpty();
        assertThat(f.state(PUBLIC_1)).isEqualTo(state);
    }

    @Test
    void theNextItemStartsExactlyWhenThePlayingOneEnds() {
        enter(ALICE, PUBLIC_1);
        ItemView first = f.add(ALICE, PUBLIC_1, 60_000);
        ItemView second = f.add(ALICE, PUBLIC_1, 30_000);
        long end = f.state(PUBLIC_1).nowPlaying().startedAtServerMs() + 60_000;

        f.scheduler.advanceTo(Instant.ofEpochMilli(end - 1));
        assertThat(f.playing(PUBLIC_1)).isEqualTo(first.id());

        f.scheduler.advanceTo(Instant.ofEpochMilli(end));

        PlaybackStateView state = f.state(PUBLIC_1);
        assertThat(state.nowPlaying().item().id()).isEqualTo(second.id());
        assertThat(state.nowPlaying().startedAtServerMs()).isEqualTo(end + 1_500);
        // A queue drops what it played.
        assertThat(f.channels.stored(PUBLIC_1).items())
                .extracting(QueueItem::id)
                .containsExactly(second.id());
    }

    @Test
    void theLastItemEndingLeavesAnEmptyIdleQueue() {
        enter(ALICE, PUBLIC_1);
        f.add(ALICE, PUBLIC_1, 10_000);

        f.scheduler.advance(Duration.ofMillis(11_500));

        PlaybackStateView state = f.state(PUBLIC_1);
        assertThat(state.nowPlaying()).isNull();
        assertThat(state.upcoming()).isEmpty();
        assertThat(f.channels.stored(PUBLIC_1).items()).isEmpty();
        assertThat(f.scheduler.pending()).isZero();
    }

    @Test
    void aLongerDelayAppliesFromTheNextItemOnly() {
        enter(ALICE, PUBLIC_1);
        f.add(ALICE, PUBLIC_1, 10_000);
        ItemView second = f.add(ALICE, PUBLIC_1, 10_000);

        f.queue.setDelay(ADMIN, PUBLIC_1, 1_000);

        PlaybackStateView changed = f.publisher.last(PUBLIC_1);
        assertThat(changed.listenerDelayMs()).isEqualTo(1_000);
        assertThat(changed.nowPlaying().delayMs()).isEqualTo(500);

        f.scheduler.advance(Duration.ofMillis(11_500));

        NowPlayingView next = f.state(PUBLIC_1).nowPlaying();
        assertThat(next.item().id()).isEqualTo(second.id());
        assertThat(next.delayMs()).isEqualTo(1_000);
    }

    @Test
    void aShorterDelayStartsTheNextItemNoEarlierThanThePreviousEndPlusTheDifference() {
        f.queue.setDelay(ADMIN, PUBLIC_1, 1_000);
        enter(ALICE, PUBLIC_1);
        f.add(ALICE, PUBLIC_1, 10_000);
        f.add(ALICE, PUBLIC_1, 10_000);
        NowPlayingView first = f.state(PUBLIC_1).nowPlaying();
        assertThat(first.delayMs()).isEqualTo(1_000);
        f.queue.setDelay(ADMIN, PUBLIC_1, 500);
        long prevEnd = first.startedAtServerMs() + 10_000;

        f.scheduler.advanceTo(Instant.ofEpochMilli(prevEnd));

        NowPlayingView next = f.state(PUBLIC_1).nowPlaying();
        assertThat(next.delayMs()).isEqualTo(500);
        assertThat(next.startedAtServerMs()).isGreaterThanOrEqualTo(prevEnd + 500);
        // Listeners: the first item is heard until prevEnd + 1000, the next from startedAt + 500.
        assertThat(next.startedAtServerMs() + next.delayMs()).isGreaterThanOrEqualTo(prevEnd + first.delayMs());
    }

    @Test
    void anEmptiedChannelStopsCountsTheItemAsPlayedAndTheNextEntrantStartsTheNextItem() {
        enter(ALICE, PUBLIC_1);
        ItemView first = f.add(ALICE, PUBLIC_1, 60_000);
        ItemView second = f.add(ALICE, PUBLIC_1, 60_000);
        f.scheduler.advance(Duration.ofSeconds(20));

        leave(ALICE, PUBLIC_1);

        PlaybackStateView emptied = f.publisher.last(PUBLIC_1);
        assertThat(emptied.nowPlaying()).isNull();
        assertThat(emptied.upcoming()).extracting(ItemView::id).containsExactly(second.id());
        assertThat(f.channels.stored(PUBLIC_1).items())
                .extracting(QueueItem::id)
                .doesNotContain(first.id());
        assertThat(f.scheduler.pending()).isZero();

        f.scheduler.advance(Duration.ofMinutes(5));
        enter(BOB, PUBLIC_1);

        NowPlayingView now = f.state(PUBLIC_1).nowPlaying();
        assertThat(now.item().id()).isEqualTo(second.id());
        assertThat(now.startedAtServerMs()).isEqualTo(f.now() + 1_500);
    }

    @Test
    void anItemAddedAndLeftAloneCountsAsPlayedWhenItsAdderLeaves() {
        enter(ALICE, PUBLIC_1);
        f.add(ALICE, PUBLIC_1, 60_000);

        leave(ALICE, PUBLIC_1);

        assertThat(f.state(PUBLIC_1).nowPlaying()).isNull();
        assertThat(f.state(PUBLIC_1).upcoming()).isEmpty();
        assertThat(f.channels.stored(PUBLIC_1).items()).isEmpty();
    }

    @Test
    void removingThePlayingItemIsASkip() {
        enter(ALICE, PUBLIC_1);
        ItemView first = f.add(ALICE, PUBLIC_1, 60_000);
        ItemView second = f.add(ALICE, PUBLIC_1, 60_000);
        f.scheduler.advance(Duration.ofSeconds(5));

        f.queue.remove(ALICE, PUBLIC_1, first.id());

        NowPlayingView now = f.state(PUBLIC_1).nowPlaying();
        assertThat(now.item().id()).isEqualTo(second.id());
        assertThat(now.startedAtServerMs()).isEqualTo(f.now() + 1_500);
    }

    @Test
    void anEndAndASkipAtTheSameInstantMoveOnOnce_skipFirst() {
        enter(ALICE, PUBLIC_1);
        ItemView first = f.add(ALICE, PUBLIC_1, 10_000);
        ItemView second = f.add(ALICE, PUBLIC_1, 10_000);
        f.add(ALICE, PUBLIC_1, 10_000);
        long end = f.state(PUBLIC_1).nowPlaying().startedAtServerMs() + 10_000;
        f.clock.set(Instant.ofEpochMilli(end)); // the timer has not run yet

        f.queue.skip(ALICE, PUBLIC_1, first.id());
        f.scheduler.advanceTo(Instant.ofEpochMilli(end)); // the old timer fires now: nothing is due

        assertThat(f.playing(PUBLIC_1)).isEqualTo(second.id());
        assertThat(f.state(PUBLIC_1).nowPlaying().startedAtServerMs()).isEqualTo(end + 1_500);
    }

    @Test
    void anEndAndASkipAtTheSameInstantMoveOnOnce_endFirstThenTheStaleSkipIsPly007() {
        enter(ALICE, PUBLIC_1);
        ItemView first = f.add(ALICE, PUBLIC_1, 10_000);
        ItemView second = f.add(ALICE, PUBLIC_1, 10_000);
        f.add(ALICE, PUBLIC_1, 10_000);
        long end = f.state(PUBLIC_1).nowPlaying().startedAtServerMs() + 10_000;
        f.scheduler.advanceTo(Instant.ofEpochMilli(end));
        int published = f.publisher.of(PUBLIC_1).size();

        assertFails(PlaybackErrorCode.ITEM_NOT_FOUND, () -> f.queue.skip(ALICE, PUBLIC_1, first.id()));

        assertThat(f.playing(PUBLIC_1)).isEqualTo(second.id());
        assertThat(f.publisher.of(PUBLIC_1)).hasSize(published);
    }

    @Test
    void skippingAnItemThatIsWaitingButNotPlayingIsPly007() {
        enter(ALICE, PUBLIC_1);
        f.add(ALICE, PUBLIC_1, 10_000);
        ItemView waiting = f.add(ALICE, PUBLIC_1, 10_000);

        assertFails(PlaybackErrorCode.ITEM_NOT_FOUND, () -> f.queue.skip(ALICE, PUBLIC_1, waiting.id()));
    }

    @Test
    void theHallPlaylistLoopsAndCorrectsItsCursorWhenItemsAreRemoved() {
        UploadId u1 = f.upload(ADMIN, 10_000);
        UploadId u2 = f.upload(ADMIN, 10_000);
        UploadId u3 = f.upload(ADMIN, 10_000);
        ItemView p1 = f.hall.add(ADMIN, u1);
        ItemView p2 = f.hall.add(ADMIN, u2);
        ItemView p3 = f.hall.add(ADMIN, u3);
        enterHall();
        assertThat(f.playing(ChannelId.HALL)).isEqualTo(p1.id());

        f.scheduler.advance(Duration.ofMillis(11_500));
        assertThat(f.playing(ChannelId.HALL)).isEqualTo(p2.id());
        f.scheduler.advance(Duration.ofMillis(11_500));
        assertThat(f.playing(ChannelId.HALL)).isEqualTo(p3.id());
        f.scheduler.advance(Duration.ofMillis(11_500));
        assertThat(f.playing(ChannelId.HALL)).isEqualTo(p1.id());
        // The playlist keeps every item and lists all of them.
        assertThat(f.state(ChannelId.HALL).upcoming())
                .extracting(ItemView::id)
                .containsExactly(p1.id(), p2.id(), p3.id());

        // Removing the playing item plays the one after it; removing one ahead keeps the order.
        f.hall.remove(ADMIN, p1.id());
        assertThat(f.playing(ChannelId.HALL)).isEqualTo(p2.id());
        f.hall.remove(ADMIN, p3.id());
        f.scheduler.advance(Duration.ofMillis(11_500));
        assertThat(f.playing(ChannelId.HALL)).isEqualTo(p2.id());
    }

    @Test
    void versionsStrictlyIncreasePerChannelAndAcrossARestart() {
        enter(ALICE, PUBLIC_1);
        enter(BOB, PUBLIC_2);
        f.add(ALICE, PUBLIC_1, 10_000);
        f.add(BOB, PUBLIC_2, 10_000);
        f.add(ALICE, PUBLIC_1, 10_000);
        f.scheduler.advance(Duration.ofSeconds(30));
        leave(ALICE, PUBLIC_1);
        for (ChannelId channel : List.of(PUBLIC_1, PUBLIC_2)) {
            List<Long> versions = f.publisher.of(channel).stream()
                    .map(PlaybackStateView::version)
                    .toList();
            assertThat(versions).hasSizeGreaterThan(1).isSorted().doesNotHaveDuplicates();
        }
        long before = f.state(PUBLIC_1).version();

        // A restart a second later (a new engine on the same storage): versions continue above the old ones.
        MutableClock later = new MutableClock(f.clock.instant().plusSeconds(1));
        PlaybackFixture restarted = new PlaybackFixture(later, f.channels);

        assertThat(restarted.state(PUBLIC_1).version()).isGreaterThan(before);
    }

    @Test
    void theStateALateJoinerGetsIsTheOnePublishedToEveryone() {
        enter(ALICE, PUBLIC_1);
        f.add(ALICE, PUBLIC_1, 120_000);
        PlaybackStateView published = f.publisher.last(PUBLIC_1);

        f.scheduler.advance(Duration.ofSeconds(90));
        f.audience.enter(BOB.id(), PUBLIC_1);
        f.engine.occupancyChanged(PUBLIC_1, true); // already occupied: no change

        assertThat(f.state(PUBLIC_1)).isEqualTo(published);
        assertThat(f.publisher.of(PUBLIC_1).get(f.publisher.of(PUBLIC_1).size() - 1))
                .isEqualTo(published);
    }

    @Test
    void aRestartedServerRestoresTheQueueAndPlaysItWhenSomeoneIsInside() {
        enter(ALICE, PUBLIC_1);
        ItemView first = f.add(ALICE, PUBLIC_1, 60_000);
        ItemView second = f.add(ALICE, PUBLIC_1, 60_000);
        f.scheduler.advance(Duration.ofSeconds(10));

        PlaybackFixture restarted = new PlaybackFixture(new MutableClock(f.clock.instant()), f.channels);
        // Nobody inside yet: the queue is there, nothing plays.
        PlaybackStateView idle = restarted.state(PUBLIC_1);
        assertThat(idle.nowPlaying()).isNull();
        assertThat(idle.upcoming()).extracting(ItemView::id).containsExactly(first.id(), second.id());

        restarted.audience.enter(ALICE.id(), PUBLIC_1);
        restarted.engine.occupancyChanged(PUBLIC_1, true);

        // KI: the timeline is memory, so the item that played at the restart starts again from 0.
        NowPlayingView now = restarted.state(PUBLIC_1).nowPlaying();
        assertThat(now.item().id()).isEqualTo(first.id());
        assertThat(now.startedAtServerMs()).isEqualTo(restarted.now() + 1_500);
    }

    @Test
    void deployRestartWithRemovedCurrentItemStartsRemainingItemOrIdles() {
        enter(ALICE, PUBLIC_1);
        ItemView removed = f.add(ALICE, PUBLIC_1, 60_000);
        ItemView remaining = f.add(ALICE, PUBLIC_1, 60_000);
        assertThat(f.playing(PUBLIC_1)).isEqualTo(removed.id());
        // Migration runs while the old server is stopped; only the durable channel survives deploy.
        f.channels.save(f.channels.stored(PUBLIC_1).remove(removed.id()));
        PlaybackFixture restarted = new PlaybackFixture(new MutableClock(f.clock.instant()), f.channels);
        restarted.audience.enter(ALICE.id(), PUBLIC_1);
        assertThat(restarted.playing(PUBLIC_1)).isEqualTo(remaining.id());
        f.channels.save(f.channels.stored(PUBLIC_1).remove(remaining.id()));
        PlaybackFixture empty = new PlaybackFixture(new MutableClock(f.clock.instant()), f.channels);
        empty.audience.enter(ALICE.id(), PUBLIC_1);
        assertThat(empty.state(PUBLIC_1).nowPlaying()).isNull();
    }

    @Test
    void aFreshEngineWhoseAudienceIsAlreadyInsidePlaysOnTheFirstLook() {
        enter(ALICE, PUBLIC_1);
        ItemView first = f.add(ALICE, PUBLIC_1, 60_000);

        PlaybackFixture restarted = new PlaybackFixture(new MutableClock(f.clock.instant()), f.channels);
        restarted.audience.enter(ALICE.id(), PUBLIC_1);

        assertThat(restarted.playing(PUBLIC_1)).isEqualTo(first.id());
        assertThat(restarted.publisher.of(PUBLIC_1)).hasSize(1);
    }

    @Test
    void stateOfAnUntouchedChannelIsIdleAndEmpty() {
        PlaybackStateView state = f.state(PUBLIC_2);

        assertThat(state.nowPlaying()).isNull();
        assertThat(state.upcoming()).isEmpty();
        assertThat(state.listenerDelayMs()).isEqualTo(500);
        assertThat(state.version()).isGreaterThan(BOOT_VERSION_FLOOR);
    }

    private static final long BOOT_VERSION_FLOOR = PlaybackFixture.BOOT.toEpochMilli() * 1_000;

    private void enter(Actor actor, ChannelId channel) {
        f.audience.enter(actor.id(), channel);
        f.engine.occupancyChanged(channel, true);
    }

    private void leave(Actor actor, ChannelId channel) {
        f.audience.leave(actor.id(), channel);
        if (!f.audience.isOccupied(channel)) {
            f.engine.occupancyChanged(channel, false);
        }
    }

    private void enterHall() {
        f.audience.enter(BOB.id(), ChannelId.HALL);
        f.engine.occupancyChanged(ChannelId.HALL, true);
    }
}
