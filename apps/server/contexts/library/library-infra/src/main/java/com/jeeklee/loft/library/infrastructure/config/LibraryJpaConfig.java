package com.jeeklee.loft.library.infrastructure.config;

import com.jeeklee.loft.library.infrastructure.entity.TrackJpaEntity;
import com.jeeklee.loft.library.infrastructure.repository.jpa.JpaTrackRepository;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/** Registers library's Track hierarchy JPA entities and Spring Data repositories (per-BC convention, {@code IdentityJpaConfig}). */
@Configuration(proxyBeanMethods = false)
@EntityScan(basePackageClasses = TrackJpaEntity.class)
@EnableJpaRepositories(basePackageClasses = JpaTrackRepository.class)
class LibraryJpaConfig {}
