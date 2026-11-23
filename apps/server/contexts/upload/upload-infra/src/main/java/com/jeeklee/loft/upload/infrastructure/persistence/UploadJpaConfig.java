package com.jeeklee.loft.upload.infrastructure.persistence;

import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/** Registers upload's JPA entities and Spring Data repositories (per-BC convention, {@code IdentityJpaConfig}). */
@Configuration(proxyBeanMethods = false)
@EntityScan(basePackageClasses = UploadJpaEntity.class)
@EnableJpaRepositories(basePackageClasses = JpaUploadRepository.class)
class UploadJpaConfig {}
