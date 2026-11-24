package com.jeeklee.loft.identity.infrastructure.config;

import com.jeeklee.loft.identity.infrastructure.entity.UserJpaEntity;
import com.jeeklee.loft.identity.infrastructure.repository.jpa.JpaUserRepository;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/**
 * Registers identity's JPA entities and Spring Data repositories. Boot's default scan starts at
 * {@code LoftApplication}'s package ({@code com.jeeklee.loft.api}), which holds no persistence code, so each BC
 * declares its own persistence package here.
 */
@Configuration(proxyBeanMethods = false)
@EntityScan(basePackageClasses = UserJpaEntity.class)
@EnableJpaRepositories(basePackageClasses = JpaUserRepository.class)
class IdentityJpaConfig {}
