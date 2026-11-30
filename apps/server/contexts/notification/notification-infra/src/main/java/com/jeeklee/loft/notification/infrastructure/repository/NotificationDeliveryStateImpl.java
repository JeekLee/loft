package com.jeeklee.loft.notification.infrastructure.repository;

import com.jeeklee.loft.notification.application.port.NotificationDeliveryState;
import jakarta.persistence.EntityManager;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class NotificationDeliveryStateImpl implements NotificationDeliveryState {
    private final EntityManager entityManager;
    private final com.jeeklee.loft.shared.support.concurrency.PgAdvisoryLocks pgAdvisoryLocks;

    @Override
    public void lockUsers(List<UUID> users) {
        pgAdvisoryLocks.lockAll(
                com.jeeklee.loft.shared.lock.LockNamespace.NOTIFICATION_USER,
                users.stream().map(UUID::toString).toList());
    }

    @Override
    public boolean deleted(UUID user) {
        return Boolean.TRUE.equals(entityManager
                .createNativeQuery(
                        "SELECT EXISTS (SELECT 1 FROM loft.notification_deleted_user WHERE user_id=:user)",
                        Boolean.class)
                .setParameter("user", user)
                .getSingleResult());
    }

    @Override
    public void deleteUser(UUID user) {
        lockUsers(List.of(user));
        entityManager
                .createNativeQuery(
                        "INSERT INTO loft.notification_deleted_user(user_id) VALUES (:user) ON CONFLICT DO NOTHING")
                .setParameter("user", user)
                .executeUpdate();
    }

    @Override
    public void redact(List<String> ids, String preview) {
        for (String id : ids.stream().distinct().sorted().toList())
            entityManager
                    .createNativeQuery(
                            "INSERT INTO loft.notification_redacted_message(message_id,preview) VALUES (:id,:preview) ON CONFLICT (message_id) DO NOTHING")
                    .setParameter("id", id)
                    .setParameter("preview", preview)
                    .executeUpdate();
    }

    @Override
    public String preview(String id, String fallback) {
        var values = entityManager
                .createNativeQuery(
                        "SELECT preview FROM loft.notification_redacted_message WHERE message_id=:id", String.class)
                .setParameter("id", id)
                .getResultList();
        return values.isEmpty() ? fallback : (String) values.getFirst();
    }
}
