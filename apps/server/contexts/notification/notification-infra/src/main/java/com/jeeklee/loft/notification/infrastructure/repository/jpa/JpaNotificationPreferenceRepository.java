package com.jeeklee.loft.notification.infrastructure.repository.jpa;

import com.jeeklee.loft.notification.infrastructure.entity.NotificationPreferenceJpaEntity;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaNotificationPreferenceRepository extends JpaRepository<NotificationPreferenceJpaEntity, UUID> {}
