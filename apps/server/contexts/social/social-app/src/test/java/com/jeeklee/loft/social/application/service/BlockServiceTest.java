package com.jeeklee.loft.social.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.shared.exception.ErrorCode;
import com.jeeklee.loft.social.application.dto.BlockedMember;
import com.jeeklee.loft.social.application.event.UserBlocked;
import com.jeeklee.loft.social.application.event.UserUnblocked;
import com.jeeklee.loft.social.application.port.SocialMembers.Nickname;
import com.jeeklee.loft.social.application.support.FakeMembers;
import com.jeeklee.loft.social.application.support.InMemoryBlocks;
import com.jeeklee.loft.social.application.support.MutableClock;
import com.jeeklee.loft.social.application.support.RecordingEvents;
import com.jeeklee.loft.social.domain.exception.BlockErrorCode;
import com.jeeklee.loft.social.domain.model.block.Block;
import com.jeeklee.loft.social.domain.model.common.UserId;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

class BlockServiceTest {

    private final InMemoryBlocks store = new InMemoryBlocks();
    private final FakeMembers members = new FakeMembers();
    private final RecordingEvents events = new RecordingEvents();
    private final MutableClock clock = new MutableClock(Instant.parse("2026-11-05T10:00:00Z"));
    private final SocialServiceTest socialFixture = new SocialServiceTest();
    private final BlockService service =
            new BlockService(new BlockTransactions(store, store, members, events, clock, socialFixture.social));

    private final UserId alice = members.add("앨리스", "0001");
    private final UserId bob = members.add("밥", "0002");
    private final UserId carol = members.add("캐럴", "0003");

    @org.junit.jupiter.api.BeforeEach
    void transaction() {
        org.springframework.transaction.support.TransactionSynchronizationManager.initSynchronization();
    }

    @org.junit.jupiter.api.AfterEach
    void endTransaction() {
        org.springframework.transaction.support.TransactionSynchronizationManager.clearSynchronization();
    }

    @Test
    void blockingDirectlyEndsFriendshipBeforePublishingTheBlock() {
        socialFixture.repo.befriend(alice, bob, clock.instant());
        var ordered = new BlockService(new BlockTransactions(
                store,
                store,
                members,
                event -> {
                    assertThat(store.exists(alice, bob)).isTrue();
                    assertThat(socialFixture.repo.friends(alice)).isEmpty();
                    assertThat(socialFixture.repo.friends(bob)).isEmpty();
                    assertThat(socialFixture.events)
                            .containsExactly(new com.jeeklee.loft.social.application.event.FriendshipEnded(alice, bob));
                    events.publishEvent(event);
                },
                clock,
                socialFixture.social));
        ordered.block(alice, bob);
        assertThat(socialFixture.repo.friends(alice)).isEmpty();
        assertThat(socialFixture.repo.friends(bob)).isEmpty();
        assertThat(socialFixture.events)
                .containsExactly(new com.jeeklee.loft.social.application.event.FriendshipEnded(alice, bob));
        assertThat(events.events()).containsExactly(new UserBlocked(alice, bob));
    }

    @Test
    void blockingDirectlyClosesRequestsInBothDirections() {
        for (boolean reverse : java.util.List.of(false, true)) {
            UserId requester = reverse ? bob : alice;
            UserId addressee = reverse ? alice : bob;
            service.unblock(alice, bob);
            socialFixture.events.clear();
            socialFixture.repo.request(new com.jeeklee.loft.social.domain.model.request.FriendRequest(
                    requester,
                    addressee,
                    com.jeeklee.loft.social.domain.model.request.FriendRequest.Status.PENDING,
                    clock.instant()));
            service.block(alice, bob);
            assertThat(socialFixture.repo.requests(alice)).isEmpty();
            assertThat(socialFixture.events)
                    .containsExactly(new com.jeeklee.loft.social.application.event.FriendRequestClosed(
                            requester,
                            addressee,
                            clock.instant(),
                            com.jeeklee.loft.social.application.event.FriendRequestClosed.Outcome.CANCELLED));
        }
    }

    @Test
    void existingAccountsWithoutOnboardingCanStillBeBlocked() {
        UserId fresh = members.addAccount();
        service.block(alice, fresh);
        assertThat(service.blockedBy(alice))
                .containsExactly(new BlockedMember(fresh.toString(), null, clock.instant()));
    }

    @Test
    void blockStoresTheBlockAndPublishesOnce() {
        service.block(alice, bob);
        service.block(alice, bob);

        assertThat(store.blocks()).containsExactly(Block.restore(alice, bob, clock.instant()));
        assertThat(events.events()).containsExactly(new UserBlocked(alice, bob));
    }

    @Test
    void unblockRemovesAndPublishesOnlyWhenThereWasABlock() {
        service.unblock(alice, bob);
        assertThat(events.events()).isEmpty();

        service.block(alice, bob);
        service.unblock(alice, bob);
        service.unblock(alice, bob);

        assertThat(store.blocks()).isEmpty();
        assertThat(events.events()).containsExactly(new UserBlocked(alice, bob), new UserUnblocked(alice, bob));
    }

    @Test
    void selfAndUnknownTargetsAreRefused() {
        assertCode(() -> service.block(alice, alice), BlockErrorCode.CANNOT_BLOCK_SELF);
        assertCode(() -> service.unblock(alice, alice), BlockErrorCode.CANNOT_BLOCK_SELF);
        assertCode(() -> service.block(alice, new UserId(UUID.randomUUID())), BlockErrorCode.USER_NOT_FOUND);
        members.delete(carol);
        assertCode(() -> service.block(alice, carol), BlockErrorCode.USER_NOT_FOUND);
        assertThat(events.events()).isEmpty();
    }

    @Test
    void unblockingAnUnknownTargetIsANoOp() {
        service.unblock(alice, new UserId(UUID.randomUUID()));

        assertThat(events.events()).isEmpty();
    }

    @Test
    void capIsTwoHundredButReblockingAtTheCapIsFine() {
        for (int i = 0; i < Block.MAX_PER_BLOCKER; i++) {
            service.block(alice, members.add("사람" + i, String.format("%04d", i)));
        }
        UserId first = store.blocks().get(0).blocked();

        assertCode(() -> service.block(alice, bob), BlockErrorCode.BLOCK_LIMIT_REACHED);
        service.block(alice, first); // already blocked: idempotent, no cap check
        service.unblock(alice, first);
        service.block(alice, bob); // room again

        assertThat(store.countByBlocker(alice)).isEqualTo(Block.MAX_PER_BLOCKER);
    }

    @Test
    void listIsNewestFirstWithCurrentNamesAndNullForDeletedAccounts() {
        service.block(alice, bob);
        clock.advance(Duration.ofMinutes(1));
        service.block(alice, carol);
        members.delete(carol);

        assertThat(service.blockedBy(alice))
                .containsExactly(
                        new BlockedMember(carol.toString(), null, Instant.parse("2026-11-05T10:01:00Z")),
                        new BlockedMember(
                                bob.toString(), new Nickname("밥", "0002"), Instant.parse("2026-11-05T10:00:00Z")));
        assertThat(service.blockedBy(bob)).isEmpty();
    }

    @Test
    void blockedIdsOfAreOnlyTheBlocksTheMemberMade() {
        service.block(alice, bob);
        service.block(carol, alice);
        service.block(bob, carol);

        assertThat(service.blockedIdsOf(alice)).containsExactly(bob);
        assertThat(service.blockedIdsOf(carol)).containsExactly(alice);
    }

    @Test
    void forgetDropsBothDirections() {
        service.block(alice, bob);
        service.block(carol, alice);
        service.block(bob, carol);

        assertThat(service.forget(alice)).isEqualTo(2);

        assertThat(store.blocks()).containsExactly(Block.restore(bob, carol, clock.instant()));
    }

    private static void assertCode(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOf(AbstractException.class)
                .extracting(e -> ((AbstractException) e).errorCode())
                .isEqualTo(code);
    }
}
