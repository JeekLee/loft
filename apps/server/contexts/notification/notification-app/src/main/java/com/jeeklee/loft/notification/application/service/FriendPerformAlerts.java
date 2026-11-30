package com.jeeklee.loft.notification.application.service;

import com.jeeklee.loft.notification.application.port.NotificationFriends;
import com.jeeklee.loft.notification.application.port.PerformStudios;
import com.jeeklee.loft.notification.application.port.StudioOccupancy;
import com.jeeklee.loft.notification.application.repository.NotificationPreferenceRepository;
import com.jeeklee.loft.notification.application.repository.NotificationRepository;
import com.jeeklee.loft.notification.domain.model.notification.NotificationPayload;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Friend studio perform alerts (M22 R17–R19, ADR-0031). A perform in the performer's own allocated studio becomes one
 * FRIEND_PERFORM_STARTED item per eligible friend: preference on, no block either way, not already inside that
 * studio. At most one alert per (recipient, friend) per 30 minutes from the existing item's {@code created_at}: inside
 * that window the existing item is re-pointed at the new perform instead (no new id, so no new toast). An end, a
 * restart or an ended friendship turns live items ended; nothing ever offers a stale "go to the studio".
 */
@Service
@RequiredArgsConstructor
public class FriendPerformAlerts {
    static final Duration THROTTLE = Duration.ofMinutes(30);
    private final NotificationRepository notificationRepository;
    private final NotificationPreferenceRepository notificationPreferenceRepository;
    private final NotificationWriter notificationWriter;
    private final NotificationChanges notificationChanges;
    private final PerformStudios performStudios;
    private final NotificationFriends notificationFriends;
    private final StudioOccupancy studioOccupancy;
    private final com.jeeklee.loft.notification.application.port.NotificationDeliveryState notificationDeliveryState;
    private final Clock clock;

    @Transactional
    public void started(String studioId, String itemId, UUID performer) {
        var place = performStudios.ownedAllocated(performer, studioId).orElse(null);
        if (place == null) return;
        var payload = new NotificationPayload.Perform(studioId, place.floor(), place.slot(), itemId, true);
        Instant windowStart = clock.instant().minus(THROTTLE);
        var friends = notificationFriends.friendsOf(performer);
        notificationDeliveryState.lockUsers(
                java.util.stream.Stream.concat(java.util.stream.Stream.of(performer), friends.stream())
                        .toList());
        for (UUID friend : friends) {
            if (friend.equals(performer)
                    || !notificationPreferenceRepository.friendPerform(friend)
                    || notificationFriends.blockedEitherWay(friend, performer)
                    || studioOccupancy.inside(friend, studioId)) continue;
            var friendship =
                    notificationFriends.friendshipStartedAt(performer, friend).orElse(null);
            if (friendship == null) continue;
            var recent = notificationRepository
                    .latestPerform(friend, performer)
                    .filter(item -> item.createdAt().isAfter(windowStart))
                    .orElse(null);
            if (recent == null) {
                notificationWriter.createPerform(
                        friend, performer, payload, "perform:" + itemId + ":" + friend, friendship);
            } else if (notificationRepository.repointPerform(recent.id().value(), payload, friendship)) {
                notificationChanges.changed(friend, List.of(recent.id().value()));
            }
        }
    }

    @Transactional
    public void ended(String itemId) {
        push(notificationRepository.endPerforms(itemId));
    }

    /** Joins the social transaction that ended the friendship (unfriend or block). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void friendshipEnded(UUID a, UUID b) {
        push(notificationRepository.endPerformsBetween(a, b));
    }

    /** Resolve relationship identity under the caller's fences; publication time does not identify an alert generation. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void friendshipEndedAt(UUID a, UUID b, Instant at) {
        var current = notificationFriends.friendshipStartedAt(a, b);
        push(
                current.isEmpty()
                        ? notificationRepository.endPerformsBetween(a, b)
                        : notificationRepository.endPerformsOutsideFriendship(a, b, current.get()));
    }

    /** Boot sweep: stages are in memory, so nothing stored can still be live after a restart. */
    @Transactional
    public int endAllLive() {
        var changed = notificationRepository.endLivePerforms();
        push(changed);
        return changed.size();
    }

    private void push(List<NotificationRepository.PerformChange> changed) {
        changed.forEach(c -> notificationChanges.changed(c.recipient(), List.of(c.id())));
    }
}
