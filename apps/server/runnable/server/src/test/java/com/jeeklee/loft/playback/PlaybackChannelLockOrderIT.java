package com.jeeklee.loft.playback;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.jeeklee.loft.playback.application.repository.PlaybackChannelRepository;
import com.jeeklee.loft.playback.domain.model.ChannelId;
import com.jeeklee.loft.playback.domain.model.ItemId;
import com.jeeklee.loft.playback.domain.model.ItemSource;
import com.jeeklee.loft.playback.domain.model.Lane;
import com.jeeklee.loft.playback.domain.model.MemberId;
import com.jeeklee.loft.playback.domain.model.QueueItem;
import com.jeeklee.loft.playback.domain.model.SongDuration;
import com.jeeklee.loft.support.IntegrationTest;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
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
 * change continues only once PostgreSQL reports the delete blocked on a lock (no sleeps).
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
        Future<?> delete = pool.submit(
                () -> new TransactionTemplate(manager).executeWithoutResult(s -> repository.delete(CHANNEL)));
        awaitBlockedOnLock("playback_channel");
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

    /** Waits until a backend of this test database is blocked on a lock while running a statement on {@code table}. */
    private void awaitBlockedOnLock(String table) {
        await().atMost(Duration.ofSeconds(20))
                .until(() -> jdbc.queryForObject(
                                "select count(*) from pg_stat_activity where datname=current_database()"
                                        + " and wait_event_type='Lock' and query like ?",
                                Integer.class,
                                "%" + table + "%")
                        > 0);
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
