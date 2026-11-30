package com.jeeklee.loft.notification.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.notification.domain.model.notification.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

/** Permanent reproduction of the review probe, comparing the original producer-tx implementation to delivery. */
class DelayedInboxReadEquivalenceTest {
    final UUID sender = new UUID(0, 1), recipient = new UUID(0, 2);
    final Instant t = Instant.parse("2026-11-29T00:00:00Z");
    final FriendPerformAlertsTest.Memory base = new FriendPerformAlertsTest.Memory();
    final BusinessNotificationsTest head = new BusinessNotificationsTest();
    final NotificationChanges changes = mock(NotificationChanges.class);

    BeforeOutboxMessageNotifications original(Instant at) {
        return new BeforeOutboxMessageNotifications(base, changes, Clock.fixed(at, ZoneOffset.UTC));
    }

    List<String> snapshot(List<Notification> rows) {
        return rows.stream()
                .map(n -> n.recipient() + "|" + n.kind() + "|" + n.actor() + "|" + n.payload() + "|" + n.dedupeKey()
                        + "|" + n.createdAt() + "|" + n.readAt())
                .toList();
    }

    void initial() {
        original(t).received(recipient, sender, "c", "m1", "first", t);
        head.app.sent(recipient, sender, "c", "m1", "first", t, t);
    }

    void readOriginalIds(Instant at) {
        base.markRead(recipient, List.of(base.rows.getFirst().id().value()), at);
        head.repository.markRead(
                recipient, List.of(head.repository.rows.getFirst().id().value()), at);
    }

    void committedSecondSend() {
        original(t.plusSeconds(1)).received(recipient, sender, "c", "m2", "second", t.plusSeconds(1));
    }

    void deliverSecondSend() {
        head.app.sent(recipient, sender, "c", "m2", "second", t.plusSeconds(1), t.plusSeconds(1));
    }

    @Test
    void delayedCommittedSendCrossingExplicitIdReadMatchesBaseAndNeverBecomesUnread() {
        initial();
        committedSecondSend();
        readOriginalIds(t.plusSeconds(2));
        String id = head.repository.rows.getFirst().id().value();
        clearInvocations(head.changes);
        deliverSecondSend();
        assertThat(snapshot(head.repository.rows)).isEqualTo(snapshot(base.rows));
        assertThat(head.repository.rows).singleElement().satisfies(n -> {
            assertThat(n.id().value()).isEqualTo(id);
            assertThat(((NotificationPayload.Message) n.payload()).count()).isEqualTo(2);
            assertThat(n.readAt()).isEqualTo(t.plusSeconds(2));
        });
        verify(head.changes).changed(recipient, List.of(id));
        assertThat(head.repository.rows.stream().filter(n -> n.readAt() == null))
                .isEmpty();
    }

    @Test
    void reorderedDeliveryMergesIntoTheReadGenerationEvenWhenANewerUnreadGenerationExists() {
        initial();
        committedSecondSend();
        readOriginalIds(t.plusSeconds(2));
        // Intentionally exercise the application against reordered sends as well as the delivery-layer FIFO.
        original(t.plusSeconds(3)).received(recipient, sender, "c", "m3", "third", t.plusSeconds(3));
        head.app.sent(recipient, sender, "c", "m3", "third", t.plusSeconds(3), t.plusSeconds(3));
        deliverSecondSend();
        assertThat(snapshot(head.repository.rows)).isEqualTo(snapshot(base.rows));
        assertThat(head.repository.rows).hasSize(2);
        assertThat(((NotificationPayload.Message)
                                head.repository.rows.getFirst().payload())
                        .count())
                .isEqualTo(2);
        assertThat(head.repository.rows.getFirst().readAt()).isNotNull();
        assertThat(((NotificationPayload.Message) head.repository.rows.getLast().payload()).count())
                .isOne();
        assertThat(head.repository.rows.getLast().readAt()).isNull();
    }

    @Test
    void repeatedReadOfOldIdDoesNotConsumeASendThatReallyHappenedAfterItsFirstRead() {
        initial();
        readOriginalIds(t.plusSeconds(2));
        original(t.plusSeconds(3)).received(recipient, sender, "c", "m3", "third", t.plusSeconds(3));
        readOriginalIds(t.plusSeconds(4)); // the first read_at is immutable, just as on base
        head.app.sent(recipient, sender, "c", "m3", "third", t.plusSeconds(3), t.plusSeconds(3));
        assertThat(snapshot(head.repository.rows)).isEqualTo(snapshot(base.rows));
        assertThat(head.repository.rows).hasSize(2);
        assertThat(head.repository.rows.getLast().readAt()).isNull();
    }

    @Test
    void earlierDurableConversationReadOvertakenByExplicitReadStillSeparatesTheNextSend() {
        initial();
        original(t.plusSeconds(1)).conversationRead(recipient, sender);
        original(t.plusSeconds(2)).received(recipient, sender, "c", "m2", "second", t.plusSeconds(2));
        readOriginalIds(t.plusSeconds(3));
        // The durable conversation read is still queued when the explicit old-ID read runs.
        head.app.read(recipient, sender, true, t.plusSeconds(1));
        head.app.sent(recipient, sender, "c", "m2", "second", t.plusSeconds(2), t.plusSeconds(2));
        assertThat(snapshot(head.repository.rows)).isEqualTo(snapshot(base.rows));
        assertThat(head.repository.rows).hasSize(2);
        assertThat(head.repository.rows.getFirst().readAt()).isEqualTo(t.plusSeconds(1));
        assertThat(head.repository.rows.getLast().readAt()).isNull();
    }
}
