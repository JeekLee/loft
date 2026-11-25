package com.jeeklee.loft.notification.infrastructure.dao;

import com.jeeklee.loft.notification.application.dao.NotificationDao;
import com.jeeklee.loft.notification.domain.model.notification.Notification;
import com.jeeklee.loft.notification.infrastructure.mapper.NotificationEntityMapper;
import com.jeeklee.loft.notification.infrastructure.repository.jpa.JpaNotificationRepository;
import java.time.Instant;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class NotificationDaoImpl implements NotificationDao {
    private final JpaNotificationRepository jpaNotificationRepository;
    private final NotificationEntityMapper notificationEntityMapper;

    @Override
    public Optional<Notification> find(UUID recipient, String id) {
        return jpaNotificationRepository.findByRecipientAndId(recipient, id).map(notificationEntityMapper::domain);
    }

    @Override
    public List<Notification> page(UUID recipient, Instant cutoff, @Nullable Notification before, int limit) {
        var page = PageRequest.of(0, limit);
        return (before == null
                        ? jpaNotificationRepository.first(recipient, cutoff, page)
                        : jpaNotificationRepository.before(
                                recipient,
                                cutoff,
                                before.createdAt(),
                                before.id().value(),
                                page))
                .stream().map(notificationEntityMapper::domain).toList();
    }

    @Override
    public List<Notification> findAll(UUID recipient, Collection<String> ids, Instant cutoff) {
        return ids.isEmpty()
                ? List.of()
                : jpaNotificationRepository.items(recipient, ids, cutoff).stream()
                        .map(notificationEntityMapper::domain)
                        .toList();
    }

    @Override
    public List<Notification> unreadStudio(UUID recipient, Instant cutoff, int limit) {
        return jpaNotificationRepository.unreadStudio(recipient, cutoff, limit).stream()
                .map(notificationEntityMapper::domain)
                .toList();
    }

    @Override
    public long unreadCount(UUID recipient, Instant cutoff) {
        return jpaNotificationRepository.unread(recipient, cutoff);
    }
}
