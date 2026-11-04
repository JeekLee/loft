package com.jeeklee.archfixture.media.infrastructure.persistence;

import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/** Allowed: the per-BC convention, scanning exactly its own persistence package. */
@Configuration(proxyBeanMethods = false)
@EntityScan(basePackageClasses = MediaJpaEntity.class)
@EnableJpaRepositories(basePackageClasses = MediaJpaRepository.class)
public class MediaPersistenceConfig {}
