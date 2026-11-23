package com.jeeklee.loft.moderation.infrastructure.persistence;

import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/** Registers moderation's JPA entities and Spring Data repositories (per-BC convention, {@code IdentityJpaConfig}). */
@Configuration(proxyBeanMethods = false)
@EntityScan(basePackageClasses = ReportJpaEntity.class)
@EnableJpaRepositories(basePackageClasses = JpaReportRepository.class)
class ModerationJpaConfig {}
