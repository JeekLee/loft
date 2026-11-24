package com.jeeklee.loft.playback.application.service;

import static com.jeeklee.loft.playback.application.service.PlaybackAssertions.assertFails;
import static com.jeeklee.loft.playback.application.service.PlaybackFixture.*;
import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.playback.application.dto.PlaybackStateView;
import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.common.UploadId;
import java.time.Duration;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class UploadDeletionRaceTest {
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void deletionWaitsForAnAddThatHasAlreadyLookedUpTheUpload(boolean hall) throws Exception {
        PlaybackFixture f = fixture();
        UploadId upload = f.upload(ADMIN, 60_000);
        CountDownLatch lookedUp = new CountDownLatch(1),
                release = new CountDownLatch(1),
                deleting = new CountDownLatch(1);
        f.uploads.afterLookup = () -> {
            lookedUp.countDown();
            await(release);
        };
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<?> add = pool.submit(() -> add(f, hall, upload));
            await(lookedUp);
            Future<?> delete = pool.submit(() -> {
                f.uploads.remove(upload);
                deleting.countDown();
                f.queue.removeUpload(upload);
            });
            await(deleting);
            try {
                assertThatThrownBy(() -> delete.get(200, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
            } finally {
                release.countDown();
            }
            add.get(5, TimeUnit.SECONDS);
            delete.get(5, TimeUnit.SECONDS);
            assertNoReferences(f, upload);
        } finally {
            release.countDown();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void anAddAfterCleanupStartedWaitsThenRejectsTheDeletedUpload(boolean hall) throws Exception {
        PlaybackFixture f = fixture();
        UploadId upload = f.upload(ADMIN, 60_000);
        add(f, hall, upload);
        CountDownLatch queried = new CountDownLatch(1), release = new CountDownLatch(1), adding = new CountDownLatch(1);
        f.channels.afterUploadQuery = () -> {
            queried.countDown();
            await(release);
        };
        f.uploads.remove(upload);
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<?> delete = pool.submit(() -> f.queue.removeUpload(upload));
            await(queried);
            Future<?> add = pool.submit(() -> {
                adding.countDown();
                assertFails(PlaybackErrorCode.UPLOAD_NOT_FOUND, () -> add(f, hall, upload));
            });
            await(adding);
            try {
                assertThatThrownBy(() -> add.get(200, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
            } finally {
                release.countDown();
            }
            delete.get(5, TimeUnit.SECONDS);
            add.get(5, TimeUnit.SECONDS);
            f.channels.afterUploadQuery = () -> {};
            assertNoReferences(f, upload);
        } finally {
            release.countDown();
        }
    }

    @Test
    void aClosedChannelInTheQueryDoesNotAbortOtherRemovals() {
        PlaybackFixture f = fixture();
        UploadId upload = f.upload(ADMIN, 60_000);
        f.hall.add(ADMIN, upload);
        f.queue.addUpload(ADMIN, PUBLIC_1, upload, false);
        f.channels.afterUploadQuery = () -> f.queue.clear(ChannelId.HALL);
        f.uploads.remove(upload);
        assertThatCode(() -> f.queue.removeUpload(upload)).doesNotThrowAnyException();
        f.channels.afterUploadQuery = () -> {};
        assertNoReferences(f, upload);
    }

    @Test
    void aMissedEventIsRecoveredEvenForAnUntouchedPersistedHall() {
        PlaybackFixture f = fixture();
        UploadId upload = f.upload(ADMIN, 60_000);
        f.hall.add(ADMIN, upload);
        PlaybackFixture restarted = new PlaybackFixture(f.clock, f.channels);
        restarted.scheduler.advance(Duration.ofSeconds(1));
        assertNoReferences(restarted, upload);
    }

    @Test
    void aFailedCleanupIsRetriedAfterTheDatabaseRecovers() {
        PlaybackFixture f = fixture();
        UploadId upload = f.upload(ADMIN, 60_000);
        f.hall.add(ADMIN, upload);
        f.queue.addUpload(ADMIN, PUBLIC_1, upload, false);
        f.uploads.remove(upload);
        f.channels.failLocks(true);
        assertThatThrownBy(() -> f.queue.removeUpload(upload)).isInstanceOf(IllegalStateException.class);
        f.channels.failLocks(false);
        f.scheduler.advance(Duration.ofSeconds(1));
        assertNoReferences(f, upload);
    }

    @Test
    void aLookupFailureDoesNotMistakeExistingUploadsForMissingOnes() {
        PlaybackFixture f = fixture();
        UploadId upload = f.upload(ADMIN, 60_000);
        f.hall.add(ADMIN, upload);
        f.queue.addUpload(ADMIN, PUBLIC_1, upload, false);
        f.uploads.fail(true);
        f.scheduler.advance(Duration.ofSeconds(1));
        assertThat(f.channels.channelsWithUpload(upload)).containsExactly(ChannelId.HALL, PUBLIC_1);
    }

    private static PlaybackFixture fixture() {
        PlaybackFixture f = new PlaybackFixture();
        f.audience.enter(ADMIN.id(), PUBLIC_1);
        f.audience.enter(ALICE.id(), ChannelId.HALL);
        return f;
    }

    private static void add(PlaybackFixture f, boolean hall, UploadId id) {
        if (hall) {
            f.hall.add(ADMIN, id);
        } else {
            f.queue.addUpload(ADMIN, PUBLIC_1, id, false);
        }
    }

    private static void assertNoReferences(PlaybackFixture f, UploadId id) {
        assertThat(f.channels.channelsWithUpload(id)).isEmpty();
        for (ChannelId channel : new ChannelId[] {PUBLIC_1, ChannelId.HALL}) {
            if (channel.equals(ChannelId.HALL) && !f.channels.has(channel)) {
                continue;
            }
            PlaybackStateView state = f.state(channel);
            assertThat(state.nowPlaying()).isNull();
            assertThat(state.upcoming()).isEmpty();
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError(e);
        }
    }
}
