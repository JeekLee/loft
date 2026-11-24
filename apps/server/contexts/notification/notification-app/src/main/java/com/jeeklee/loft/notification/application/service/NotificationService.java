package com.jeeklee.loft.notification.application.service;

import com.jeeklee.loft.notification.application.dao.NotificationDao;
import com.jeeklee.loft.notification.application.dto.NotificationItem;
import com.jeeklee.loft.notification.application.port.NotificationMembers;
import com.jeeklee.loft.notification.application.repository.NotificationRepository;
import com.jeeklee.loft.notification.domain.exception.NotificationErrorCode;
import com.jeeklee.loft.notification.domain.model.notification.Notification;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.time.*;
import java.util.*;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationService {
    private static final System.Logger LOG = System.getLogger(NotificationService.class.getName());
    private final NotificationRepository repository;
    private final NotificationDao dao;
    private final NotificationViews views;
    private final NotificationChanges changes;
    private final Clock clock;

    public NotificationService(
            NotificationRepository repository,
            NotificationDao dao,
            NotificationMembers members,
            NotificationChanges changes,
            Clock clock) {
        this.repository = repository;
        this.dao = dao;
        this.views = new NotificationViews(members);
        this.changes = changes;
        this.clock = clock;
    }

    public record Page(
            List<NotificationItem> items,
            long unreadCount,
            @Nullable String nextBefore) {}

    public record ReadResult(long unreadCount) {}

    @Transactional(readOnly = true)
    public Page list(UUID recipient, @Nullable String filter, @Nullable String before, @Nullable String limit) {
        if (filter != null) {
            if (!filter.equals("unread-studio") || before != null || limit != null)
                throw ExceptionCreator.create(NotificationErrorCode.INVALID_PAGING);
            Instant cutoff = cutoff();
            var found = dao.unreadStudio(recipient, cutoff, 51);
            if (found.size() > 50) LOG.log(System.Logger.Level.WARNING, "Unread studio notifications capped at 50");
            return new Page(
                    views.items(found.subList(0, Math.min(50, found.size()))),
                    dao.unreadCount(recipient, cutoff),
                    null);
        }
        int size = 20;
        if (limit != null) {
            try {
                size = Integer.parseInt(limit);
            } catch (NumberFormatException e) {
                throw ExceptionCreator.create(NotificationErrorCode.INVALID_PAGING);
            }
        }
        return page(recipient, before, size);
    }

    @Transactional(readOnly = true)
    public Page page(UUID recipient, @Nullable String before, int limit) {
        if (limit < 1 || limit > 50) throw ExceptionCreator.create(NotificationErrorCode.INVALID_PAGING);
        Notification cursor = null;
        if (before != null) {
            try {
                if (!UUID.fromString(before).toString().equals(before)) throw new IllegalArgumentException();
            } catch (IllegalArgumentException e) {
                throw ExceptionCreator.create(NotificationErrorCode.INVALID_PAGING);
            }
            cursor = dao.find(recipient, before)
                    .orElseThrow(() -> ExceptionCreator.create(NotificationErrorCode.INVALID_PAGING));
        }
        Instant cutoff = cutoff();
        List<Notification> found = dao.page(recipient, cutoff, cursor, limit + 1);
        boolean more = found.size() > limit;
        var visible = found.subList(0, Math.min(limit, found.size()));
        return new Page(
                views.items(visible),
                dao.unreadCount(recipient, cutoff),
                more ? visible.getLast().id().value() : null);
    }

    @Transactional
    public ReadResult markRead(UUID recipient, @Nullable List<String> ids) {
        if (ids == null || ids.isEmpty() || ids.size() > 100 || ids.stream().anyMatch(Objects::isNull))
            throw ExceptionCreator.create(NotificationErrorCode.INVALID_IDS);
        var changedIds = repository.markRead(recipient, ids, clock.instant());
        changes.changed(recipient, changedIds);
        return new ReadResult(dao.unreadCount(recipient, cutoff()));
    }

    private Instant cutoff() {
        return clock.instant().minus(Duration.ofDays(30));
    }
}
