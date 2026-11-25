package com.jeeklee.loft.notification.infrastructure.repository;

import com.jeeklee.loft.notification.application.repository.NotificationPreferenceRepository;
import com.jeeklee.loft.notification.infrastructure.entity.NotificationPreferenceJpaEntity;
import com.jeeklee.loft.notification.infrastructure.repository.jpa.JpaNotificationPreferenceRepository;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class NotificationPreferenceRepositoryImpl implements NotificationPreferenceRepository {
    private final JpaNotificationPreferenceRepository jpaNotificationPreferenceRepository;
    private final EntityManager entityManager;

    @Override
    public boolean friendPerform(UUID user) {
        return jpaNotificationPreferenceRepository
                .findById(user)
                .map(NotificationPreferenceJpaEntity::friendPerform)
                .orElse(true);
    }

    @Override
    public void setFriendPerform(UUID user, boolean on, Instant at) {
        // An upsert: two tabs switching at once must not fail on the primary key.
        entityManager
                .createNativeQuery(
                        "insert into loft.notification_preference(user_id,friend_perform,updated_at) values (:user,:on,:at) on conflict (user_id) do update set friend_perform=excluded.friend_perform,updated_at=excluded.updated_at")
                .setParameter("user", user)
                .setParameter("on", on)
                .setParameter("at", at)
                .executeUpdate();
    }

    @Override
    public void delete(UUID user) {
        jpaNotificationPreferenceRepository.deleteById(user);
    }
}
