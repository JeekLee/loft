package com.jeeklee.loft.playback.application.service;

import static com.jeeklee.loft.playback.application.service.PlaybackFixture.ALICE;
import static com.jeeklee.loft.playback.application.service.PlaybackFixture.PUBLIC_1;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.jeeklee.loft.playback.application.dto.ItemView;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Review P6 I1 / Ruling R37: the engine heals a lost or failed occupancy change. Every sweep compares each known
 * channel's occupied flag with {@code ChannelAudience.isOccupied} and applies the truth when they disagree; a failing
 * change is retried with the same backoff as a failing end. Virtual clock and scheduler.
 */
class PlaybackOccupancyReconcileTest {

    private static final Duration SWEEP = PlaybackEngine.SWEEP_PERIOD;

    private PlaybackFixture f;
    private ItemView first;
    private ItemView second;
    private ItemView third;

    @BeforeEach
    void aStudioPlaysWithAQueue() {
        f = new PlaybackFixture();
        f.audience.enter(ALICE.id(), PUBLIC_1);
        f.engine.occupancyChanged(PUBLIC_1, true);
        first = f.add(ALICE, PUBLIC_1, 10_000);
        second = f.add(ALICE, PUBLIC_1, 10_000);
        third = f.add(ALICE, PUBLIC_1, 10_000);
        assertThat(f.playing(PUBLIC_1)).isEqualTo(first.id());
    }

    @Test
    void aDroppedEmptiedChangeDoesNotDrainTheQueue() {
        f.audience.leave(ALICE.id(), PUBLIC_1); // the world's "emptied" never reaches the engine

        f.scheduler.advance(SWEEP);

        assertThat(f.state(PUBLIC_1).nowPlaying()).isNull();
        f.scheduler.advance(Duration.ofMinutes(2)); // long past every item's end
        assertThat(f.state(PUBLIC_1).nowPlaying()).isNull();
        assertThat(f.state(PUBLIC_1).upcoming()).extracting(ItemView::id).containsExactly(second.id(), third.id());
    }

    @Test
    void aDroppedFilledChangeStartsTheNextItemWithinOneSweep() {
        f.audience.leave(ALICE.id(), PUBLIC_1);
        f.engine.occupancyChanged(PUBLIC_1, false);
        assertThat(f.state(PUBLIC_1).nowPlaying()).isNull();

        f.audience.enter(ALICE.id(), PUBLIC_1); // the world's "filled" never reaches the engine
        f.scheduler.advance(SWEEP);

        assertThat(f.playing(PUBLIC_1)).isEqualTo(second.id());
    }

    @Test
    void aFailedEmptiedChangeIsRetriedWithBackoffAndNeverThrows() {
        f.audience.leave(ALICE.id(), PUBLIC_1);
        f.channels.failLocks(true);
        int before = f.channels.locks();

        assertThatCode(() -> f.engine.occupancyChanged(PUBLIC_1, false)).doesNotThrowAnyException();
        f.scheduler.advance(Duration.ofSeconds(9)); // the first item would end at ~11.5 s: not yet

        // Attempts at 0, +1, +3, +7 s instead of one a second; the due has not come yet.
        assertThat(f.channels.locks() - before).isBetween(3, 5);

        f.channels.failLocks(false);
        f.scheduler.advance(PlaybackEngine.MAX_RETRY_BACKOFF.plusSeconds(1));

        assertThat(f.state(PUBLIC_1).nowPlaying()).isNull();
        assertThat(f.state(PUBLIC_1).upcoming()).extracting(ItemView::id).containsExactly(second.id(), third.id());
    }

    @Test
    void anAgreeingChannelIsLeftAlone() {
        long version = f.state(PUBLIC_1).version();
        int locks = f.channels.locks();

        f.scheduler.advance(Duration.ofSeconds(5));

        assertThat(f.state(PUBLIC_1).version()).isEqualTo(version);
        assertThat(f.channels.locks()).isEqualTo(locks);
    }
}
