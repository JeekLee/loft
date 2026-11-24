package com.jeeklee.loft.social;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.social.application.repository.SocialRepository;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.social.domain.model.request.FriendRequest;
import com.jeeklee.loft.support.IntegrationTest;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@IntegrationTest
class SocialUpsertIT {
    @Autowired
    SocialRepository social;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PlatformTransactionManager transactions;

    static final UserId A = UserId.of("00000000-0000-0000-0000-000000000001"),
            B = UserId.of("ffffffff-ffff-ffff-ffff-ffffffffffff");
    static final Instant FIRST = Instant.parse("2026-01-01T00:00:00Z");

    void tx(Runnable task) {
        new TransactionTemplate(transactions).executeWithoutResult(status -> task.run());
    }

    void race(Runnable first, Runnable second) throws Exception {
        CountDownLatch ready = new CountDownLatch(2), start = new CountDownLatch(1);
        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<?>> results = new ArrayList<>();
            for (Runnable task : List.of(first, second))
                results.add(workers.submit(() -> {
                    ready.countDown();
                    try {
                        if (!start.await(10, TimeUnit.SECONDS)) throw new AssertionError("start timeout");
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                        throw new AssertionError(ex);
                    }
                    tx(task);
                }));
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            for (var result : results) result.get(15, TimeUnit.SECONDS);
        }
    }

    @Test
    void simultaneousRequestsAndSettingsKeepOneRowUnderTheSocialLock() throws Exception {
        race(
                () -> {
                    social.lock();
                    social.request(new FriendRequest(A, B, FriendRequest.Status.PENDING, FIRST));
                    social.settings(A, false);
                    assertThat(social.accepts(A)).isFalse();
                },
                () -> {
                    social.lock();
                    social.request(new FriendRequest(A, B, FriendRequest.Status.PENDING, FIRST));
                    social.settings(A, true);
                    assertThat(social.accepts(A)).isTrue();
                });
        assertThat(social.requests(A)).containsExactly(new FriendRequest(A, B, FriendRequest.Status.PENDING, FIRST));
        assertThat(jdbc.queryForObject("select count(*) from loft.social_settings", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void nativeUpsertsRemainAtomicWithoutTheAdvisoryLock() throws Exception {
        race(
                () -> {
                    social.request(new FriendRequest(A, B, FriendRequest.Status.PENDING, FIRST));
                    social.settings(A, false);
                    social.befriend(A, B, FIRST);
                },
                () -> {
                    social.request(new FriendRequest(A, B, FriendRequest.Status.PENDING, FIRST));
                    social.settings(A, true);
                    social.befriend(B, A, FIRST);
                });
        assertThat(social.requests(A)).hasSize(1);
        assertThat(social.friends(A)).containsExactly(B);
        assertThat(social.areFriends(A, B)).isTrue();
        assertThat(social.areFriends(B, A)).isTrue();
        tx(() -> assertThat(social.unfriend(B, A)).isTrue());
        assertThat(social.friends(A)).isEmpty();
    }

    @Test
    void statusUpsertPreservesTimestampAndIsVisibleInTheSameTransaction() {
        tx(() -> {
            social.lock();
            social.request(new FriendRequest(A, B, FriendRequest.Status.PENDING, FIRST));
            assertThat(social.requests(A)).hasSize(1);
            social.request(new FriendRequest(A, B, FriendRequest.Status.DECLINED, FIRST.plusSeconds(60)));
            assertThat(social.requests(A))
                    .containsExactly(new FriendRequest(A, B, FriendRequest.Status.DECLINED, FIRST));
            social.befriend(A, B, FIRST);
            social.befriend(B, A, FIRST.plusSeconds(60));
        });
        assertThat(jdbc.queryForObject("select created_at from loft.social_friendships", java.sql.Timestamp.class)
                        .toInstant())
                .isEqualTo(FIRST);
    }
}
