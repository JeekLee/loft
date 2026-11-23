package com.jeeklee.loft.playback.application.service;

import static com.jeeklee.loft.playback.application.service.PlaybackFixture.ALLOCATED;
import static com.jeeklee.loft.playback.application.service.PlaybackFixture.ALLOCATED_ID;
import static com.jeeklee.loft.playback.application.service.PlaybackFixture.PUBLIC_1;
import static com.jeeklee.loft.playback.application.service.PlaybackFixture.PUBLIC_2;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.playback.application.port.StudioDirectoryView;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionOperations;

/** TD-024: leftover queues of ended studios are cleared later; live, public and unknown-state ones never. */
class StudioChannelReconcilerTest {

    private static final ChannelId ENDED = ChannelId.studio("0190f5c4-0000-7000-8000-0000000000ee");

    private final PlaybackFixture f = new PlaybackFixture();
    private final StudioChannelReconciler reconciler = reconcilerOver(f.studios);

    @Test
    void clearsOnlyTheChannelsOfStudiosThatAreNoLongerActive() {
        store(PUBLIC_1, PUBLIC_2, ALLOCATED, ENDED, ChannelId.HALL);

        assertThat(reconciler.reconcile()).isEqualTo(1);

        assertThat(f.channels.has(ENDED)).isFalse();
        assertThat(f.channels.has(PUBLIC_1)).isTrue();
        assertThat(f.channels.has(PUBLIC_2)).isTrue();
        assertThat(f.channels.has(ALLOCATED)).isTrue();
        assertThat(f.channels.has(ChannelId.HALL)).isTrue();
        assertThat(reconciler.reconcile()).isZero();
    }

    @Test
    void aFailedListenerClearAndAFailedFirstRetryAreBothRecovered() {
        store(ALLOCATED);
        f.studios.remove(ALLOCATED_ID); // revoked; the listener's clear (it only logs) fails
        f.channels.failDeletes(true);
        assertThatThrownBy(() -> f.queue.clear(ALLOCATED)).isInstanceOf(IllegalStateException.class);

        assertThat(reconciler.reconcile()).isZero();
        assertThat(f.channels.has(ALLOCATED)).isTrue();

        f.channels.failDeletes(false);
        assertThat(reconciler.reconcile()).isEqualTo(1);
        assertThat(f.channels.has(ALLOCATED)).isFalse();
    }

    @Test
    void aStudioLookupThatFailsNeverCountsAsGone() {
        store(ENDED, ALLOCATED);
        StudioChannelReconciler blind = reconcilerOver(new StudioDirectoryView() {
            @Override
            public Optional<StudioRef> studio(String studioId) {
                throw new IllegalStateException("studio lookup unavailable");
            }

            @Override
            public boolean isRegular(String studioId, MemberId member) {
                return false;
            }

            @Override
            public boolean wellFormed(String studioId) {
                return true;
            }
        });

        assertThat(blind.reconcile()).isZero();

        assertThat(f.channels.has(ENDED)).isTrue();
        assertThat(f.channels.has(ALLOCATED)).isTrue();
    }

    @Test
    void aChannelWhoseStudioIdTheStudioBcRejectsIsNeverCleared() {
        store(ENDED);
        f.studios.malformed.add(ENDED.studioId().orElseThrow());

        assertThat(reconciler.reconcile()).isZero();

        assertThat(f.channels.has(ENDED)).isTrue();
    }

    @Test
    void eachRunIsBoundedAndTheNextOneResumesWhereItStopped() {
        int limit = StudioChannelReconciler.PAGE * StudioChannelReconciler.MAX_PAGES;
        ChannelId[] ended = IntStream.range(0, limit + 50)
                .mapToObj(i -> ChannelId.studio(String.format("0190f5c4-0000-7000-8000-%012d", i)))
                .toArray(ChannelId[]::new);
        store(ended);
        store(PUBLIC_1);

        assertThat(reconciler.reconcile()).isEqualTo(limit);
        assertThat(f.channels.has(ended[limit - 1])).isFalse();
        assertThat(f.channels.has(ended[limit])).isTrue();

        assertThat(reconciler.reconcile()).isEqualTo(50);
        assertThat(f.channels.has(ended[limit + 49])).isFalse();
        assertThat(f.channels.has(PUBLIC_1)).isTrue();
    }

    @Test
    void aStoredValueThatIsNotAChannelIdIsSkippedAndTheRunStillMovesPastIt() {
        // Final review F3: the malformed row is the last of a full page. Parsing the page as a whole threw, the run
        // never advanced, and no channel after the row was ever reconciled.
        int page = StudioChannelReconciler.PAGE;
        ChannelId[] ended = IntStream.range(0, page + 50)
                .mapToObj(i -> ChannelId.studio(String.format("0190f5c4-0000-7000-8000-%012d", i)))
                .toArray(ChannelId[]::new);
        store(ended);
        String malformed = ended[page - 2].value() + "~not-a-studio-id";
        f.channels.malformedStudioRows.add(malformed);

        assertThat(reconciler.reconcile()).isEqualTo(page + 50);

        assertThat(f.channels.has(ended[page - 1])).isFalse();
        assertThat(f.channels.has(ended[page + 49])).isFalse();
        assertThat(f.channels.studioChannelsAfter("", page)).containsExactly(malformed);
        assertThat(reconciler.reconcile()).isZero();
    }

    private StudioChannelReconciler reconcilerOver(StudioDirectoryView studios) {
        return new StudioChannelReconciler(f.channels, studios, f.queue, TransactionOperations.withoutTransaction());
    }

    private void store(ChannelId... channels) {
        for (ChannelId channel : channels) {
            f.channels.lock(channel);
        }
    }
}
