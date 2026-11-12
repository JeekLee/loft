package com.jeeklee.loft.notification.application.service;

import com.jeeklee.loft.notification.application.repository.NotificationRepository;
import com.jeeklee.loft.notification.domain.model.*;
import java.time.Clock;
import java.util.*;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

/** Producer event adapters call this inside the producer's transaction, independent of the presentation flag. */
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
    public void acknowledgeStudioNotice(UUID recipient, String noticeId) {
        repository
                .markReadByDedupeKey(recipient, "studio-notice:" + noticeId, clock.instant())
                .ifPresent(id -> changes.changed(recipient, List.of(id)));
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
        UUID random = UUID.randomUUID();
        String id = new UUID(
                        (clock.millis() << 16) | 0x7000L | (random.getMostSignificantBits() & 0xfffL),
                        random.getLeastSignificantBits())
                .toString();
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
}
