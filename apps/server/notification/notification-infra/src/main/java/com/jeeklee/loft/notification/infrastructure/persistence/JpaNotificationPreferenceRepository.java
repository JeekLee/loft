package com.jeeklee.loft.notification.infrastructure.persistence;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface JpaNotificationPreferenceRepository extends JpaRepository<NotificationPreferenceJpaEntity, UUID> {}
