package com.jeeklee.loft.moderation.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.moderation.application.event.UserBlocked;
import com.jeeklee.loft.moderation.application.event.UserUnblocked;
import com.jeeklee.loft.moderation.application.port.MemberNickname;
import com.jeeklee.loft.moderation.application.support.FakeMembers;
import com.jeeklee.loft.moderation.application.support.InMemoryModeration;
import com.jeeklee.loft.moderation.application.support.MutableClock;
import com.jeeklee.loft.moderation.application.support.RecordingEvents;
import com.jeeklee.loft.moderation.domain.exception.ModerationErrorCode;
import com.jeeklee.loft.moderation.domain.model.Block;
import com.jeeklee.loft.moderation.domain.model.BlockedPair;
import com.jeeklee.loft.moderation.domain.model.MemberId;
import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.shared.exception.ErrorCode;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

class BlockServiceTest {

    private final InMemoryModeration store = new InMemoryModeration();
    private final FakeMembers members = new FakeMembers();
    private final RecordingEvents events = new RecordingEvents();
    private final MutableClock clock = new MutableClock(Instant.parse("2026-11-05T10:00:00Z"));
    private final BlockService service = new BlockService(store, store, members, events, clock);

    private final MemberId alice = members.add("앨리스", "0001");
    private final MemberId bob = members.add("밥", "0002");
    private final MemberId carol = members.add("캐럴", "0003");

    @Test
    void blockStoresTheBlockAndPublishesOnce() {
        service.block(alice, bob);
        service.block(alice, bob);

        assertThat(store.blocks()).containsExactly(Block.restore(alice, bob, clock.instant()));
        assertThat(events.events()).containsExactly(new UserBlocked(alice, bob));
        assertThat(store.locks()).contains(alice);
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
        assertCode(() -> service.block(alice, alice), ModerationErrorCode.CANNOT_BLOCK_SELF);
        assertCode(() -> service.unblock(alice, alice), ModerationErrorCode.CANNOT_BLOCK_SELF);
        assertCode(() -> service.block(alice, MemberId.of(UUID.randomUUID())), ModerationErrorCode.USER_NOT_FOUND);
        members.delete(carol);
        assertCode(() -> service.block(alice, carol), ModerationErrorCode.USER_NOT_FOUND);
        assertThat(events.events()).isEmpty();
    }

    @Test
    void unblockingAnUnknownTargetIsANoOp() {
        service.unblock(alice, MemberId.of(UUID.randomUUID()));

        assertThat(events.events()).isEmpty();
    }

    @Test
    void capIsTwoHundredButReblockingAtTheCapIsFine() {
        for (int i = 0; i < Block.MAX_PER_BLOCKER; i++) {
            service.block(alice, members.add("사람" + i, String.format("%04d", i)));
        }
        MemberId first = store.blocks().get(0).blocked();

        assertCode(() -> service.block(alice, bob), ModerationErrorCode.BLOCK_LIMIT_REACHED);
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
                        new BlockedMember(carol, null, Instant.parse("2026-11-05T10:01:00Z")),
                        new BlockedMember(bob, new MemberNickname("밥", "0002"), Instant.parse("2026-11-05T10:00:00Z")));
        assertThat(service.blockedBy(bob)).isEmpty();
    }

    @Test
    void pairsInvolvingCoverBothDirections() {
        service.block(alice, bob);
        service.block(carol, alice);
        service.block(bob, carol);

        assertThat(service.pairsInvolving(alice))
                .containsExactlyInAnyOrder(BlockedPair.of(alice, bob), BlockedPair.of(alice, carol));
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
    void mutualBlocksAreOnePair() {
        service.block(alice, bob);
        service.block(bob, alice);

        assertThat(service.pairsInvolving(alice)).containsExactly(BlockedPair.of(alice, bob));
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
