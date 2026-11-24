package com.jeeklee.loft.notification.infrastructure.repository;

import com.jeeklee.loft.notification.application.repository.NotificationPreferenceRepository;
import com.jeeklee.loft.notification.infrastructure.entity.NotificationPreferenceJpaEntity;
import com.jeeklee.loft.notification.infrastructure.repository.jpa.JpaNotificationPreferenceRepository;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Repository;

@Repository
class NotificationPreferenceRepositoryImpl implements NotificationPreferenceRepository {
    private final JpaNotificationPreferenceRepository jpa;
    private final EntityManager em;

    NotificationPreferenceRepositoryImpl(JpaNotificationPreferenceRepository jpa, EntityManager em) {
        this.jpa = jpa;
        this.em = em;
    }

    @Override
    public boolean friendPerform(UUID user) {
        return jpa.findById(user)
                .map(NotificationPreferenceJpaEntity::friendPerform)
                .orElse(true);
    }

    @Override
    public void setFriendPerform(UUID user, boolean on, Instant at) {
        // An upsert: two tabs switching at once must not fail on the primary key.
        em.createNativeQuery(
                        "insert into loft.notification_preference(user_id,friend_perform,updated_at) values (:user,:on,:at) on conflict (user_id) do update set friend_perform=excluded.friend_perform,updated_at=excluded.updated_at")
                .setParameter("user", user)
                .setParameter("on", on)
                .setParameter("at", at)
                .executeUpdate();
    }

    @Override
    public void delete(UUID user) {
        jpa.deleteById(user);
    }
}
