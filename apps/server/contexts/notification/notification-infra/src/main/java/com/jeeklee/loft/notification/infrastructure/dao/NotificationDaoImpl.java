package com.jeeklee.loft.notification.infrastructure.dao;

import com.jeeklee.loft.notification.application.dao.NotificationDao;
import com.jeeklee.loft.notification.domain.model.notification.Notification;
import com.jeeklee.loft.notification.infrastructure.mapper.NotificationEntityMapper;
import com.jeeklee.loft.notification.infrastructure.repository.jpa.JpaNotificationRepository;
import java.time.Instant;
import java.util.*;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

@Repository
class NotificationDaoImpl implements NotificationDao {
    private final JpaNotificationRepository jpa;
    private final NotificationEntityMapper mapper;

    /**
     * Kill switch (final review web m4): while {@code loft.features.messages} is off, MESSAGE_RECEIVED items left from
     * when it was on are neither listed, pushed nor counted, so a client without 쪽지 never shows a count it cannot
     * clear. The rows stay (the 30-day retention removes them) and reappear when the flag is on again.
     */
    private final boolean messages;

    NotificationDaoImpl(
            JpaNotificationRepository jpa,
            NotificationEntityMapper mapper,
            @Value("${loft.features.messages:false}") boolean messages) {
        this.jpa = jpa;
        this.mapper = mapper;
        this.messages = messages;
    }

    @Override
    public Optional<Notification> find(UUID recipient, String id) {
        return jpa.findByRecipientAndId(recipient, id).map(mapper::domain);
    }

    @Override
    public List<Notification> page(UUID recipient, Instant cutoff, @Nullable Notification before, int limit) {
        var page = PageRequest.of(0, limit);
        return (before == null
                        ? jpa.first(recipient, cutoff, messages, page)
                        : jpa.before(
                                recipient,
                                cutoff,
                                before.createdAt(),
                                before.id().value(),
                                messages,
                                page))
                .stream().map(mapper::domain).toList();
    }

    @Override
    public List<Notification> findAll(UUID recipient, Collection<String> ids, Instant cutoff) {
        return ids.isEmpty()
                ? List.of()
                : jpa.items(recipient, ids, cutoff, messages).stream()
                        .map(mapper::domain)
                        .toList();
    }

    @Override
    public List<Notification> unreadStudio(UUID recipient, Instant cutoff, int limit) {
        return jpa.unreadStudio(recipient, cutoff, limit).stream()
                .map(mapper::domain)
                .toList();
    }

    @Override
    public long unreadCount(UUID recipient, Instant cutoff) {
        return jpa.unread(recipient, cutoff, messages);
    }
}
