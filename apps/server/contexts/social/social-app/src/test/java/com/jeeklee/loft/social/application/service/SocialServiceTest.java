package com.jeeklee.loft.social.application.service;

import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.social.application.event.*;
import com.jeeklee.loft.social.application.port.*;
import com.jeeklee.loft.social.application.repository.SocialRepository;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.social.domain.model.request.FriendRequest;
import java.time.*;
import java.util.*;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class SocialServiceTest {
    static final UserId A = new UserId(new UUID(0, 1)), B = new UserId(new UUID(0, 2));
    final Memory repo = new Memory();
    final Time clock = new Time();
    int lookups;
    boolean presenceFails;
    Runnable duringLookup = () -> {};
    FriendPresence.Status status = FriendPresence.Status.ONLINE;
    FriendPresence.Performing performing;
    final com.jeeklee.loft.social.application.support.InMemoryBlocks blocks =
            new com.jeeklee.loft.social.application.support.InMemoryBlocks();
    final List<Object> events = new ArrayList<>();
    final List<Notice> notices = new ArrayList<>();

    record Notice(Set<UserId> users, FriendNotifier.Kind kind) {}

    final SocialService social = new SocialService(new SocialTransactions(
            repo,
            repo,
            new SocialMembers() {
                public Optional<UserId> account(UserId id) {
                    throw new UnsupportedOperationException();
                }

                public Map<UserId, Nickname> nicknames(Collection<UserId> ids) {
                    throw new UnsupportedOperationException();
                }

                public Optional<Nickname> onboardedNickname(UserId id) {
                    throw new UnsupportedOperationException();
                }

                public Optional<Member> find(UserId id) {
                    return Optional.of(new Member(id.toString(), "name", "0001", new Avatar("s", "h", "c", "o", "a")));
                }

                public Optional<UserId> resolve(UserId id, String h) {
                    return Optional.of(id == null ? B : id);
                }
            },
            blocks,
            new FriendStudios() {
                public Optional<Studio> allocated(UserId id) {
                    return Optional.empty();
                }

                public Optional<Studio> find(String id) {
                    return Optional.of(new Studio(id, "공개 작업실 1", 1, true));
                }
            },
            ids -> {
                lookups++;
                if (presenceFails) throw new IllegalStateException("actor unavailable");
                duringLookup.run();
                Map<UserId, FriendPresence.Presence> result = new HashMap<>();
                ids.forEach(id -> result.put(
                        id,
                        new FriendPresence.Presence(
                                status, new FriendPresence.Floor("floor-1", 1), "public-1", performing)));
                return result;
            },
            (ids, kind) -> notices.add(new Notice(ids, kind)),
            clock,
            events::add,
            org.mockito.Mockito.mock(IntegrationEvents.class)));

    <T> T commit(Supplier<T> work) {
        TransactionSynchronizationManager.initSynchronization();
        try {
            T r = work.get();
            assertThat(notices).isEmpty();
            var sync = TransactionSynchronizationManager.getSynchronizations();
            sync.forEach(s -> s.afterCommit());
            return r;
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
            notices.clear();
        }
    }

    void run(Runnable work) {
        commit(() -> {
            work.run();
            return true;
        });
    }

    @Test
    void requestEventUsesPersistedMicrosecondPrecision() {
        clock.now = Instant.parse("2026-11-09T00:00:00.123456789Z");
        run(() -> social.send(A, B, null));
        var at = Instant.parse("2026-11-09T00:00:00.123456Z");
        assertThat(repo.requests(A).getFirst().createdAt()).isEqualTo(at);
        assertThat(events).containsExactly(new FriendRequestSent(A, B, at));
    }

    @Test
    void mutualAfterDeclineCreatesAcceptedEventWithoutReclosingDeclinedRequest() {
        run(() -> social.send(A, B, null));
        run(() -> social.decline(B, A));
        events.clear();
        run(() -> social.send(B, A, null));
        assertThat(events).containsExactly(new FriendRequestAccepted(A, B, clock.instant()));
    }

    @Test
    void acceptAndMutualPublishClosedAndAcceptedWithOriginalDirection() {
        for (boolean mutual : List.of(false, true)) {
            run(() -> social.send(A, B, null));
            var original = repo.requests(A).getFirst();
            events.clear();
            clock.now = clock.now.plusSeconds(1);
            if (mutual) run(() -> social.send(B, A, null));
            else run(() -> social.accept(B, A));
            assertThat(events)
                    .containsExactly(
                            new FriendRequestClosed(A, B, original.createdAt(), FriendRequestClosed.Outcome.ACCEPTED),
                            new FriendRequestAccepted(A, B, clock.instant()));
            events.clear();
            run(() -> social.unfriend(A, B));
            assertThat(events).containsExactly(new FriendshipEnded(A, B));
            events.clear();
        }
    }

    @Test
    void blockingAFriendEndsTheFriendshipInTheBlockTransactionButBlockingAStrangerDoesNot() {
        repo.befriend(A, B, clock.instant());
        run(() -> social.blocked(B, A));
        assertThat(events).containsExactly(new FriendshipEnded(B, A));
        events.clear();
        run(() -> social.blocked(B, A));
        assertThat(events).isEmpty();
    }

    @Test
    void friendQueriesListIdsAndBlocksEitherWay() {
        repo.befriend(A, B, clock.instant());
        var queries = new FriendQueries(new FriendQueriesTransactions(repo, blocks));
        assertThat(queries.friendsOf(A)).containsExactly(B);
        assertThat(queries.friendsOf(B)).containsExactly(A);
        assertThat(queries.blockedEitherWay(A, B)).isFalse();
        blocks.add(com.jeeklee.loft.social.domain.model.block.Block.restore(A, B, clock.instant()));
        assertThat(queries.blockedEitherWay(B, A)).isTrue();
    }

    @Test
    void performingFriendsCarryTheirStudioPlaceButOfflineOnesNever() {
        repo.befriend(A, B, clock.instant());
        performing = new FriendPresence.Performing(3, 2);
        assertThat(social.list(A).friends().getFirst().presence().performing())
                .isEqualTo(new FriendPresence.Performing(3, 2));
        clock.now = clock.now.plusSeconds(5);
        status = FriendPresence.Status.OFFLINE;
        assertThat(social.list(A).friends().getFirst().presence().performing()).isNull();
    }

    @Test
    void cancelBlockAndForgetCloseOnlyPendingRequests() {
        for (String path : List.of("cancel", "block", "forgetRequester", "forgetAddressee")) {
            run(() -> social.send(A, B, null));
            var original = repo.requests(A).getFirst();
            events.clear();
            run(() -> {
                switch (path) {
                    case "cancel" -> social.cancel(A, B);
                    case "block" -> social.blocked(B, A);
                    case "forgetRequester" -> social.forget(A);
                    case "forgetAddressee" -> social.forget(B);
                    default -> throw new AssertionError();
                }
            });
            assertThat(events)
                    .containsExactly(
                            new FriendRequestClosed(A, B, original.createdAt(), FriendRequestClosed.Outcome.CANCELLED));
        }
    }

    @Test
    void publishesLifecycleEventsAndRepeatedDeclinedSendIsSilent() {
        run(() -> social.send(A, B, null));
        assertThat(events).hasSize(1);
        assertThat(events.getFirst().getClass().getSimpleName()).isEqualTo("FriendRequestSent");
        run(() -> social.decline(B, A));
        assertThat(events).hasSize(2);
        assertThat(events.getLast().getClass().getSimpleName()).isEqualTo("FriendRequestClosed");
        run(() -> assertThat(social.send(A, B, null).created()).isFalse());
        assertThat(events).hasSize(2);
        run(() -> social.cancel(A, B));
        assertThat(events).hasSize(2);
        clock.now = clock.now.plusSeconds(1);
        run(() -> social.send(A, B, null));
        assertThat(events).hasSize(3);
    }

    @Test
    void declinePreservesSenderAndTimestampAndNotifiesOnlyDecliner() {
        run(() -> social.send(A, B, null));
        var before = social.list(A);
        TransactionSynchronizationManager.initSynchronization();
        try {
            social.decline(B, A);
            assertThat(notices).isEmpty();
            TransactionSynchronizationManager.getSynchronizations().forEach(s -> s.afterCommit());
            assertThat(notices).containsExactly(new Notice(Set.of(B), FriendNotifier.Kind.DECLINED));
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
            notices.clear();
        }
        assertThat(social.list(A)).isEqualTo(before);
        assertThat(social.list(B).received()).isEmpty();
        run(() -> social.send(A, B, null));
        assertThat(repo.requests(A).getFirst().status()).isEqualTo(FriendRequest.Status.DECLINED);
        run(() -> social.send(B, A, null));
        assertThat(repo.friends(A)).containsExactly(B);
        assertThat(repo.requests(A)).isEmpty();
    }

    @Test
    void cancelNotifiesBothUsersOnlyAfterCommit() {
        run(() -> social.send(A, B, null));
        TransactionSynchronizationManager.initSynchronization();
        try {
            social.cancel(A, B);
            assertThat(notices).isEmpty();
            TransactionSynchronizationManager.getSynchronizations().forEach(s -> s.afterCommit());
            assertThat(notices).containsExactly(new Notice(Set.of(A, B), FriendNotifier.Kind.CANCELLED));
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
            notices.clear();
        }
        assertThat(social.list(A).sent()).isEmpty();
        assertThat(social.list(B).received()).isEmpty();
    }

    @Test
    void presenceCacheExpiresAtFiveSecondsAndFreshFriendsAreNeverInvented() {
        repo.befriend(A, B, clock.instant());
        assertThat(social.list(A).friends().getFirst().presence().studio().name())
                .isEqualTo("공개 작업실 1");
        social.list(A);
        assertThat(lookups).isEqualTo(1);
        clock.now = clock.now.plusSeconds(4);
        social.list(A);
        assertThat(lookups).isEqualTo(1);
        clock.now = clock.now.plusSeconds(1);
        social.list(A);
        assertThat(lookups).isEqualTo(2);
        repo.unfriend(A, B);
        assertThat(social.list(A).friends()).isEmpty();
        assertThat(lookups).isEqualTo(2);
    }

    @Test
    void performStartReachesTheNextListInsideTheCacheWindow() {
        repo.befriend(A, B, clock.instant());
        assertThat(social.list(A).friends().getFirst().presence().performing()).isNull();
        performing = new FriendPresence.Performing(2, 1);
        social.performStarted(new UserId(new UUID(0, 9))); // a stranger's perform keeps A's cache
        clock.now = clock.now.plusSeconds(1);
        assertThat(social.list(A).friends().getFirst().presence().performing()).isNull();
        assertThat(lookups).isEqualTo(1);
        social.performStarted(B);
        assertThat(social.list(A).friends().getFirst().presence().performing())
                .isEqualTo(new FriendPresence.Performing(2, 1));
        assertThat(lookups).isEqualTo(2);
        social.list(A); // cached again
        assertThat(lookups).isEqualTo(2);
    }

    @Test
    void performEndReachesTheNextListInsideTheCacheWindow() {
        repo.befriend(A, B, clock.instant());
        performing = new FriendPresence.Performing(2, 1);
        assertThat(social.list(A).friends().getFirst().presence().performing()).isNotNull();
        performing = null;
        social.performEnded("another-studio"); // nobody A sees performs there
        clock.now = clock.now.plusSeconds(1);
        assertThat(social.list(A).friends().getFirst().presence().performing()).isNotNull();
        assertThat(lookups).isEqualTo(1);
        social.performEnded("public-1");
        assertThat(social.list(A).friends().getFirst().presence().performing()).isNull();
        assertThat(lookups).isEqualTo(2);
    }

    @Test
    void aLookupOverlappingAPerformChangeIsNotCached() {
        repo.befriend(A, B, clock.instant());
        performing = new FriendPresence.Performing(2, 1);
        duringLookup = () -> social.performEnded("public-1"); // the actor answered before it saw the end
        social.list(A);
        duringLookup = () -> {};
        performing = null;
        assertThat(social.list(A).friends().getFirst().presence().performing()).isNull();
        assertThat(lookups).isEqualTo(2);
    }

    /** Bin index of {@code key} in a ConcurrentHashMap that still has its initial 16-slot table. */
    static int bin(Object key) {
        int h = key.hashCode();
        return ((h ^ (h >>> 16)) & 0x7fffffff) & 15;
    }

    /**
     * Final review serverB m2: a perform change evicts while another viewer's lookup asks the world actor. The locate
     * must not run inside the map's bin lock, or the eviction of an entry in the same bin waits for the actor.
     */
    @Test
    void anEvictionNeverWaitsForALookupInProgress() throws Exception {
        UserId first = new UserId(new UUID(1, 1));
        UserId second = null;
        for (long n = 2; second == null; n++) {
            UserId candidate = new UserId(new UUID(1, n));
            if (bin(candidate) == bin(first)) second = candidate;
        }
        repo.befriend(first, B, clock.instant());
        repo.befriend(second, B, clock.instant());
        social.list(first); // cached, asked about B, in the same bin as `second`

        var looking = new java.util.concurrent.CountDownLatch(1);
        var answer = new java.util.concurrent.CountDownLatch(1);
        duringLookup = () -> {
            looking.countDown();
            try {
                assertThat(answer.await(20, java.util.concurrent.TimeUnit.SECONDS))
                        .isTrue();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        };
        UserId viewer = second;
        var lookup = java.util.concurrent.CompletableFuture.supplyAsync(() -> social.list(viewer));
        assertThat(looking.await(20, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        try {
            // The actor has not answered yet; the eviction completes anyway.
            java.util.concurrent.CompletableFuture.runAsync(() -> social.performStarted(B))
                    .get(5, java.util.concurrent.TimeUnit.SECONDS);
        } finally {
            answer.countDown();
        }
        lookup.get(20, java.util.concurrent.TimeUnit.SECONDS);
        duringLookup = () -> {};
        int before = lookups;
        social.list(first); // evicted
        social.list(viewer); // overlapped the change: answered once, not kept
        assertThat(lookups).isEqualTo(before + 2);
        social.list(viewer);
        assertThat(lookups).isEqualTo(before + 2);
    }

    @Test
    void offlineAlwaysDropsLocationAndActorFailureFallsBack() {
        repo.befriend(A, B, clock.instant());
        status = FriendPresence.Status.OFFLINE;
        var offline = social.list(A).friends().getFirst().presence();
        assertThat(offline.floor()).isNull();
        assertThat(offline.studio()).isNull();
        clock.now = clock.now.plusSeconds(5);
        presenceFails = true;
        assertThat(social.list(A).friends().getFirst().presence().status()).isEqualTo(FriendPresence.Status.OFFLINE);
    }

    @Test
    void awayIncludesPublicStudioMetadata() {
        repo.befriend(A, B, clock.instant());
        status = FriendPresence.Status.AWAY;
        var away = social.list(A).friends().getFirst().presence();
        assertThat(away.status()).isEqualTo(FriendPresence.Status.AWAY);
        assertThat(away.studio().name()).isEqualTo("공개 작업실 1");
        assertThat(away.studio().locked()).isTrue();
    }

    @Test
    void blockedIdsNeverReachPresence() {
        repo.befriend(A, B, clock.instant());
        blocks.add(com.jeeklee.loft.social.domain.model.block.Block.restore(B, A, clock.instant()));
        assertThat(social.list(A).friends()).isEmpty();
        assertThatThrownBy(() -> run(() -> social.send(A, B, null))).hasMessageContaining("찾을 수");
    }

    @Test
    void rollingHourDoesNotResetAtFirstPermitBoundary() {
        for (int i = 0; i < 15; i++) {
            run(() -> social.send(A, B, null));
            run(() -> social.cancel(A, B));
        }
        clock.now = clock.now.plusSeconds(1800);
        for (int i = 0; i < 15; i++) {
            run(() -> social.send(A, B, null));
            run(() -> social.cancel(A, B));
        }
        assertThatThrownBy(() -> run(() -> social.send(A, B, null))).hasMessageContaining("30");
        clock.now = clock.now.plusSeconds(1800);
        for (int i = 0; i < 15; i++) {
            run(() -> social.send(A, B, null));
            run(() -> social.cancel(A, B));
        }
        assertThatThrownBy(() -> run(() -> social.send(A, B, null))).hasMessageContaining("30");
    }

    static class Time extends Clock {
        Instant now = Instant.parse("2026-11-09T00:00:00Z");

        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        public Clock withZone(ZoneId zone) {
            return this;
        }

        public Instant instant() {
            return now;
        }
    }

    static class Memory implements SocialRepository {
        Map<UserId, Set<UserId>> friends = new HashMap<>();
        Map<Set<UserId>, Instant> generations = new HashMap<>();

        @Override
        public Optional<Instant> friendshipStartedAt(UserId a, UserId b) {
            return Optional.ofNullable(generations.get(Set.of(a, b)));
        }

        List<FriendRequest> requests = new ArrayList<>();
        Map<UserId, Boolean> settings = new HashMap<>();

        public void lock() {}

        public Set<UserId> friends(UserId id) {
            return Set.copyOf(friends.getOrDefault(id, Set.of()));
        }

        public List<FriendRequest> requests(UserId id) {
            return requests.stream()
                    .filter(r -> r.requester().equals(id) || r.addressee().equals(id))
                    .toList();
        }

        public boolean accepts(UserId id) {
            return settings.getOrDefault(id, true);
        }

        public void settings(UserId id, boolean v) {
            settings.put(id, v);
        }

        public void request(FriendRequest r) {
            removeRequest(r.requester(), r.addressee());
            requests.add(r);
        }

        public void removeRequest(UserId a, UserId b) {
            requests.removeIf(r -> r.requester().equals(a) && r.addressee().equals(b));
        }

        public void befriend(UserId a, UserId b, Instant at) {
            generations.put(Set.of(a, b), at);
            friends.computeIfAbsent(a, k -> new HashSet<>()).add(b);
            friends.computeIfAbsent(b, k -> new HashSet<>()).add(a);
        }

        public boolean unfriend(UserId a, UserId b) {
            generations.remove(Set.of(a, b));
            boolean had = friends.computeIfAbsent(a, k -> new HashSet<>()).remove(b);
            friends.computeIfAbsent(b, k -> new HashSet<>()).remove(a);
            return had;
        }

        public void forget(UserId id) {
            generations.keySet().removeIf(pair -> pair.contains(id));
            friends.remove(id);
            friends.values().forEach(v -> v.remove(id));
            requests.removeIf(r -> r.requester().equals(id) || r.addressee().equals(id));
            settings.remove(id);
        }
    }
}
