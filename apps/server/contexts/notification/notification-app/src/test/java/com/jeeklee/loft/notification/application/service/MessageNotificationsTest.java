package com.jeeklee.loft.notification.application.service;

import com.jeeklee.loft.notification.domain.model.common.UserId;
import com.jeeklee.loft.notification.domain.model.notification.Notification;
import com.jeeklee.loft.notification.domain.model.notification.NotificationId;
import com.jeeklee.loft.notification.domain.model.notification.NotificationKind;
import com.jeeklee.loft.notification.domain.model.notification.NotificationPayload;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.*;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** M22 R15 with a fake clock: one unread item per (recipient, sender), its collapse, and the conversation read sync. */
class MessageNotificationsTest {
    static final UUID LUNA = new UUID(0, 1), SOL = new UUID(0, 2), EVE = new UUID(0, 3);
    static final String CONV = "0190a000-0000-7000-8000-0000000000c1";
    static final String M1 = "0190a000-0000-7000-8000-000000000001",
            M2 = "0190a000-0000-7000-8000-000000000002",
            M3 = "0190a000-0000-7000-8000-000000000003";

    final FriendPerformAlertsTest.MutableClock clock =
            new FriendPerformAlertsTest.MutableClock(Instant.parse("2026-11-16T10:00:00Z"));
    final FriendPerformAlertsTest.Memory repository = new FriendPerformAlertsTest.Memory();
    final NotificationChanges changes = mock(NotificationChanges.class);
    final Map<UUID, List<String>> pushed = new HashMap<>();
    MessageNotifications notifications;

    @BeforeEach
    void wire() {
        doAnswer(call -> {
                    pushed.computeIfAbsent(call.getArgument(0), k -> new ArrayList<>())
                            .addAll(call.<Collection<String>>getArgument(1));
                    return null;
                })
                .when(changes)
                .changed(any(), any());
        notifications = new MessageNotifications(repository, changes, clock);
    }

    List<Notification> inbox(UUID recipient) {
        return repository.rows.stream()
                .filter(n -> n.recipient().value().equals(recipient))
                .toList();
    }

    static NotificationPayload.Message message(Notification n) {
        return (NotificationPayload.Message) n.payload();
    }

    void send(UUID from, UUID to, String id, String preview) {
        notifications.received(to, from, CONV, id, preview, clock.instant());
    }

    @Test
    void takedownRedactsOnlyMatchingLatestPreviewsKeepsCountAndReadStateAndPushesOnce() {
        send(LUNA, SOL, M1, "이벤트 초대: 공연");
        send(LUNA, SOL, M2, "이벤트 초대: 음악");
        send(LUNA, EVE, M3, "이벤트 초대: 공연");
        repository.rows.replaceAll(n -> n.recipient().value().equals(EVE) ? n.markRead(clock.instant()) : n);
        pushed.clear();
        notifications.redactPreviews(List.of(M1, M3), List.of(SOL, EVE), "이벤트 초대");
        assertThat(message(inbox(SOL).getFirst()).preview()).isEqualTo("이벤트 초대: 음악");
        var item = inbox(EVE).getFirst();
        assertThat(message(item).preview()).isEqualTo("이벤트 초대");
        assertThat(message(item).count()).isOne();
        assertThat(item.readAt()).isNotNull();
        assertThat(pushed).containsOnlyKeys(EVE);
        assertThat(pushed.get(EVE)).containsExactly(item.id().value());
        pushed.clear();
        notifications.redactPreviews(List.of(M1, M3), List.of(SOL, EVE), "이벤트 초대");
        assertThat(pushed).isEmpty();
        notifications.redactPreviews(List.of(M2), List.of(SOL), "이벤트 초대");
        assertThat(message(inbox(SOL).getFirst()).count()).isEqualTo(2);
        assertThat(message(inbox(SOL).getFirst()).preview()).isEqualTo("이벤트 초대");
    }

    @Test
    void theFirstMessageCreatesAnUnreadItemAtTheMessageTime() {
        Instant sentAt = clock.instant().minusMillis(5);
        notifications.received(SOL, LUNA, CONV, M1, "안녕", sentAt);
        var item = inbox(SOL).getFirst();
        assertThat(inbox(SOL)).hasSize(1);
        assertThat(item.kind()).isEqualTo(NotificationKind.MESSAGE_RECEIVED);
        assertThat(item.actor()).isEqualTo(new UserId(LUNA));
        assertThat(item.dedupeKey()).isEqualTo("message:" + M1);
        assertThat(item.createdAt()).isEqualTo(sentAt);
        assertThat(item.readAt()).isNull();
        assertThat(message(item)).isEqualTo(new NotificationPayload.Message(CONV, 1, "안녕", M1));
        assertThat(pushed.get(SOL)).containsExactly(item.id().value());
        assertThat(pushed).doesNotContainKey(LUNA);
    }

    @Test
    void moreMessagesFromTheSameSenderCollapseIntoOneItemWithTheLatestPreviewAndTime() {
        send(LUNA, SOL, M1, "하나");
        clock.advance(Duration.ofMinutes(1));
        send(LUNA, SOL, M2, "둘");
        clock.advance(Duration.ofMinutes(2));
        send(LUNA, SOL, M3, "셋");
        var item = inbox(SOL).getFirst();
        assertThat(inbox(SOL)).hasSize(1);
        assertThat(message(item)).isEqualTo(new NotificationPayload.Message(CONV, 3, "셋", M3));
        assertThat(item.createdAt()).as("bumped to the latest message").isEqualTo(clock.instant());
        assertThat(item.dedupeKey()).isEqualTo("message:" + M1);
        assertThat(pushed.get(SOL))
                .as("one push per send, always the same item")
                .containsExactly(item.id().value(), item.id().value(), item.id().value());
    }

    @Test
    void anotherSenderGetsItsOwnItem() {
        send(LUNA, SOL, M1, "루나");
        send(EVE, SOL, M2, "이브");
        assertThat(inbox(SOL))
                .hasSize(2)
                .allSatisfy(n -> assertThat(message(n).count()).isEqualTo(1));
    }

    @Test
    void afterTheItemWasReadTheNextMessageStartsANewRow() {
        send(LUNA, SOL, M1, "하나");
        var first = inbox(SOL).getFirst();
        repository.rows.replaceAll(n -> n.markRead(clock.instant()));
        clock.advance(Duration.ofMinutes(1));
        send(LUNA, SOL, M2, "둘");
        assertThat(inbox(SOL)).hasSize(2);
        var fresh =
                inbox(SOL).stream().filter(n -> n.readAt() == null).findFirst().orElseThrow();
        assertThat(fresh.id()).isNotEqualTo(first.id());
        assertThat(message(fresh)).isEqualTo(new NotificationPayload.Message(CONV, 1, "둘", M2));
    }

    @Test
    void losingTheInsertRaceCollapsesIntoTheItemTheOtherSendCreated() {
        // A concurrent send from the same sender committed its insert between our lookup and our insert.
        repository.beforeNextMessageInsert = () -> repository.rows.add(new Notification(
                new NotificationId("0190a000-0000-7000-8000-0000000000aa"),
                new UserId(SOL),
                NotificationKind.MESSAGE_RECEIVED,
                new UserId(LUNA),
                new NotificationPayload.Message(CONV, 1, "하나", M1),
                "message:" + M1,
                clock.instant(),
                null));
        clock.advance(Duration.ofSeconds(1));
        send(LUNA, SOL, M2, "둘");
        assertThat(inbox(SOL)).singleElement().satisfies(n -> {
            assertThat(n.id().value()).isEqualTo("0190a000-0000-7000-8000-0000000000aa");
            assertThat(message(n)).isEqualTo(new NotificationPayload.Message(CONV, 2, "둘", M2));
        });
        assertThat(pushed.get(SOL)).containsExactly("0190a000-0000-7000-8000-0000000000aa");
    }

    @Test
    void anUnreadItemOlderThanTheThirtyDayInboxDoesNotSwallowTheNewMessage() {
        send(LUNA, SOL, M1, "옛날");
        clock.advance(Duration.ofDays(30));
        send(LUNA, SOL, M2, "새로");
        assertThat(inbox(SOL)).hasSize(2);
        assertThat(inbox(SOL).stream().filter(n -> n.readAt() == null))
                .singleElement()
                .satisfies(n -> assertThat(message(n)).isEqualTo(new NotificationPayload.Message(CONV, 1, "새로", M2)));
    }

    @Test
    void readingTheConversationToTheLatestMarksThatSendersItemReadAndPushesOnce() {
        send(LUNA, SOL, M1, "루나");
        send(EVE, SOL, M2, "이브");
        var lunas = inbox(SOL).stream()
                .filter(n -> Objects.equals(n.actor(), new UserId(LUNA)))
                .findFirst()
                .orElseThrow();
        pushed.clear();
        notifications.conversationRead(SOL, LUNA);
        assertThat(inbox(SOL)).allSatisfy(n -> assertThat(n.readAt() != null).isEqualTo(n.id().equals(lunas.id())));
        assertThat(pushed.get(SOL)).containsExactly(lunas.id().value());
        pushed.clear();
        notifications.conversationRead(SOL, LUNA);
        assertThat(pushed).as("nothing left to read: no push").isEmpty();
    }

    @Test
    void forgettingAUsersMessagesDeletesTheirInboxAndBlanksTheirPreviewsElsewhere() {
        send(LUNA, SOL, M1, "루나가 솔라에게");
        send(SOL, LUNA, M2, "솔라가 루나에게");
        send(EVE, SOL, M3, "이브가 솔라에게");
        pushed.clear();
        notifications.messagesForgotten(LUNA);
        assertThat(inbox(LUNA)).as("the deleted user's own inbox goes").isEmpty();
        var lunas = inbox(SOL).stream()
                .filter(n -> Objects.equals(n.actor(), new UserId(LUNA)))
                .findFirst()
                .orElseThrow();
        assertThat(message(lunas)).isEqualTo(new NotificationPayload.Message(CONV, 1, "", M1));
        assertThat(inbox(SOL).stream().filter(n -> Objects.equals(n.actor(), new UserId(EVE))))
                .singleElement()
                .satisfies(n -> assertThat(message(n).preview()).isEqualTo("이브가 솔라에게"));
        assertThat(pushed).containsOnlyKeys(SOL);
        assertThat(pushed.get(SOL)).containsExactly(lunas.id().value());
        pushed.clear();
        notifications.messagesForgotten(LUNA);
        assertThat(pushed).as("idempotent").isEmpty();
    }
}
