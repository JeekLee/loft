package com.jeeklee.loft.bulletin;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.bulletin.application.repository.NoticeReaderRepository;
import com.jeeklee.loft.bulletin.application.repository.NoticeRepository;
import com.jeeklee.loft.bulletin.application.service.NoticeQueries;
import com.jeeklee.loft.bulletin.domain.model.common.AuthorId;
import com.jeeklee.loft.bulletin.domain.model.notice.Notice;
import com.jeeklee.loft.bulletin.domain.model.notice.NoticeBody;
import com.jeeklee.loft.bulletin.domain.model.notice.NoticeId;
import com.jeeklee.loft.bulletin.domain.model.reader.NoticeReader;
import com.jeeklee.loft.bulletin.domain.model.notice.NoticeTitle;
import com.jeeklee.loft.support.IntegrationTest;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Real PostgreSQL upsert regressions: observation order may differ from commit order. */
@IntegrationTest
class BulletinReaderRepositoryIT {
    private static final Instant OLDER = Instant.parse("2026-11-06T00:00:00Z");
    private static final Instant MIDDLE = OLDER.plusSeconds(1);
    private static final Instant NEWER = OLDER.plusSeconds(2);

    @Autowired
    NoticeReaderRepository readers;

    @Autowired
    NoticeRepository notices;

    @Autowired
    NoticeQueries queries;

    @Autowired
    PlatformTransactionManager transactions;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void delayedOlderObservationKeepsNewerTimestampAndNoticeRead() {
        AuthorId user = AuthorId.of(UUID.randomUUID());
        new TransactionTemplate(transactions)
                .executeWithoutResult(status -> notices.save(Notice.create(
                        NoticeId.of(UUID.randomUUID()),
                        NoticeTitle.of("공지"),
                        NoticeBody.of("본문"),
                        false,
                        user,
                        MIDDLE)));
        observe(user, NEWER);
        assertThat(queries.list(user).unread()).isFalse();

        // The older request captured its time first, but its SQL reaches PostgreSQL after the newer commit.
        observe(user, OLDER);

        assertThat(stored(user)).isEqualTo(NEWER);
        assertThat(queries.list(user).unread()).isFalse();
    }

    @Test
    void concurrentFirstObservationsBothCommitAndKeepTheirMaximum() throws Exception {
        AuthorId user = AuthorId.of(UUID.randomUUID());
        CyclicBarrier ready = new CyclicBarrier(2);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var older = executor.submit(() -> concurrentObservation(user, OLDER, ready));
            var newer = executor.submit(() -> concurrentObservation(user, NEWER, ready));
            older.get(15, TimeUnit.SECONDS);
            newer.get(15, TimeUnit.SECONDS);
        }
        assertThat(stored(user)).isEqualTo(NEWER);
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.bulletin_reader where user_id=?", Integer.class, user.value()))
                .isEqualTo(1);
    }

    @Test
    void nullNeverSeenUpgradesToAnObservationAndCannotEraseIt() {
        AuthorId user = AuthorId.of(UUID.randomUUID());
        observe(user, null);
        observe(user, null);
        assertThat(stored(user)).isNull();
        observe(user, NEWER);
        assertThat(stored(user)).isEqualTo(NEWER);
        observe(user, null);
        assertThat(stored(user)).isEqualTo(NEWER);
    }

    private void concurrentObservation(AuthorId user, Instant at, CyclicBarrier ready) {
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            try {
                ready.await(15, TimeUnit.SECONDS);
            } catch (Exception e) {
                throw new IllegalStateException("Both first observations must reach their transaction", e);
            }
            readers.save(new NoticeReader(user, at));
        });
    }

    private void observe(AuthorId user, @Nullable Instant at) {
        new TransactionTemplate(transactions).executeWithoutResult(status -> readers.save(new NoticeReader(user, at)));
    }

    private @Nullable Instant stored(AuthorId user) {
        return jdbc.queryForObject(
                "select last_seen_at from loft.bulletin_reader where user_id=?",
                (rs, row) -> {
                    var timestamp = rs.getTimestamp(1);
                    return timestamp == null ? null : timestamp.toInstant();
                },
                user.value());
    }
}
