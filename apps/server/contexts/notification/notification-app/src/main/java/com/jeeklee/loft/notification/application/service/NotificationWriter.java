package com.jeeklee.loft.notification.application.service;

import com.jeeklee.loft.notification.domain.model.common.UserId;
import com.jeeklee.loft.notification.domain.model.notification.FriendRequestState;
import com.jeeklee.loft.notification.domain.model.notification.Notification;
import com.jeeklee.loft.notification.domain.model.notification.NotificationId;
import com.jeeklee.loft.notification.domain.model.notification.NotificationKind;
import com.jeeklee.loft.notification.domain.model.notification.NotificationPayload;

import com.jeeklee.loft.notification.application.repository.NotificationRepository;
import java.time.Clock;
import java.util.*;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

/** Producer event adapters call this inside the producer's transaction. */
@Service
public class NotificationWriter {
    private final NotificationRepository repository;
    private final NotificationChanges changes;
    private final Clock clock;

    public NotificationWriter(NotificationRepository repository, NotificationChanges changes, Clock clock) {
        this.repository = repository;
        this.changes = changes;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void closeFriendRequest(UUID recipient, String dedupeKey, FriendRequestState state) {
        repository
                .closeFriendRequest(recipient, dedupeKey, state)
                .ifPresent(id -> changes.changed(recipient, List.of(id)));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void create(
            UUID recipient,
            NotificationKind kind,
            @Nullable UUID actor,
            NotificationPayload payload,
            String dedupeKey) {
        String id = newId(clock);
        var item = new Notification(
                new NotificationId(id),
                new UserId(recipient),
                kind,
                actor == null ? null : new UserId(actor),
                payload,
                dedupeKey,
                clock.instant(),
                null);
        if (repository.insertIfAbsent(item)) changes.changed(recipient, List.of(id));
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
