package com.jeeklee.loft.notification.application.service;

import com.jeeklee.loft.notification.application.repository.NotificationRepository;
import com.jeeklee.loft.notification.domain.model.common.UserId;
import com.jeeklee.loft.notification.domain.model.notification.FriendRequestState;
import com.jeeklee.loft.notification.domain.model.notification.Notification;
import com.jeeklee.loft.notification.domain.model.notification.NotificationId;
import com.jeeklee.loft.notification.domain.model.notification.NotificationKind;
import com.jeeklee.loft.notification.domain.model.notification.NotificationPayload;
import java.time.Clock;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

/** Notification use cases call this inside their own transaction. */
@Service
@RequiredArgsConstructor
public class NotificationWriter {
    private final NotificationRepository notificationRepository;
    private final NotificationChanges notificationChanges;
    private final Clock clock;

    @Transactional(propagation = Propagation.MANDATORY)
    public void closeFriendRequest(UUID recipient, String dedupeKey, FriendRequestState state) {
        notificationRepository
                .closeFriendRequest(recipient, dedupeKey, state)
                .ifPresent(id -> notificationChanges.changed(recipient, List.of(id)));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void create(
            UUID recipient,
            NotificationKind kind,
            @Nullable UUID actor,
            NotificationPayload payload,
            String dedupeKey) {
        createAt(recipient, kind, actor, payload, dedupeKey, clock.instant());
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void createAt(
            UUID recipient,
            NotificationKind kind,
            @Nullable UUID actor,
            NotificationPayload payload,
            String dedupeKey,
            java.time.Instant at) {
        String id = newId(Clock.fixed(at, java.time.ZoneOffset.UTC));
        var item = new Notification(
                new NotificationId(id),
                new UserId(recipient),
                kind,
                actor == null ? null : new UserId(actor),
                payload,
                dedupeKey,
                at,
                null);
        if (notificationRepository.insertIfAbsent(item)) notificationChanges.changed(recipient, List.of(id));
    }

    /** Stage inserts persist the friendship generation atomically with the unchanged public payload. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void createPerform(
            UUID recipient,
            UUID actor,
            NotificationPayload.Perform payload,
            String dedupeKey,
            java.time.Instant friendshipStartedAt) {
        String id = newId(clock);
        var item = new Notification(
                new NotificationId(id),
                new UserId(recipient),
                NotificationKind.FRIEND_PERFORM_STARTED,
                new UserId(actor),
                payload,
                dedupeKey,
                clock.instant(),
                null);
        if (notificationRepository.insertPerformIfAbsent(item, friendshipStartedAt))
            notificationChanges.changed(recipient, List.of(id));
    }

    /** A UUIDv7 string from {@code clock}: ids compare in creation order. */
    static String newId(Clock clock) {
        UUID random = UUID.randomUUID();
        return new UUID(
                        (clock.millis() << 16) | 0x7000L | (random.getMostSignificantBits() & 0xfffL),
                        random.getLeastSignificantBits())
                .toString();
    }
}
