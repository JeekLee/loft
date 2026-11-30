package com.jeeklee.loft.notification.application.service;

import com.jeeklee.loft.notification.application.port.NotificationFriends;
import com.jeeklee.loft.notification.application.port.PerformStudios;
import com.jeeklee.loft.notification.application.port.StudioOccupancy;
import com.jeeklee.loft.notification.application.repository.NotificationPreferenceRepository;
import com.jeeklee.loft.notification.application.repository.NotificationRepository;
import com.jeeklee.loft.notification.domain.model.notification.NotificationKind;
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
    private final Clock clock;

    @Transactional
    public void started(String studioId, String itemId, UUID performer) {
        var place = performStudios.ownedAllocated(performer, studioId).orElse(null);
        if (place == null) return;
        var payload = new NotificationPayload.Perform(studioId, place.floor(), place.slot(), itemId, true);
        Instant windowStart = clock.instant().minus(THROTTLE);
        for (UUID friend : notificationFriends.friendsOf(performer)) {
            if (friend.equals(performer)
                    || !notificationPreferenceRepository.friendPerform(friend)
                    || notificationFriends.blockedEitherWay(friend, performer)
                    || studioOccupancy.inside(friend, studioId)) continue;
            var recent = notificationRepository
                    .latestPerform(friend, performer)
                    .filter(item -> item.createdAt().isAfter(windowStart))
                    .orElse(null);
            if (recent == null) {
                notificationWriter.create(
                        friend,
                        NotificationKind.FRIEND_PERFORM_STARTED,
                        performer,
                        payload,
                        "perform:" + itemId + ":" + friend);
            } else if (!recent.payload().equals(payload)
                    && notificationRepository.repointPerform(recent.id().value(), payload)) {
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

    @Transactional(propagation = Propagation.MANDATORY)
    public void friendshipEndedAt(UUID a, UUID b, Instant at) {
        push(notificationRepository.endPerformsBetweenBefore(a, b, at));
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
