package com.jeeklee.loft.social.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.social.application.event.MessageSent;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.social.domain.model.message.MessageKind;
import com.jeeklee.loft.social.domain.model.setting.ReceiveSetting;
import java.time.Duration;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

class StudioEventInvitationsTest {
    final MessageFixture f = new MessageFixture();
    final UserId owner = f.user("주인");
    final UserId friend = f.user("친구");
    final PlatformTransactionManager manager = mock(PlatformTransactionManager.class);
    final StudioEventInvitations invitations = new StudioEventInvitations(
            f.store,
            f.store,
            f.changes,
            f.publisher,
            org.mockito.Mockito.mock(com.jeeklee.loft.social.application.port.IntegrationEvents.class),
            TransactionalSteps.proxy(
                    new StudioEventInvitationTransactions(
                            f.store,
                            f.store,
                            f.memberPort,
                            f.friendPort,
                            f.blockPort,
                            f.changes,
                            f.ids,
                            f.publisher,
                            org.mockito.Mockito.mock(com.jeeklee.loft.social.application.port.IntegrationEvents.class),
                            f.clock),
                    manager));

    StudioEventInvitationsTest() {
        when(manager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        f.befriend(owner, friend);
    }

    int send(String gathering, UserId... recipients) {
        return invitations.send(
                owner.value(),
                gathering,
                "공연",
                Arrays.stream(recipients).map(UserId::value).toList());
    }

    @Test
    void invitationBodyKeepsTheAlreadyValidatedGatheringTitleExactly() {
        String title = "공연\u3164\u202e";
        assertThat(invitations.send(owner.value(), "g", title, List.of(friend.value())))
                .isOne();
        assertThat(f.store.messages.values()).singleElement().satisfies(m -> {
            assertThat(m.body().value()).isEqualTo(title);
            assertThat(m.preview()).isEqualTo("이벤트 초대: " + title);
        });
    }

    @Test
    void deliveryUsesExistingOrNewConversationAndPublishesOncePerRecipient() {
        var old = f.send(friend, owner, "안녕").conversation().id();
        var other = f.user("둘째");
        f.befriend(owner, other);
        assertThat(send("g", friend, other, friend)).isEqualTo(2);
        var invites = f.store.messages.values().stream()
                .filter(m -> m.kind() == MessageKind.GATHERING_INVITE)
                .toList();
        assertThat(invites)
                .hasSize(2)
                .allMatch(m -> !m.countsTowardQuota() && m.gatheringId().equals("g"));
        assertThat(invites).anyMatch(m -> m.conversationId().value().equals(old));
        assertThat(f.events.stream()
                        .filter(e -> e instanceof MessageSent s && s.preview().equals("이벤트 초대: 공연")))
                .hasSize(2);
        invites.forEach(m -> {
            assertThat(f.store
                            .participant(m.conversationId(), owner)
                            .orElseThrow()
                            .hasSent())
                    .isTrue();
            verify(f.changes).sent(m.conversationId(), m.id());
        });
        assertThat(send("g", friend, other)).isZero();
    }

    @Test
    void skipsMissingDeletedBlockedBothDirectionsAndReceiveSettings() {
        var missing = new UserId(UUID.randomUUID());
        assertThat(send("g", missing)).isZero();
        f.members.remove(friend);
        assertThat(send("g", friend)).isZero();
        f.members.put(friend, new com.jeeklee.loft.social.application.port.SocialMembers.Nickname("친구", "1234"));
        f.block(owner, friend);
        assertThat(send("g", friend)).isZero();
        f.blocks.clear();
        f.block(friend, owner);
        assertThat(send("g", friend)).isZero();
        f.blocks.clear();
        f.receive(friend, ReceiveSetting.NOBODY);
        assertThat(send("g", friend)).isZero();
        f.receive(friend, ReceiveSetting.FRIENDS);
        f.friendships.clear();
        assertThat(send("g", friend)).isZero();
        f.befriend(owner, friend);
        assertThat(send("g", friend)).isOne();
        assertThat(f.store.conversations).hasSize(1);
    }

    @Test
    void rollingCapAndPermanentGatheringIdempotencyUseTheInjectedClock() {
        assertThat(send("g", friend)).isOne();
        f.clock.advance(Duration.ofHours(24).minusMillis(1));
        assertThat(send("g2", friend)).isZero();
        f.clock.advance(Duration.ofMillis(1));
        assertThat(send("g", friend)).isZero();
        assertThat(send("g2", friend)).isOne();
        assertThat(f.store.messages).hasSize(2);
    }

    @Test
    void invitationsSpendNeitherRequestNorSendBudgetAndNoStrangerQuota() {
        for (int i = 0; i < 61; i++) {
            var recipient = f.user("친구" + i);
            f.befriend(owner, recipient);
            assertThat(send("g", recipient)).isOne();
        }
        assertThat(f.store.countedConversations(owner, f.clock.instant().minus(Duration.ofDays(1))))
                .isZero();
        for (int i = 0; i < 10; i++) f.send(owner, friend, "답장");
        assertThat(f.events).hasSize(71);
    }

    @Test
    void redactionKeepsTheCardAndNeutralizesSummaryWithoutResending() {
        send("g", friend);
        invitations.redact("g");
        var m = f.store.messages.values().iterator().next();
        assertThat(m.body().value()).isEmpty();
        assertThat(m.preview()).isEqualTo("이벤트 초대");
        assertThat(m.kind()).isEqualTo(MessageKind.GATHERING_INVITE);
        assertThat(f.events).hasSize(2);
        assertThat(f.events.getLast()).isInstanceOf(com.jeeklee.loft.social.application.event.MessagesRedacted.class);
        verify(f.changes).redacted(m.conversationId(), m.id());
    }
}
