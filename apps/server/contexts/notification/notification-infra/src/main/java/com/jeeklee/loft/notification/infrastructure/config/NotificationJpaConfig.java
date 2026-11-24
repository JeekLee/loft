package com.jeeklee.loft.notification.infrastructure.config;

import com.jeeklee.loft.notification.infrastructure.entity.NotificationJpaEntity;
import com.jeeklee.loft.notification.infrastructure.repository.jpa.JpaNotificationRepository;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@Configuration(proxyBeanMethods = false)
@EntityScan(basePackageClasses = NotificationJpaEntity.class)
@EnableJpaRepositories(basePackageClasses = JpaNotificationRepository.class)
class NotificationJpaConfig {}
