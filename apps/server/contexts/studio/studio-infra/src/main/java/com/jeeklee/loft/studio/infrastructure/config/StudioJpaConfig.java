package com.jeeklee.loft.studio.infrastructure.config;

import com.jeeklee.loft.studio.infrastructure.entity.StudioJpaEntity;
import com.jeeklee.loft.studio.infrastructure.repository.jpa.JpaStudioRepository;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/** Registers the studio BC's JPA entities and Spring Data repositories (this package only, like IdentityJpaConfig). */
@Configuration(proxyBeanMethods = false)
@EntityScan(basePackageClasses = StudioJpaEntity.class)
@EnableJpaRepositories(basePackageClasses = JpaStudioRepository.class)
class StudioJpaConfig {}
