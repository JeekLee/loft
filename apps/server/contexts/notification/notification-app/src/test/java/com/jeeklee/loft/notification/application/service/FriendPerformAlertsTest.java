package com.jeeklee.loft.notification.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.notification.application.port.NotificationFriends;
import com.jeeklee.loft.notification.application.port.PerformStudios;
import com.jeeklee.loft.notification.application.port.StudioOccupancy;
import com.jeeklee.loft.notification.application.repository.NotificationPreferenceRepository;
import com.jeeklee.loft.notification.application.repository.NotificationRepository;
import com.jeeklee.loft.notification.domain.model.common.UserId;
import com.jeeklee.loft.notification.domain.model.notification.FriendRequestState;
import com.jeeklee.loft.notification.domain.model.notification.Notification;
import com.jeeklee.loft.notification.domain.model.notification.NotificationId;
import com.jeeklee.loft.notification.domain.model.notification.NotificationKind;
import com.jeeklee.loft.notification.domain.model.notification.NotificationPayload;
import java.time.*;
import java.util.*;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** M22 R17–R19 with a fake clock: who gets an alert, the 30-minute throttle with re-point, and every end path. */
class FriendPerformAlertsTest {
    static final UUID SINGER = new UUID(0, 1), FRIEND = new UUID(0, 2), OTHER = new UUID(0, 3);
    static final String STUDIO = "0190a000-0000-7000-8000-0000000000cc", OTHER_STUDIO = "public-1";
    static final String ITEM_1 = "0190a000-0000-7000-8000-000000000101",
            ITEM_2 = "0190a000-0000-7000-8000-000000000102";

    final MutableClock clock = new MutableClock(Instant.parse("2026-11-16T10:00:00Z"));
    final Memory repository = new Memory();
    final Map<UUID, Boolean> preferences = new HashMap<>();
    final Set<UUID> friends = new LinkedHashSet<>(List.of(FRIEND, OTHER));
    final Set<UUID> blockedWith = new HashSet<>();
    final Set<UUID> inside = new HashSet<>();
    final NotificationChanges changes = mock(NotificationChanges.class);
    final Map<UUID, List<String>> pushed = new HashMap<>();
    FriendPerformAlerts alerts;

    @BeforeEach
    void wire() {
        doAnswer(call -> {
                    pushed.computeIfAbsent(call.getArgument(0), k -> new ArrayList<>())
                            .addAll(call.<Collection<String>>getArgument(1));
                    return null;
                })
                .when(changes)
                .changed(any(), any());
        PerformStudios studios = (owner, studio) -> owner.equals(SINGER) && studio.equals(STUDIO)
                ? Optional.of(new PerformStudios.Place(3, 2))
                : Optional.empty();
        NotificationFriends social = new NotificationFriends() {
            @Override
            public Optional<Instant> friendshipStartedAt(UUID a, UUID b) {
                return friends.contains(a.equals(SINGER) ? b : a) ? Optional.of(Instant.EPOCH) : Optional.empty();
            }

            @Override
            public Set<UUID> friendsOf(UUID user) {
                return user.equals(SINGER) ? Set.copyOf(friends) : Set.of();
            }

            @Override
            public boolean blockedEitherWay(UUID a, UUID b) {
                return blockedWith.contains(a.equals(SINGER) ? b : a);
            }
        };
        StudioOccupancy occupancy = (user, studio) -> studio.equals(STUDIO) && inside.contains(user);
        NotificationPreferenceRepository prefs = new NotificationPreferenceRepository() {
            @Override
            public boolean friendPerform(UUID user) {
                return preferences.getOrDefault(user, true);
            }

            @Override
            public void setFriendPerform(UUID user, boolean on, Instant at) {
                preferences.put(user, on);
            }

            @Override
            public void delete(UUID user) {
                preferences.remove(user);
            }
        };
        alerts = new FriendPerformAlerts(
                repository,
                prefs,
                new NotificationWriter(repository, changes, clock),
                changes,
                studios,
                social,
                occupancy,
                mock(com.jeeklee.loft.notification.application.port.NotificationDeliveryState.class),
                clock);
    }

    List<Notification> inbox(UUID recipient) {
        return repository.rows.stream()
                .filter(n -> n.recipient().value().equals(recipient))
                .toList();
    }

    static NotificationPayload.Perform perform(Notification n) {
        return (NotificationPayload.Perform) n.payload();
    }

    @Test
    void eachEligibleFriendGetsOneLiveItemWithTheStudioPlace() {
        alerts.started(STUDIO, ITEM_1, SINGER);
        for (UUID friend : List.of(FRIEND, OTHER)) {
            var items = inbox(friend);
            assertThat(items).hasSize(1);
            var item = items.getFirst();
            assertThat(item.kind()).isEqualTo(NotificationKind.FRIEND_PERFORM_STARTED);
            assertThat(item.actor()).isEqualTo(new UserId(SINGER));
            assertThat(item.dedupeKey()).isEqualTo("perform:" + ITEM_1 + ":" + friend);
            assertThat(perform(item)).isEqualTo(new NotificationPayload.Perform(STUDIO, 3, 2, ITEM_1, true));
            assertThat(pushed.get(friend)).containsExactly(item.id().value());
        }
        assertThat(inbox(SINGER)).isEmpty();
    }

    @Test
    void notTheSingersOwnAllocatedStudioMeansNoAlerts() {
        alerts.started(OTHER_STUDIO, ITEM_1, SINGER);
        assertThat(repository.rows).isEmpty();
        verifyNoInteractions(changes);
    }

    @Test
    void preferenceOffBlockedEitherWayAndInsideTheStudioAreSkipped() {
        preferences.put(FRIEND, false);
        alerts.started(STUDIO, ITEM_1, SINGER);
        assertThat(inbox(FRIEND)).isEmpty();
        assertThat(inbox(OTHER)).hasSize(1);

        repository.rows.clear();
        preferences.clear();
        blockedWith.add(FRIEND);
        alerts.started(STUDIO, ITEM_2, SINGER);
        assertThat(inbox(FRIEND)).isEmpty();

        repository.rows.clear();
        blockedWith.clear();
        inside.add(FRIEND);
        alerts.started(STUDIO, "0190a000-0000-7000-8000-000000000103", SINGER);
        assertThat(inbox(FRIEND)).isEmpty();
        assertThat(inbox(OTHER)).hasSize(1);
    }

    @Test
    void aNewPerformWithinThirtyMinutesRepointsTheExistingItemWithoutANewOne() {
        alerts.started(STUDIO, ITEM_1, SINGER);
        alerts.ended(ITEM_1);
        var first = inbox(FRIEND).getFirst();
        assertThat(perform(first).live()).isFalse();
        pushed.clear();
        clock.advance(Duration.ofMinutes(29).plusSeconds(59));
        alerts.started(STUDIO, ITEM_2, SINGER);
        var items = inbox(FRIEND);
        assertThat(items).hasSize(1);
        var repointed = items.getFirst();
        assertThat(repointed.id()).isEqualTo(first.id());
        assertThat(repointed.createdAt())
                .as("the window is measured from the first alert")
                .isEqualTo(first.createdAt());
        assertThat(perform(repointed)).isEqualTo(new NotificationPayload.Perform(STUDIO, 3, 2, ITEM_2, true));
        assertThat(pushed.get(FRIEND)).containsExactly(first.id().value());
    }

    @Test
    void thirtyMinutesAfterTheLastAlertANewItemIsCreated() {
        alerts.started(STUDIO, ITEM_1, SINGER);
        alerts.ended(ITEM_1);
        clock.advance(Duration.ofMinutes(30));
        alerts.started(STUDIO, ITEM_2, SINGER);
        var items = inbox(FRIEND);
        assertThat(items).hasSize(2);
        assertThat(items).extracting(n -> perform(n).itemId()).containsExactlyInAnyOrder(ITEM_1, ITEM_2);
    }

    @Test
    void theThrottleIsPerRecipientAndFriendPair() {
        // FRIEND heard of another friend's perform a minute ago: a different pair, so SINGER still alerts FRIEND.
        var otherSinger = UUID.randomUUID();
        var other = item(FRIEND, otherSinger, "perform:x:" + FRIEND, ITEM_1, true, clock.instant());
        repository.rows.add(other);
        clock.advance(Duration.ofMinutes(1));
        alerts.started(STUDIO, ITEM_2, SINGER);
        var mine = inbox(FRIEND).stream()
                .filter(n -> Objects.equals(n.actor(), new UserId(SINGER)))
                .toList();
        assertThat(mine)
                .singleElement()
                .satisfies(n -> assertThat(perform(n).itemId()).isEqualTo(ITEM_2));
        assertThat(repository.rows).contains(other); // the other pair's item is untouched
    }

    @Test
    void endedSetsLiveFalseOnEveryCopyAndPushesEachRecipient() {
        alerts.started(STUDIO, ITEM_1, SINGER);
        pushed.clear();
        alerts.ended(ITEM_1);
        assertThat(repository.rows).allMatch(n -> !perform(n).live());
        assertThat(pushed.keySet()).containsExactlyInAnyOrder(FRIEND, OTHER);
        pushed.clear();
        alerts.ended(ITEM_1);
        assertThat(pushed).as("ending twice changes nothing").isEmpty();
    }

    @Test
    void bootSweepEndsEveryLiveItem() {
        alerts.started(STUDIO, ITEM_1, SINGER);
        pushed.clear();
        assertThat(alerts.endAllLive()).isEqualTo(2);
        assertThat(repository.rows).allMatch(n -> !perform(n).live());
    }

    @Test
    void endedFriendshipEndsLiveItemsBetweenThePairInBothDirectionsOnly() {
        alerts.started(STUDIO, ITEM_1, SINGER);
        repository.rows.add(item(SINGER, FRIEND, "perform:y:" + SINGER, ITEM_2, true, clock.instant()));
        pushed.clear();
        alerts.friendshipEnded(FRIEND, SINGER);
        assertThat(inbox(FRIEND)).allMatch(n -> !perform(n).live());
        assertThat(inbox(SINGER)).allMatch(n -> !perform(n).live());
        assertThat(inbox(OTHER)).allMatch(n -> perform(n).live());
        assertThat(pushed.keySet()).containsExactlyInAnyOrder(FRIEND, SINGER);
    }

    static Notification item(UUID recipient, UUID actor, String key, String itemId, boolean live, Instant at) {
        return new Notification(
                new NotificationId(UUID.randomUUID().toString()),
                new UserId(recipient),
                NotificationKind.FRIEND_PERFORM_STARTED,
                new UserId(actor),
                new NotificationPayload.Perform(STUDIO, 3, 2, itemId, live),
                key,
                at,
                null);
    }

    static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration by) {
            now = now.plus(by);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    /** The perform queries of the JPA adapter, in memory. */
    static class Memory implements NotificationRepository {
        final List<Notification> rows = new ArrayList<>();
        final Map<String, Instant> messageStarts = new HashMap<>();
        final Map<String, Instant> performFriendships = new HashMap<>();
        // Simulates a concurrent transaction committing its insert just before ours (the partial unique index race).
        @Nullable
        Runnable beforeNextMessageInsert;

        @Override
        public Optional<Notification> lockMessageReadAfter(
                UUID recipient, UUID actor, Instant occurredAt, @Nullable String producerTransactionId) {
            return rows.stream()
                    .filter(n -> n.kind() == NotificationKind.MESSAGE_RECEIVED
                            && n.recipient().value().equals(recipient)
                            && Objects.equals(n.actor(), new UserId(actor))
                            && n.readAt() != null
                            && !n.readAt().isBefore(occurredAt)
                            && !messageStarts
                                    .getOrDefault(n.id().value(), n.createdAt())
                                    .isAfter(occurredAt)
                            && n.createdAt().isAfter(occurredAt.minus(Duration.ofDays(30))))
                    .min(Comparator.comparing(Notification::readAt));
        }

        @Override
        public boolean insertUnreadMessage(Notification n, Instant occurredAt, @Nullable String producerTransactionId) {
            boolean inserted = insertUnreadMessage(n);
            if (inserted) messageStarts.put(n.id().value(), occurredAt);
            return inserted;
        }

        @Override
        public boolean insertPerformIfAbsent(Notification n, Instant generation) {
            boolean inserted = insertIfAbsent(n);
            if (inserted) performFriendships.put(n.id().value(), generation);
            return inserted;
        }

        @Override
        public boolean repointPerform(String id, NotificationPayload.Perform payload, Instant generation) {
            var current = rows.stream()
                    .filter(n -> n.id().value().equals(id))
                    .findFirst()
                    .orElseThrow();
            if (current.payload().equals(payload) && generation.equals(performFriendships.get(id))) return false;
            boolean changed = repointPerform(id, payload);
            if (changed) performFriendships.put(id, generation);
            return changed;
        }

        @Override
        public List<PerformChange> endPerformsOutsideFriendship(UUID a, UUID b, Instant generation) {
            return end(n -> !generation.equals(performFriendships.get(n.id().value()))
                    && ((n.recipient().value().equals(a) && Objects.equals(n.actor(), new UserId(b)))
                            || (n.recipient().value().equals(b) && Objects.equals(n.actor(), new UserId(a)))));
        }

        private static boolean unreadMessage(Notification n, UUID recipient, UUID actor) {
            return n.kind() == NotificationKind.MESSAGE_RECEIVED
                    && n.readAt() == null
                    && n.recipient().value().equals(recipient)
                    && Objects.equals(n.actor(), new UserId(actor));
        }

        @Override
        public Optional<Notification> lockUnreadMessage(UUID recipient, UUID actor) {
            return rows.stream().filter(n -> unreadMessage(n, recipient, actor)).findFirst();
        }

        @Override
        public boolean insertUnreadMessage(Notification item) {
            var race = beforeNextMessageInsert;
            beforeNextMessageInsert = null;
            if (race != null) race.run();
            UUID actor = Objects.requireNonNull(item.actor()).value();
            if (rows.stream().anyMatch(n -> unreadMessage(n, item.recipient().value(), actor))) return false;
            return insertIfAbsent(item);
        }

        @Override
        public void updateMessage(Notification item) {
            rows.replaceAll(n -> n.id().equals(item.id()) ? item : n);
        }

        @Override
        public List<MessageChange> redactMessagePreviews(
                Collection<String> messageIds, Collection<UUID> recipients, String preview) {
            List<MessageChange> changed = new ArrayList<>();
            rows.replaceAll(n -> {
                if (n.kind() != NotificationKind.MESSAGE_RECEIVED
                        || !recipients.contains(n.recipient().value())) return n;
                var m = (NotificationPayload.Message) n.payload();
                if (!messageIds.contains(m.lastMessageId()) || m.preview().equals(preview)) return n;
                changed.add(new MessageChange(n.recipient().value(), n.id().value()));
                return new Notification(
                        n.id(),
                        n.recipient(),
                        n.kind(),
                        n.actor(),
                        new NotificationPayload.Message(m.conversationId(), m.count(), preview, m.lastMessageId()),
                        n.dedupeKey(),
                        n.createdAt(),
                        n.readAt());
            });
            return changed;
        }

        @Override
        public List<MessageChange> forgetMessagePreviews(UUID actor) {
            List<MessageChange> changed = new ArrayList<>();
            rows.replaceAll(n -> {
                if (n.kind() != NotificationKind.MESSAGE_RECEIVED
                        || !Objects.equals(n.actor(), new UserId(actor))
                        || ((NotificationPayload.Message) n.payload()).preview().isEmpty()) return n;
                changed.add(new MessageChange(n.recipient().value(), n.id().value()));
                var m = (NotificationPayload.Message) n.payload();
                return new Notification(
                        n.id(),
                        n.recipient(),
                        n.kind(),
                        n.actor(),
                        new NotificationPayload.Message(m.conversationId(), m.count(), "", m.lastMessageId()),
                        n.dedupeKey(),
                        n.createdAt(),
                        n.readAt());
            });
            return changed;
        }

        @Override
        public List<String> markUnreadMessagesRead(
                UUID recipient,
                UUID actor,
                Instant now,
                @Nullable String producerTransactionId,
                @Nullable String producerSnapshot) {
            return markUnreadMessagesRead(recipient, actor, now);
        }

        @Override
        public List<String> markUnreadMessagesRead(UUID recipient, UUID actor, Instant now) {
            var changed = new ArrayList<String>();
            rows.replaceAll(n -> {
                if (n.kind() != NotificationKind.MESSAGE_RECEIVED
                        || !n.recipient().value().equals(recipient)
                        || !Objects.equals(n.actor(), new UserId(actor))
                        || (n.readAt() != null && !n.readAt().isAfter(now))
                        || messageStarts
                                .getOrDefault(n.id().value(), n.createdAt())
                                .isAfter(now)) return n;
                changed.add(n.id().value());
                return new Notification(
                        n.id(), n.recipient(), n.kind(), n.actor(), n.payload(), n.dedupeKey(), n.createdAt(), now);
            });
            return changed;
        }

        @Override
        public boolean insertIfAbsent(Notification item) {
            if (rows.stream().anyMatch(n -> n.dedupeKey().equals(item.dedupeKey()))) return false;
            return rows.add(item);
        }

        @Override
        public Optional<String> closeFriendRequest(UUID recipient, String dedupeKey, FriendRequestState state) {
            return Optional.empty();
        }

        @Override
        public List<String> markRead(UUID recipient, Collection<String> ids, Instant now) {
            List<String> changed = new ArrayList<>();
            rows.replaceAll(n -> {
                if (!n.recipient().value().equals(recipient) || !ids.contains(n.id().value()) || n.readAt() != null)
                    return n;
                changed.add(n.id().value());
                return n.markRead(now);
            });
            return changed;
        }

        @Override
        public void deleteInbox(UUID recipient) {
            rows.removeIf(n -> n.recipient().value().equals(recipient));
        }

        @Override
        public int purgeBefore(Instant cutoff, int limit) {
            return 0;
        }

        @Override
        public Optional<Notification> latestPerform(UUID recipient, UUID actor) {
            return rows.stream()
                    .filter(n -> n.kind() == NotificationKind.FRIEND_PERFORM_STARTED
                            && n.recipient().value().equals(recipient)
                            && Objects.equals(n.actor(), new UserId(actor)))
                    .max(Comparator.comparing(Notification::createdAt).thenComparing(n -> n.id().value()));
        }

        @Override
        public boolean repointPerform(String id, NotificationPayload.Perform payload) {
            return replace(n -> n.id().value().equals(id), n -> payload) > 0;
        }

        @Override
        public List<PerformChange> endPerforms(String itemId) {
            return end(n -> perform(n).itemId().equals(itemId));
        }

        @Override
        public List<PerformChange> endLivePerforms() {
            return end(n -> true);
        }

        @Override
        public List<PerformChange> endPerformsBetween(UUID a, UUID b) {
            return end(n -> {
                UUID r = n.recipient().value();
                UUID s = Objects.requireNonNull(n.actor()).value();
                return (r.equals(a) && s.equals(b)) || (r.equals(b) && s.equals(a));
            });
        }

        private List<PerformChange> end(java.util.function.Predicate<Notification> which) {
            List<PerformChange> changed = new ArrayList<>();
            replace(
                    n -> n.kind() == NotificationKind.FRIEND_PERFORM_STARTED
                            && perform(n).live()
                            && which.test(n),
                    n -> {
                        changed.add(new PerformChange(n.recipient().value(), n.id().value()));
                        return perform(n).ended();
                    });
            return changed;
        }

        private int replace(
                java.util.function.Predicate<Notification> which,
                java.util.function.Function<Notification, @Nullable NotificationPayload> payload) {
            int count = 0;
            for (int i = 0; i < rows.size(); i++) {
                var n = rows.get(i);
                if (!which.test(n)) continue;
                rows.set(
                        i,
                        new Notification(
                                n.id(),
                                n.recipient(),
                                n.kind(),
                                n.actor(),
                                Objects.requireNonNull(payload.apply(n)),
                                n.dedupeKey(),
                                n.createdAt(),
                                n.readAt()));
                count++;
            }
            return count;
        }
    }
}
