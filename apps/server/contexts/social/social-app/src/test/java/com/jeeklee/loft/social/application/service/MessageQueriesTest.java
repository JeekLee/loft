package com.jeeklee.loft.social.application.service;

import static com.jeeklee.loft.social.application.service.MessageFixture.assertCode;
import static com.jeeklee.loft.social.domain.exception.MessageErrorCode.*;
import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.shared.exception.TooManyRequestsException;
import com.jeeklee.loft.social.application.dto.ConversationSummary;
import com.jeeklee.loft.social.application.dto.MessageItem;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.social.domain.model.setting.ReceiveSetting;
import java.time.Duration;
import java.util.*;
import org.junit.jupiter.api.Test;

class MessageQueriesTest {
    final MessageFixture f = new MessageFixture();
    final UserId luna = f.user("루나");
    final UserId sol = f.user("솔라");

    @Test
    void conversationsPageNewestFirstWithAnOpaqueCursor() {
        List<String> expected = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            UserId other = f.user("p" + i);
            expected.addFirst(f.send(other, luna, "hi " + i).conversation().id());
            f.clock.advance(Duration.ofSeconds(1));
        }
        var first = f.queries.conversations(luna, null, null);
        assertThat(first.items()).hasSize(20);
        assertThat(first.unreadConversations()).isEqualTo(25);
        assertThat(first.nextBefore())
                .isNotNull()
                .doesNotContain(first.items().getLast().id());
        var second = f.queries.conversations(luna, first.nextBefore(), "20");
        assertThat(second.items()).hasSize(5);
        assertThat(second.nextBefore()).isNull();
        var all = new ArrayList<String>();
        first.items().forEach(s -> all.add(s.id()));
        second.items().forEach(s -> all.add(s.id()));
        assertThat(all).containsExactlyElementsOf(expected);
        assertThat(first.items().getFirst().lastMessage().preview()).isEqualTo("hi 24");
        assertThat(first.items().getFirst().lastMessage().senderIsMe()).isFalse();
        assertThat(first.items().getFirst().unreadCount()).isEqualTo(1);
    }

    @Test
    void badPagingIsMsg010() {
        assertCode(() -> f.queries.conversations(luna, "garbage", null), INVALID_REQUEST);
        assertCode(() -> f.queries.conversations(luna, null, "0"), INVALID_REQUEST);
        assertCode(() -> f.queries.conversations(luna, null, "51"), INVALID_REQUEST);
        assertCode(() -> f.queries.conversations(luna, null, "x"), INVALID_REQUEST);
        var sent = f.send(luna, sol, "hi");
        assertCode(() -> f.queries.thread(luna, sent.conversation().id(), "nope", null), INVALID_REQUEST);
        assertCode(() -> f.queries.thread(luna, sent.conversation().id(), null, "51"), INVALID_REQUEST);
    }

    @Test
    void threadPagesNewestFirstAndShowsTheCounterpartsReadCursor() {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 35; i++) {
            ids.add(f.send(luna, sol, "m" + i).message().id());
            f.clock.advance(Duration.ofSeconds(7)); // under the per-minute rate
        }
        String c = f.store.conversations.keySet().iterator().next().value();
        f.service.read(sol, c, ids.get(9));

        var page = f.queries.thread(luna, c, null, null);
        assertThat(page.items()).hasSize(30);
        assertThat(page.items().getFirst().id()).isEqualTo(ids.getLast());
        assertThat(page.counterpartReadUpTo()).isEqualTo(ids.get(9));
        assertThat(page.conversation().id()).isEqualTo(c);
        var rest = f.queries.thread(luna, c, page.nextBefore(), "30");
        assertThat(rest.items())
                .extracting(MessageItem::id)
                .containsExactlyElementsOf(ids.subList(0, 5).reversed());
        assertThat(rest.nextBefore()).isNull();
    }

    @Test
    void ninetyDayFilterHidesOldMessagesAndConversations() {
        var old = f.send(luna, sol, "old");
        UserId other = f.user("다른");
        f.send(other, luna, "old too");
        f.clock.advance(Duration.ofDays(60));
        f.send(luna, sol, "newer");
        f.clock.advance(Duration.ofDays(31)); // "old" is 91 days old, "newer" 31
        var thread = f.queries.thread(luna, old.conversation().id(), null, null);
        assertThat(thread.items()).extracting(MessageItem::body).containsExactly("newer");
        var list = f.queries.conversations(luna, null, null);
        assertThat(list.items())
                .extracting(ConversationSummary::id)
                .containsExactly(old.conversation().id());
        assertThat(list.unreadConversations()).isZero(); // the 91-day-old unread conversation is gone from view
    }

    @Test
    void nonParticipantsGetNotFound() {
        var sent = f.send(luna, sol, "hi");
        UserId eve = f.user("이브");
        assertCode(() -> f.queries.thread(eve, sent.conversation().id(), null, null), CONVERSATION_NOT_FOUND);
        assertCode(() -> f.queries.thread(eve, UUID.randomUUID().toString(), null, null), CONVERSATION_NOT_FOUND);
    }

    @Test
    void canSendAndRefusalPerCase() {
        var sent = f.send(luna, sol, "hi");
        String c = sent.conversation().id();
        assertThat(summary(sol, c).canSend()).isTrue();
        assertThat(summary(sol, c).refusal()).isNull();
        f.receive(luna, ReceiveSetting.NOBODY);
        assertThat(summary(sol, c).refusal()).isEqualTo("MSG-004");
        assertThat(summary(sol, c).canSend()).isFalse();
        f.receive(luna, ReceiveSetting.FRIENDS);
        assertThat(summary(sol, c).refusal()).isEqualTo("MSG-005");
        f.befriend(luna, sol);
        assertThat(summary(sol, c).refusal()).isNull();
        assertThat(summary(sol, c).counterpart().friend()).isTrue();
        f.block(luna, sol);
        assertThat(summary(sol, c).refusal()).isEqualTo("MSG-004");
        assertThat(summary(luna, c).refusal()).isEqualTo("MSG-006");
        f.blocks.clear();
        f.members.remove(sol);
        var gone = summary(luna, c);
        assertThat(gone.refusal()).isEqualTo("MSG-002");
        assertThat(gone.counterpart().deleted()).isTrue();
        assertThat(gone.counterpart().displayName()).isNull();
    }

    @Test
    void summaryShowsTheQuotaRefusalBeforeTyping() {
        for (int i = 0; i < 20; i++) {
            f.send(luna, f.user("p" + i), "hi");
            f.clock.advance(Duration.ofSeconds(7));
        }
        var with = f.queries.withUser(luna, sol.toString());
        assertThat(with.conversation()).isNull();
        assertThat(with.counterpart().counterpart().displayName()).isEqualTo("솔라");
        assertThat(with.counterpart().counterpart().friend()).isFalse();
        // Ruling R33: the refusal is known before the first message.
        assertThat(with.counterpart().canSend()).isFalse();
        assertThat(with.counterpart().refusal()).isEqualTo("MSG-007");
        assertCode(() -> f.send(luna, sol, "hi"), DAILY_QUOTA);
    }

    @Test
    void withUser() {
        assertThat(f.queries.withUser(luna, sol.toString()).conversation()).isNull();
        var sent = f.send(luna, sol, "hi");
        var with = f.queries.withUser(sol, luna.toString());
        assertThat(with.conversation().id()).isEqualTo(sent.conversation().id());
        assertThat(with.conversation().unreadCount()).isEqualTo(1);
        assertThat(with.counterpart().counterpart().userId()).isEqualTo(luna.value());
        assertThat(with.counterpart().canSend()).isTrue();
        assertThat(with.counterpart().refusal()).isNull();
        assertCode(() -> f.queries.withUser(luna, luna.toString()), SELF);
        assertCode(() -> f.queries.withUser(luna, UUID.randomUUID().toString()), RECIPIENT_NOT_FOUND);
        assertCode(() -> f.queries.withUser(luna, "nope"), INVALID_REQUEST);
    }

    @Test
    void lookupsCarryTheRefusalBeforeTheFirstMessage() {
        String solTag = f.members.get(sol).tag();
        f.receive(sol, ReceiveSetting.NOBODY);
        assertReach(luna, solTag, false, "MSG-004");
        f.receive(sol, ReceiveSetting.FRIENDS);
        assertReach(luna, solTag, false, "MSG-005");
        f.befriend(luna, sol);
        assertReach(luna, solTag, true, null);
        f.block(sol, luna); // they blocked me: never revealed, same as NOBODY
        assertReach(luna, solTag, false, "MSG-004");
        f.block(luna, sol);
        assertReach(luna, solTag, false, "MSG-006");
        assertThat(f.queries.withUser(luna, sol.toString()).conversation()).isNull();
    }

    private void assertReach(UserId viewer, String solTag, boolean canSend, String refusal) {
        var with = f.queries.withUser(viewer, sol.toString()).counterpart();
        var found = f.queries.recipient(viewer, "솔라#" + solTag);
        assertThat(with.canSend()).isEqualTo(canSend);
        assertThat(with.refusal()).isEqualTo(refusal);
        assertThat(found.canSend()).isEqualTo(canSend);
        assertThat(found.refusal()).isEqualTo(refusal);
    }

    @Test
    void recipientLookupIsExactOnlyAndRateLimited() {
        String solTag = f.members.get(sol).tag();
        var found = f.queries.recipient(luna, "솔라#" + solTag);
        assertThat(found.counterpart().userId()).isEqualTo(sol.value());
        assertThat(found.counterpart().deleted()).isFalse();
        assertThat(found.canSend()).isTrue();
        assertCode(() -> f.queries.recipient(luna, "솔#" + solTag), RECIPIENT_NOT_FOUND);
        assertCode(() -> f.queries.recipient(luna, "솔라#" + solTag.substring(0, 3) + "9"), RECIPIENT_NOT_FOUND);
        assertCode(() -> f.queries.recipient(luna, "루나#" + f.members.get(luna).tag()), SELF);
        assertCode(() -> f.queries.recipient(luna, "솔라"), INVALID_REQUEST);
        assertCode(() -> f.queries.recipient(luna, null), INVALID_REQUEST);
        for (int i = 0; i < 24; i++) f.queries.recipient(luna, "솔라#" + solTag);
        assertThatThrownBy(() -> f.queries.recipient(luna, "솔라#" + solTag))
                .isInstanceOf(TooManyRequestsException.class)
                .extracting(e -> ((TooManyRequestsException) e).errorCode())
                .isEqualTo(TOO_FAST);
        f.clock.advance(Duration.ofSeconds(61));
        assertThat(f.queries.recipient(luna, "솔라#" + solTag).counterpart().userId())
                .isEqualTo(sol.value());
    }

    @Test
    void settingsDefaultToEveryone() {
        assertThat(f.settings.get(luna)).isEqualTo(ReceiveSetting.EVERYONE);
        assertThat(f.settings.put(luna, "FRIENDS")).isEqualTo(ReceiveSetting.FRIENDS);
        assertThat(f.settings.get(luna)).isEqualTo(ReceiveSetting.FRIENDS);
        assertCode(() -> f.settings.put(luna, "friends"), INVALID_REQUEST);
        assertCode(() -> f.settings.put(luna, null), INVALID_REQUEST);
    }

    private ConversationSummary summary(UserId viewer, String conversation) {
        return f.queries.thread(viewer, conversation, null, null).conversation();
    }
}
