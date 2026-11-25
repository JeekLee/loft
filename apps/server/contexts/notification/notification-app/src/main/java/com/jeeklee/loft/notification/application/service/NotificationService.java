package com.jeeklee.loft.notification.application.service;

import com.jeeklee.loft.notification.application.dao.NotificationDao;
import com.jeeklee.loft.notification.application.dto.NotificationItem;
import com.jeeklee.loft.notification.application.repository.NotificationRepository;
import com.jeeklee.loft.notification.domain.exception.NotificationErrorCode;
import com.jeeklee.loft.notification.domain.model.notification.Notification;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.time.*;
import java.util.*;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class NotificationService {

    @Transactional(readOnly = true)
    public Page listForCaller(
            String recipient, @Nullable String filter, @Nullable String before, @Nullable String limit) {
        return list(UUID.fromString(recipient), filter, before, limit);
    }

    @Transactional
    public ReadResult markReadForCaller(String recipient, @Nullable List<String> ids) {
        return markRead(UUID.fromString(recipient), ids);
    }

    private static final System.Logger LOG = System.getLogger(NotificationService.class.getName());
    private final NotificationRepository notificationRepository;
    private final NotificationDao notificationDao;
    private final NotificationViews notificationViews;
    private final NotificationChanges notificationChanges;
    private final Clock clock;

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
            var found = notificationDao.unreadStudio(recipient, cutoff, 51);
            if (found.size() > 50) LOG.log(System.Logger.Level.WARNING, "Unread studio notifications capped at 50");
            return new Page(
                    notificationViews.items(found.subList(0, Math.min(50, found.size()))),
                    notificationDao.unreadCount(recipient, cutoff),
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
            cursor = notificationDao
                    .find(recipient, before)
                    .orElseThrow(() -> ExceptionCreator.create(NotificationErrorCode.INVALID_PAGING));
        }
        Instant cutoff = cutoff();
        List<Notification> found = notificationDao.page(recipient, cutoff, cursor, limit + 1);
        boolean more = found.size() > limit;
        var visible = found.subList(0, Math.min(limit, found.size()));
        return new Page(
                notificationViews.items(visible),
                notificationDao.unreadCount(recipient, cutoff),
                more ? visible.getLast().id().value() : null);
    }

    @Transactional
    public ReadResult markRead(UUID recipient, @Nullable List<String> ids) {
        if (ids == null || ids.isEmpty() || ids.size() > 100 || ids.stream().anyMatch(Objects::isNull))
            throw ExceptionCreator.create(NotificationErrorCode.INVALID_IDS);
        var changedIds = notificationRepository.markRead(recipient, ids, clock.instant());
        notificationChanges.changed(recipient, changedIds);
        return new ReadResult(notificationDao.unreadCount(recipient, cutoff()));
    }

    private Instant cutoff() {
        return clock.instant().minus(Duration.ofDays(30));
    }
}
