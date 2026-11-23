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
public class FriendPerformAlerts {
    static final Duration THROTTLE = Duration.ofMinutes(30);
    private final NotificationRepository repository;
    private final NotificationPreferenceRepository preferences;
    private final NotificationWriter writer;
    private final NotificationChanges changes;
    private final PerformStudios studios;
    private final NotificationFriends friends;
    private final StudioOccupancy occupancy;
    private final Clock clock;

    public FriendPerformAlerts(
            NotificationRepository repository,
            NotificationPreferenceRepository preferences,
            NotificationWriter writer,
            NotificationChanges changes,
            PerformStudios studios,
            NotificationFriends friends,
            StudioOccupancy occupancy,
            Clock clock) {
        this.repository = repository;
        this.preferences = preferences;
        this.writer = writer;
        this.changes = changes;
        this.studios = studios;
        this.friends = friends;
        this.occupancy = occupancy;
        this.clock = clock;
    }

    @Transactional
    public void started(String studioId, String itemId, UUID performer) {
        var place = studios.ownedAllocated(performer, studioId).orElse(null);
        if (place == null) return;
        var payload = new NotificationPayload.Perform(studioId, place.floor(), place.slot(), itemId, true);
        Instant windowStart = clock.instant().minus(THROTTLE);
        for (UUID friend : friends.friendsOf(performer)) {
            if (friend.equals(performer)
                    || !preferences.friendPerform(friend)
                    || friends.blockedEitherWay(friend, performer)
                    || occupancy.inside(friend, studioId)) continue;
            var recent = repository
                    .latestPerform(friend, performer)
                    .filter(item -> item.createdAt().isAfter(windowStart))
                    .orElse(null);
            if (recent == null) {
                writer.create(
                        friend,
                        NotificationKind.FRIEND_PERFORM_STARTED,
                        performer,
                        payload,
                        "perform:" + itemId + ":" + friend);
            } else if (!recent.payload().equals(payload)
                    && repository.repointPerform(recent.id().value(), payload)) {
                changes.changed(friend, List.of(recent.id().value()));
            }
        }
    }

    @Transactional
    public void ended(String itemId) {
        push(repository.endPerforms(itemId));
    }

    /** Joins the social transaction that ended the friendship (unfriend or block). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void friendshipEnded(UUID a, UUID b) {
        push(repository.endPerformsBetween(a, b));
    }

    /** Boot sweep: stages are in memory, so nothing stored can still be live after a restart. */
    @Transactional
    public int endAllLive() {
        var changed = repository.endLivePerforms();
        push(changed);
        return changed.size();
    }

    private void push(List<NotificationRepository.PerformChange> changed) {
        changed.forEach(c -> changes.changed(c.recipient(), List.of(c.id())));
    }
}
