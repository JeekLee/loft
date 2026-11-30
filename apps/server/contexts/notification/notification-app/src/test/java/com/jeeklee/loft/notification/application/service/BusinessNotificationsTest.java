package com.jeeklee.loft.notification.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.notification.application.port.NotificationDeliveryState;
import com.jeeklee.loft.notification.domain.model.notification.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class BusinessNotificationsTest {
    final UUID sender = new UUID(0, 1), recipient = new UUID(0, 2);
    final Instant at = Instant.parse("2026-11-29T00:00:00Z");
    final Clock delayedClock = Clock.fixed(at.plus(Duration.ofDays(40)), ZoneOffset.UTC);
    final FriendPerformAlertsTest.Memory repository = new FriendPerformAlertsTest.Memory() {
        @Override
        public Optional<String> closeFriendRequest(UUID recipient, String key, FriendRequestState state) {
            var found = rows.stream()
                    .filter(n -> n.recipient().value().equals(recipient)
                            && n.dedupeKey().equals(key)
                            && n.payload().equals(new NotificationPayload.FriendRequest(FriendRequestState.PENDING)))
                    .findFirst();
            found.ifPresent(n -> rows.set(
                    rows.indexOf(n),
                    new Notification(
                            n.id(),
                            n.recipient(),
                            n.kind(),
                            n.actor(),
                            new NotificationPayload.FriendRequest(state),
                            n.dedupeKey(),
                            n.createdAt(),
                            n.readAt())));
            return found.map(n -> n.id().value());
        }
    };
    final NotificationChanges changes = mock(NotificationChanges.class);
    final Set<UUID> deleted = new HashSet<>();
    final Map<String, String> redactions = new HashMap<>();
    final List<List<UUID>> locks = new ArrayList<>();
    final NotificationDeliveryState state = new NotificationDeliveryState() {
        @Override
        public void redact(List<String> ids, String preview) {
            ids.forEach(id -> redactions.putIfAbsent(id, preview));
        }

        @Override
        public String preview(String id, String fallback) {
            return redactions.getOrDefault(id, fallback);
        }

        public void lockUsers(List<UUID> users) {
            locks.add(List.copyOf(users));
        }

        public boolean deleted(UUID user) {
            return deleted.contains(user);
        }

        public void deleteUser(UUID user) {
            lockUsers(List.of(user));
            deleted.add(user);
        }
    };
    final FriendPerformAlerts performs = mock(FriendPerformAlerts.class);
    final BusinessNotifications app = new BusinessNotifications(
            new NotificationWriter(repository, changes, delayedClock),
            new MessageNotifications(repository, changes, delayedClock),
            performs,
            state);

    @Test
    void orderedSendReadRedactAndLaterSendPreserveAggregateBoundariesDespiteDeliveryLag() {
        app.sent(recipient, sender, "conversation", "m1", "first", at, at);
        app.sent(recipient, sender, "conversation", "m2", "second", at.plusSeconds(1), at.plusSeconds(1));
        assertThat(repository.rows).singleElement().satisfies(n -> {
            assertThat(n.createdAt()).isEqualTo(at.plusSeconds(1));
            assertThat(((NotificationPayload.Message) n.payload()).count()).isEqualTo(2);
        });
        app.read(recipient, sender, false, at.plusSeconds(2));
        assertThat(repository.rows.getFirst().readAt()).isNull();
        app.read(recipient, sender, true, at.plusSeconds(3));
        app.redacted(List.of("m2"), List.of(recipient), List.of(sender), "neutral");
        app.sent(recipient, sender, "conversation", "m3", "new", at.plusSeconds(4), at.plusSeconds(4));
        assertThat(repository.rows).hasSize(2);
        assertThat(repository.rows.getFirst().readAt()).isEqualTo(at.plusSeconds(3));
        assertThat(((NotificationPayload.Message) repository.rows.getFirst().payload()).preview())
                .isEqualTo("neutral");
        assertThat(((NotificationPayload.Message) repository.rows.getLast().payload()).count())
                .isOne();
        assertThat(repository.rows.getLast().readAt()).isNull();
    }

    @Test
    void redactionArrivingBeforeSendPersistsNeutralPreviewWithoutSplittingItsBatch() {
        app.redacted(List.of("m1", "m2"), List.of(recipient), List.of(sender), "neutral");
        app.sent(recipient, sender, "c", "m1", "private", at, at);
        app.sent(recipient, sender, "c", "m2", "also private", at.plusSeconds(1), at.plusSeconds(1));
        assertThat(repository.rows).singleElement().satisfies(n -> {
            assertThat(((NotificationPayload.Message) n.payload()).preview()).isEqualTo("neutral");
            assertThat(((NotificationPayload.Message) n.payload()).count()).isEqualTo(2);
        });
    }

    @Test
    void deletionBeforeOrAfterSendHasSameEndStateAndLateRedactionCannotRestorePreview() {
        app.sent(recipient, sender, "c", "m1", "private", at, at);
        app.forgotten(sender);
        app.sent(recipient, sender, "c", "m2", "more private", at.plusSeconds(1), at.plusSeconds(1));
        app.redacted(List.of("m2"), List.of(recipient), List.of(sender), "neutral");
        assertThat(repository.rows).singleElement().satisfies(n -> {
            assertThat(((NotificationPayload.Message) n.payload()).preview()).isEmpty();
            assertThat(((NotificationPayload.Message) n.payload()).count()).isEqualTo(2);
        });
        app.forgotten(recipient);
        app.sent(recipient, sender, "c", "m3", "late", at, at);
        app.request(sender, recipient, at, at);
        app.approved("application", recipient, "studio", 1, 2, at);
        assertThat(repository.rows).isEmpty();
        assertThat(locks).isNotEmpty();
    }

    @Test
    void friendAndStudioBusinessKeysDedupeAndKeepPublicationTime() {
        app.request(sender, recipient, at, at);
        app.request(sender, recipient, at, at);
        app.closed(sender, recipient, at, "ACCEPTED");
        app.accepted(sender, recipient, at, at);
        app.accepted(sender, recipient, at, at);
        app.approved("application", recipient, "studio", 2, 3, at);
        app.approved("application", recipient, "studio", 2, 3, at);
        app.rejected("other", recipient, "studio", "reason", at);
        app.revoked("studio", recipient, "studio", 2, 3, "reason", at);
        assertThat(repository.rows)
                .hasSize(5)
                .allSatisfy(n -> assertThat(n.createdAt()).isEqualTo(at));
        assertThat(repository.rows.getFirst().payload())
                .isEqualTo(new NotificationPayload.FriendRequest(FriendRequestState.ACCEPTED));
        app.friendshipEnded(sender, recipient, at);
        verify(performs).friendshipEndedAt(sender, recipient, at);
    }
}
