package com.jeeklee.loft.message.application.service;

import com.jeeklee.loft.message.domain.model.common.UserId;
import com.jeeklee.loft.message.domain.model.conversation.ConversationId;
import com.jeeklee.loft.message.domain.model.conversation.ConversationPair;
import com.jeeklee.loft.message.domain.model.message.Message;
import com.jeeklee.loft.message.domain.model.message.MessageId;
import com.jeeklee.loft.message.domain.model.setting.ReceiveSetting;

import static com.jeeklee.loft.message.application.service.MessageFixture.assertCode;
import static com.jeeklee.loft.message.domain.exception.MessageErrorCode.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.message.application.event.*;
import com.jeeklee.loft.shared.exception.TooManyRequestsException;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MessageServiceTest {
    final MessageFixture f = new MessageFixture();
    final UserId luna = f.user("루나");
    final UserId sol = f.user("솔라");

    @Test
    void firstSendCreatesTheConversationStoresAndPublishesOnce() {
        var sent = f.send(luna, sol, "안녕\n반가워");

        assertThat(sent.message().body()).isEqualTo("안녕\n반가워");
        assertThat(sent.message().senderId()).isEqualTo(luna.value());
        assertThat(sent.conversation().counterpart().userId()).isEqualTo(sol.value());
        assertThat(sent.conversation().counterpart().displayName()).isEqualTo("솔라");
        assertThat(sent.conversation().lastMessage().senderIsMe()).isTrue();
        assertThat(sent.conversation().unreadCount()).isZero();
        assertThat(sent.conversation().canSend()).isTrue();
        assertThat(f.store.conversations).hasSize(1);
        var conversation = f.store.conversations.values().iterator().next();
        assertThat(conversation.initiator()).isEqualTo(luna);
        assertThat(f.store.participant(conversation.id(), sol).orElseThrow().unreadCount())
                .isEqualTo(1);
        assertThat(f.store.participant(conversation.id(), luna).orElseThrow().hasSent())
                .isTrue();
        assertThat(f.events)
                .singleElement()
                .isEqualTo(new MessageSent(
                        sent.message().id(),
                        conversation.id().value(),
                        luna.value(),
                        sol.value(),
                        "안녕 반가워",
                        f.clock.now));
        verify(f.changes).sent(conversation.id(), new MessageId(sent.message().id()));
    }

    @Test
    void theSameClientIdReturnsTheStoredMessageWithoutANewEventOrPush() {
        String clientId = UUID.randomUUID().toString();
        var first = f.service.send(luna, sol.toString(), "한 번", clientId);
        f.clock.advance(Duration.ofSeconds(1));
        var again = f.service.send(luna, sol.toString(), "한 번", clientId);

        assertThat(again.message()).isEqualTo(first.message());
        assertThat(f.store.messages).hasSize(1);
        assertThat(f.events).hasSize(1);
        verify(f.changes, times(1)).sent(any(), any());
        // Even once the recipient stops receiving, a retry of a stored send is answered, not refused.
        f.block(sol, luna);
        assertThat(f.service.send(luna, sol.toString(), "한 번", clientId).message())
                .isEqualTo(first.message());
    }

    @Test
    void aReusedClientIdForAnotherRecipientOrBodyIsAConflict() {
        String clientId = UUID.randomUUID().toString();
        f.service.send(luna, sol.toString(), "한 번", clientId);
        UserId other = f.user("다른");
        assertCode(() -> f.service.send(luna, other.toString(), "한 번", clientId), CLIENT_ID_REUSED);
        assertCode(() -> f.service.send(luna, sol.toString(), "다른 글", clientId), CLIENT_ID_REUSED);
        // the same text after normalisation (a stripped control character) is the same message
        assertThat(f.service
                        .send(luna, sol.toString(), "한\u0000 번", clientId)
                        .message()
                        .body())
                .isEqualTo("한 번");
        assertThat(f.store.messages).hasSize(1);
    }

    @Test
    void everySendRequestSpendsTheCoarseBudget() {
        // Ruling R28: 60 requests per minute whatever the outcome (refusals and replays included).
        for (int i = 0; i < 60; i++) assertCode(() -> f.send(luna, sol, " "), INVALID_BODY);
        assertThatThrownBy(() -> f.send(luna, sol, "hi"))
                .isInstanceOf(TooManyRequestsException.class)
                .extracting(e -> ((TooManyRequestsException) e).errorCode())
                .isEqualTo(TOO_FAST);
        f.clock.advance(Duration.ofSeconds(60));
        f.send(luna, sol, "hi");
    }

    @Test
    void aDeletedSendersRequestIsRefusedAfterTheLocks() {
        f.members.remove(luna);
        assertThatThrownBy(() -> f.send(luna, sol, "hi"))
                .isInstanceOf(com.jeeklee.loft.shared.exception.AbstractException.class)
                .extracting(e -> ((com.jeeklee.loft.shared.exception.AbstractException) e).errorCode())
                .isEqualTo(com.jeeklee.loft.shared.exception.CommonErrorCode.UNAUTHENTICATED);
        assertThat(f.store.messages).isEmpty();
    }

    @Test
    void sendLocksBothPeopleTogether() {
        // The repository orders the locks (by lock key, ADR-0030); the service always asks for both people at once.
        f.send(luna, sol, "hi");
        f.send(sol, luna, "hello");
        assertThat(f.store.locks).containsExactly(java.util.Set.of(luna, sol), java.util.Set.of(luna, sol));
    }

    @Test
    void consecutiveIdsFollowSendOrderWithinOneMillisecond() {
        var a = f.send(luna, sol, "1");
        var b = f.send(luna, sol, "2");
        assertThat(b.message().createdAt()).isEqualTo(a.message().createdAt());
        assertThat(new MessageId(b.message().id())
                        .isAfter(new MessageId(a.message().id())))
                .isTrue();
    }

    @Test
    void eachRefusalInRulingOrder() {
        UserId ghost = new UserId(UUID.randomUUID());
        assertCode(() -> f.send(luna, sol, " \n "), INVALID_BODY);
        assertCode(() -> f.send(luna, sol, "가".repeat(501)), INVALID_BODY);
        assertCode(() -> f.send(luna, ghost, "hi"), RECIPIENT_NOT_FOUND);
        assertCode(() -> f.send(luna, luna, "hi"), SELF);
        f.block(luna, sol);
        assertCode(() -> f.send(luna, sol, "hi"), YOU_BLOCKED);
        f.blocks.clear();
        f.block(sol, luna);
        assertCode(() -> f.send(luna, sol, "hi"), NOT_RECEIVING);
        f.blocks.clear();
        f.receive(sol, ReceiveSetting.NOBODY);
        assertCode(() -> f.send(luna, sol, "hi"), NOT_RECEIVING);
        f.receive(sol, ReceiveSetting.FRIENDS);
        assertCode(() -> f.send(luna, sol, "hi"), FRIENDS_ONLY);
        f.befriend(luna, sol);
        assertThat(f.send(luna, sol, "hi").message().body()).isEqualTo("hi");
        assertThat(f.store.messages).hasSize(1);
        assertThat(f.events).hasSize(1);
    }

    @Test
    void malformedIdsAreBadRequests() {
        assertCode(() -> f.service.send(luna, "nope", "hi", UUID.randomUUID().toString()), INVALID_REQUEST);
        assertCode(() -> f.service.send(luna, sol.toString(), "hi", "nope"), INVALID_REQUEST);
        assertCode(() -> f.service.send(luna, sol.toString(), "hi", null), INVALID_REQUEST);
    }

    @Test
    void anExistingConversationFollowsTheCurrentSettingAndBlocks() {
        f.send(luna, sol, "hi");
        f.send(sol, luna, "hello");
        f.receive(luna, ReceiveSetting.NOBODY);
        assertCode(() -> f.send(sol, luna, "reply"), NOT_RECEIVING);
        f.receive(luna, ReceiveSetting.EVERYONE);
        f.block(luna, sol);
        assertCode(() -> f.send(sol, luna, "reply"), NOT_RECEIVING);
        assertCode(() -> f.send(luna, sol, "reply"), YOU_BLOCKED);
    }

    @Test
    void dailyQuotaCountsDistinctUnansweredNonFriendConversations() {
        var people = new java.util.ArrayList<UserId>();
        for (int i = 0; i < 21; i++) people.add(f.user("p" + i));
        for (int i = 0; i < 20; i++) {
            f.send(luna, people.get(i), "hi");
            f.clock.advance(Duration.ofSeconds(7)); // stay under the per-minute rate
        }
        assertCode(() -> f.send(luna, people.get(20), "hi"), DAILY_QUOTA);
        // Several messages to one unanswered person count once.
        f.send(luna, people.get(0), "again");
        // A friend never counts.
        UserId friend = f.user("친구");
        f.befriend(luna, friend);
        f.send(luna, friend, "hi");
        assertThat(f.store.messages.values().stream()
                        .filter(m -> m.senderId().equals(luna)
                                && m.conversationId()
                                        .equals(f.store
                                                .conversationBetween(ConversationPair.of(luna, friend))
                                                .orElseThrow()
                                                .id())))
                .allMatch(m -> !m.countsTowardQuota());
        // The window rolls: 24 h after the first counting message, one slot frees up.
        // The window rolls: once the first two counted conversations are older than 24 h, one slot is free (the
        // first person's conversation stays counted through "again").
        f.clock.advance(Duration.ofHours(24).minusSeconds(140).plusSeconds(8));
        f.send(luna, people.get(20), "now");
        assertThat(f.store.messages.values().stream().filter(Message::countsTowardQuota))
                .hasSize(22);
    }

    @Test
    void anAnsweredConversationStopsCounting() {
        UserId stranger = f.user("낯선이");
        f.send(luna, stranger, "hi");
        f.send(stranger, luna, "hi back");
        f.send(luna, stranger, "great");
        var counting = f.store.messages.values().stream()
                .filter(m -> m.senderId().equals(luna))
                .map(Message::countsTowardQuota)
                .toList();
        assertThat(counting).containsExactly(true, false);
        // the stranger answered a conversation it did not start: its reply counts toward its own quota? No — luna
        // had sent, so for the stranger luna "answered" already.
        assertThat(f.store.messages.values().stream().filter(m -> m.senderId().equals(stranger)))
                .allMatch(m -> !m.countsTowardQuota());
    }

    @Test
    void aFriendAtSendTimeIsRecordedAsNotCounting() {
        f.befriend(luna, sol);
        f.send(luna, sol, "hi");
        f.friendships.clear();
        f.send(luna, sol, "still hi");
        assertThat(f.store.messages.values().stream().map(Message::countsTowardQuota))
                .containsExactly(false, true);
    }

    @Test
    void tenPerRollingMinuteThenRetryAfter() {
        for (int i = 0; i < 10; i++) {
            f.send(luna, sol, "m" + i);
            f.clock.advance(Duration.ofSeconds(1));
        }
        assertThatThrownBy(() -> f.send(luna, sol, "too fast"))
                .isInstanceOf(TooManyRequestsException.class)
                .satisfies(e -> {
                    var t = (TooManyRequestsException) e;
                    assertThat(t.errorCode()).isEqualTo(TOO_FAST);
                    assertThat(t.retryAfter()).contains(Duration.ofSeconds(50));
                });
        // refused sends do not use up the budget of others
        f.send(sol, luna, "my own budget");
        f.clock.advance(Duration.ofSeconds(50));
        f.send(luna, sol, "ok again");
    }

    @Test
    void readUpToIsMonotonicAndRecountsExactly() {
        var m1 = f.send(sol, luna, "1");
        var m2 = f.send(sol, luna, "2");
        var m3 = f.send(sol, luna, "3");
        f.send(luna, sol, "mine"); // my own messages never count as unread for me
        String c = m1.conversation().id();
        f.events.clear();

        var r2 = f.service.read(luna, c, m2.message().id());
        assertThat(r2.conversation().unreadCount()).isEqualTo(1);
        assertThat(r2.unreadConversations()).isEqualTo(1);
        var back = f.service.read(luna, c, m1.message().id());
        assertThat(back.conversation().unreadCount()).isEqualTo(1);
        assertThat(f.store
                        .participant(new ConversationId(c), luna)
                        .orElseThrow()
                        .lastReadMessageId()
                        .value())
                .isEqualTo(m2.message().id());
        var r3 = f.service.read(luna, c, m3.message().id());
        assertThat(r3.conversation().unreadCount()).isZero();
        assertThat(r3.unreadConversations()).isZero();

        assertThat(f.events)
                .containsExactly(
                        new ConversationRead(
                                c, luna.value(), sol.value(), m2.message().id(), false),
                        new ConversationRead(
                                c, luna.value(), sol.value(), m2.message().id(), false),
                        new ConversationRead(
                                c, luna.value(), sol.value(), m3.message().id(), true));
        // pushes only for real changes (the backwards read changed nothing)
        verify(f.changes, times(2)).read(new ConversationId(c));
    }

    @Test
    void readingSomeoneElsesConversationIsNotFound() {
        var sent = f.send(luna, sol, "hi");
        UserId eve = f.user("이브");
        assertCode(
                () -> f.service.read(
                        eve, sent.conversation().id(), sent.message().id()),
                CONVERSATION_NOT_FOUND);
        assertCode(
                () -> f.service.read(
                        eve, UUID.randomUUID().toString(), sent.message().id()),
                CONVERSATION_NOT_FOUND);
        assertCode(() -> f.service.read(eve, "nope", sent.message().id()), CONVERSATION_NOT_FOUND);
        var other = f.send(luna, eve, "hi eve");
        assertCode(
                () -> f.service.read(
                        sol, sent.conversation().id(), other.message().id()),
                INVALID_REQUEST);
        assertCode(() -> f.service.read(sol, sent.conversation().id(), "nope"), INVALID_REQUEST);
    }
}
