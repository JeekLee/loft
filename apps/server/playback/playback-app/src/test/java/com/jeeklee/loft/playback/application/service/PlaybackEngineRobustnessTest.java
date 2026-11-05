package com.jeeklee.loft.playback.application.service;

import static com.jeeklee.loft.playback.application.service.PlaybackAssertions.assertFails;
import static com.jeeklee.loft.playback.application.service.PlaybackFixture.ADMIN;
import static com.jeeklee.loft.playback.application.service.PlaybackFixture.ALICE;
import static com.jeeklee.loft.playback.application.service.PlaybackFixture.ALLOCATED;
import static com.jeeklee.loft.playback.application.service.PlaybackFixture.PUBLIC_1;
import static com.jeeklee.loft.playback.application.service.PlaybackFixture.PUBLIC_2;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.jeeklee.loft.playback.application.service.PlaybackEngine.Change;
import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.playback.domain.model.ChannelId;
import com.jeeklee.loft.playback.domain.model.LyricsKind;
import com.jeeklee.loft.playback.domain.model.UploadId;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The engine when its surroundings misbehave (review P4 I1, I2, M1, M2, M6, M8): timers that fire early or never,
 * a database that fails, upload lookups that fail, a change racing a revoke.
 */
class PlaybackEngineRobustnessTest {

    private PlaybackFixture f;

    @BeforeEach
    void setUp() {
        f = new PlaybackFixture();
        enter(ALICE, PUBLIC_1);
    }

    @Test
    void aTimerFiringEarlyIsReArmedAndTheItemStillEndsExactlyOnTime() {
        f.scheduler.fireEarlyBy(5);
        ItemView first = f.add(ALICE, PUBLIC_1, 10_000);
        ItemView second = f.add(ALICE, PUBLIC_1, 10_000);
        long end = f.state(PUBLIC_1).nowPlaying().startedAtServerMs() + 10_000;
        f.scheduler.fireEarlyBy(0);

        f.scheduler.advanceTo(Instant.ofEpochMilli(end - 1)); // the early fire ran: not due yet
        assertThat(f.playing(PUBLIC_1)).isEqualTo(first.id());
        assertThat(f.scheduler.pending()).isEqualTo(1);

        f.scheduler.advanceTo(Instant.ofEpochMilli(end));

        assertThat(f.playing(PUBLIC_1)).isEqualTo(second.id());
        assertThat(f.state(PUBLIC_1).nowPlaying().startedAtServerMs()).isEqualTo(end + 1_500);
    }

    @Test
    void aLostTimerIsCaughtByTheSweepWithinASecond() {
        f.scheduler.loseOneShots(true);
        f.add(ALICE, PUBLIC_1, 10_000);
        ItemView second = f.add(ALICE, PUBLIC_1, 10_000);
        long end = f.state(PUBLIC_1).nowPlaying().startedAtServerMs() + 10_000;

        f.scheduler.advanceTo(Instant.ofEpochMilli(end + PlaybackEngine.SWEEP_PERIOD.toMillis()));

        assertThat(f.playing(PUBLIC_1)).isEqualTo(second.id());
        long started = f.state(PUBLIC_1).nowPlaying().startedAtServerMs();
        assertThat(started).isBetween(end + 1_500, end + 1_500 + PlaybackEngine.SWEEP_PERIOD.toMillis());
    }

    @Test
    void aSkipAfterAFailedDueLeavesExactlyOneArmedTimerAndTheNewItemEnds() {
        ItemView first = f.add(ALICE, PUBLIC_1, 10_000);
        ItemView second = f.add(ALICE, PUBLIC_1, 10_000);
        ItemView third = f.add(ALICE, PUBLIC_1, 10_000);
        long end = f.state(PUBLIC_1).nowPlaying().startedAtServerMs() + 10_000;

        f.channels.failLocks(true);
        f.scheduler.advanceTo(Instant.ofEpochMilli(end)); // the due fails
        f.channels.failLocks(false);
        assertThat(f.playing(PUBLIC_1)).isEqualTo(first.id());

        // Before any retry, someone skips the item that should have ended.
        f.queue.skip(ALICE, PUBLIC_1, first.id());
        assertThat(f.playing(PUBLIC_1)).isEqualTo(second.id());
        assertThat(f.scheduler.pending()).isEqualTo(1);

        long secondEnd = f.state(PUBLIC_1).nowPlaying().startedAtServerMs() + 10_000;
        f.scheduler.advanceTo(Instant.ofEpochMilli(secondEnd));

        assertThat(f.playing(PUBLIC_1)).isEqualTo(third.id());
    }

    @Test
    void aFailingDueBacksOffInsteadOfRetryingEverySecondAndRecovers() {
        f.add(ALICE, PUBLIC_1, 10_000);
        ItemView second = f.add(ALICE, PUBLIC_1, 120_000);
        long end = f.state(PUBLIC_1).nowPlaying().startedAtServerMs() + 10_000;
        f.channels.failLocks(true);
        int before = f.channels.locks();

        f.scheduler.advanceTo(Instant.ofEpochMilli(end + 20_000));

        // Attempts at +0, +1, +3, +7, +15 s instead of 21.
        int attempts = f.channels.locks() - before;
        assertThat(attempts).isBetween(4, 6);

        f.channels.failLocks(false);
        f.scheduler.advance(PlaybackEngine.MAX_RETRY_BACKOFF.plusSeconds(1));

        assertThat(f.playing(PUBLIC_1)).isEqualTo(second.id());
    }

    @Test
    void aFailingUploadLookupNeitherFailsACommittedChangeNorLeavesAStaleState() {
        UploadId upload = f.upload(ALICE, 60_000, LyricsKind.LRC);
        ItemView first = f.queue.addUpload(ALICE, PUBLIC_1, upload, false);
        ItemView second = f.add(ALICE, PUBLIC_1, 60_000);
        f.queue.addUpload(ALICE, PUBLIC_1, upload, false);
        assertThat(f.state(PUBLIC_1).nowPlaying().item().lyrics()).isEqualTo(LyricsKind.LRC);
        f.uploads.fail(true);

        assertThatCode(() -> f.queue.skip(ALICE, PUBLIC_1, first.id())).doesNotThrowAnyException();

        PlaybackStateView state = f.state(PUBLIC_1);
        assertThat(state.nowPlaying().item().id()).isEqualTo(second.id());
        assertThat(f.publisher.last(PUBLIC_1)).isEqualTo(state);
        // The waiting upload is listed from its stored fields, without lyrics or cover until lookups work again.
        assertThat(state.upcoming()).hasSize(1);
        assertThat(state.upcoming().get(0).lyrics()).isEqualTo(LyricsKind.NONE);
        assertThat(state.upcoming().get(0).hasCover()).isFalse();
        assertThat(state.upcoming().get(0).sourceRef()).isEqualTo(upload.value());

        // A due also goes through.
        f.scheduler.advance(Duration.ofSeconds(62));
        assertThat(f.state(PUBLIC_1).nowPlaying().item().sourceRef()).isEqualTo(upload.value());
    }

    @Test
    void aChangeAfterAStudioWasClosedIsPly010AndRecreatesNothing() {
        enter(ALICE, ALLOCATED);
        f.add(ALICE, ALLOCATED, 60_000);
        f.queue.clear(ALLOCATED);

        // A change that passed the studio check before the revoke arrives late.
        assertFails(PlaybackErrorCode.CHANNEL_NOT_FOUND, () -> f.add(ALICE, ALLOCATED, 60_000));
        assertFails(
                PlaybackErrorCode.CHANNEL_NOT_FOUND,
                () -> f.engine.change(ALLOCATED, (c, t, now) -> Change.of(c, t.unchanged())));
        f.engine.occupancyChanged(ALLOCATED, false); // ignored, not thrown

        assertThat(f.channels.has(ALLOCATED)).isFalse();
    }

    @Test
    void readingAnUntouchedChannelWritesNothing() {
        int locks = f.channels.locks();

        PlaybackStateView state = f.state(PUBLIC_2);

        assertThat(state.upcoming()).isEmpty();
        assertThat(f.channels.has(PUBLIC_2)).isFalse();
        assertThat(f.channels.locks()).isEqualTo(locks);
    }

    @Test
    void movingThePlayingHallItemToTheEndThenRemovingItWrapsToTheFirst() {
        UploadId[] uploads = new UploadId[4];
        ItemView[] items = new ItemView[4];
        for (int i = 0; i < 4; i++) {
            uploads[i] = f.upload(ADMIN, 10_000, LyricsKind.NONE);
            items[i] = f.hall.add(ADMIN, uploads[i]);
        }
        enter(ALICE, ChannelId.HALL);
        f.scheduler.advance(Duration.ofMillis(11_500));
        assertThat(f.playing(ChannelId.HALL)).isEqualTo(items[1].id());

        f.hall.move(ADMIN, items[1].id(), 3);
        f.hall.remove(ADMIN, items[1].id());

        assertThat(f.playing(ChannelId.HALL)).isEqualTo(items[0].id());
    }

    @Test
    void aRejectedTimerStillReturnsAndPublishesTheCommittedChange() {
        ItemView first = f.add(ALICE, PUBLIC_1, 60_000);
        ItemView next = f.add(ALICE, PUBLIC_1, 60_000);
        f.scheduler.rejecting = true;
        assertThatCode(() -> f.queue.skip(ALICE, PUBLIC_1, first.id())).doesNotThrowAnyException();
        assertThat(f.playing(PUBLIC_1)).isEqualTo(next.id());
        assertThat(f.publisher.last(PUBLIC_1)).isEqualTo(f.state(PUBLIC_1));
        f.scheduler.advance(Duration.ofSeconds(62));
        assertThat(f.state(PUBLIC_1).nowPlaying()).isNull();
    }

    @Test
    void theSweepInitializesASlotWhoseFirstTouchFailed() {
        ItemView item = f.add(ALICE, PUBLIC_1, 60_000);
        PlaybackFixture restarted = new PlaybackFixture(f.clock, f.channels);
        restarted.audience.enter(ALICE.id(), PUBLIC_1);
        restarted.channels.failLocks(true);
        restarted.engine.occupancyChanged(PUBLIC_1, true);
        restarted.channels.failLocks(false);
        restarted.scheduler.advance(Duration.ofSeconds(1));
        assertThat(restarted.publisher.last(PUBLIC_1).nowPlaying().item().id()).isEqualTo(item.id());
    }

    private void enter(Actor actor, ChannelId channel) {
        f.audience.enter(actor.id(), channel);
        f.engine.occupancyChanged(channel, true);
    }
}
