package com.jeeklee.loft.playback;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.jeeklee.loft.playback.application.repository.PlaybackChannelRepository;
import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.channel.ItemId;
import com.jeeklee.loft.playback.domain.model.channel.ItemSource;
import com.jeeklee.loft.playback.domain.model.channel.Lane;
import com.jeeklee.loft.playback.domain.model.channel.QueueItem;
import com.jeeklee.loft.playback.domain.model.channel.SongDuration;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.support.IntegrationTest;
import java.time.Clock;
import java.time.Duration;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * KI-055 (#548): every writer of a channel takes its {@code playback_channel} row before its {@code playback_item}
 * rows. A change ({@code lock} then {@code save}) does; deleting the channel must too, or a delete that overlaps a
 * change of the same channel deadlocks in PostgreSQL. The engine's in-process channel lock keeps one engine from
 * overlapping itself, but not two engines on one database (the cached IT contexts, each with its sweeping engine,
 * next to a test's own engine). Deterministic: the delete starts while the change holds the channel row, and the
 * change continues only once PostgreSQL reports the delete blocked on a lock (no sleeps). The engine paths reduce to
 * exactly these calls, one transaction each: {@code PlaybackEngine.close} runs {@code delete}, and every change
 * ({@code applyLocked}: queue changes, ends, upload cleanup and reconcile) runs {@code lock} then {@code save}.
 */
@IntegrationTest
class PlaybackChannelLockOrderIT {

    private static final ChannelId CHANNEL = ChannelId.studio("lock-order-test");

    @Autowired
    PlaybackChannelRepository repository;

    @Autowired
    PlatformTransactionManager manager;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    Clock clock;

    final ExecutorService pool = Executors.newFixedThreadPool(2);

    @AfterEach
    void tearDown() {
        pool.shutdownNow();
    }

    @Test
    void deletingAChannelWhileAChangeOfItHoldsItsRowWaitsAndBothCommit() throws Exception {
        QueueItem item = item();
        new TransactionTemplate(manager)
                .executeWithoutResult(
                        s -> repository.save(repository.lock(CHANNEL).add(item, null)));

        var locked = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        // A change: the channel row first (lock), then its items (save removes the item).
        Future<?> change = pool.submit(() -> new TransactionTemplate(manager).executeWithoutResult(s -> {
            var stored = repository.lock(CHANNEL);
            locked.countDown();
            awaitLatch(release);
            repository.save(stored.removeIfPresent(item.id()));
        }));
        awaitLatch(locked);
        var deletePid = new CompletableFuture<Integer>();
        Future<?> delete = pool.submit(() -> new TransactionTemplate(manager).executeWithoutResult(s -> {
            deletePid.complete(backendPid());
            repository.delete(CHANNEL);
        }));
        awaitBlockedOnLock(deletePid.get(20, TimeUnit.SECONDS));
        assertThat(delete.isDone()).isFalse();
        release.countDown();

        change.get(20, TimeUnit.SECONDS);
        delete.get(20, TimeUnit.SECONDS);
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.playback_item where channel_id=?", Integer.class, CHANNEL.value()))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.playback_channel where channel_id=?",
                        Integer.class,
                        CHANNEL.value()))
                .isZero();
    }

    /**
     * A change that waits for a delete holding the channel row finds the channel gone once the delete commits: it
     * fails with {@code PLY-010} (what callers already treat as a closed channel) and never recreates the row.
     */
    @Test
    void aLockWaitingForADeleteOfItsChannelFailsAsChannelNotFoundAndDoesNotRecreateIt() throws Exception {
        QueueItem item = item();
        new TransactionTemplate(manager)
                .executeWithoutResult(
                        s -> repository.save(repository.lock(CHANNEL).add(item, null)));

        var locked = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        // A delete that holds the channel row (its first step) and finishes once released.
        Future<?> delete = pool.submit(() -> new TransactionTemplate(manager).executeWithoutResult(s -> {
            jdbc.queryForObject(
                    "select channel_id from loft.playback_channel where channel_id=? for update",
                    String.class,
                    CHANNEL.value());
            locked.countDown();
            awaitLatch(release);
            repository.delete(CHANNEL);
        }));
        awaitLatch(locked);
        var changePid = new CompletableFuture<Integer>();
        Future<?> change = pool.submit(() -> new TransactionTemplate(manager).executeWithoutResult(s -> {
            changePid.complete(backendPid());
            repository.lock(CHANNEL);
        }));
        awaitBlockedOnLock(changePid.get(20, TimeUnit.SECONDS));
        release.countDown();

        delete.get(20, TimeUnit.SECONDS);
        assertThatThrownBy(() -> change.get(20, TimeUnit.SECONDS))
                .isInstanceOf(ExecutionException.class)
                .cause()
                .isInstanceOf(AbstractException.class)
                .extracting(e -> ((AbstractException) e).errorCode())
                .isEqualTo(PlaybackErrorCode.CHANNEL_NOT_FOUND);
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.playback_channel where channel_id=?",
                        Integer.class,
                        CHANNEL.value()))
                .isZero();
    }

    /** This transaction's PostgreSQL backend (JdbcTemplate shares the JPA transaction's connection). */
    private int backendPid() {
        return Objects.requireNonNull(jdbc.queryForObject("select pg_backend_pid()", Integer.class));
    }

    /** Waits until PostgreSQL reports backend {@code pid} (the test's own transaction) blocked by another. */
    private void awaitBlockedOnLock(int pid) {
        await().atMost(Duration.ofSeconds(20))
                .until(() -> Boolean.TRUE.equals(jdbc.queryForObject(
                        "select wait_event_type='Lock' and cardinality(pg_blocking_pids(pid)) > 0"
                                + " from pg_stat_activity where pid=?",
                        Boolean.class,
                        pid)));
    }

    private static void awaitLatch(CountDownLatch latch) {
        try {
            assertThat(latch.await(20, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    /** A SoundCloud item: the engine's background upload reconcile never touches it. */
    private QueueItem item() {
        return new QueueItem(
                ItemId.of(UUID.randomUUID()),
                CHANNEL,
                1,
                ItemSource.SOUNDCLOUD,
                "123456",
                "song",
                new SongDuration(60000),
                null,
                MemberId.of(UUID.randomUUID()),
                "owner",
                false,
                clock.instant(),
                null,
                Lane.QUEUE);
    }
}
