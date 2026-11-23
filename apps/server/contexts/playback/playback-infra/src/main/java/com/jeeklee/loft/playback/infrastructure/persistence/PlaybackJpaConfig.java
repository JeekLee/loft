package com.jeeklee.loft.playback.infrastructure.persistence;

import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/** Registers playback's JPA entities and Spring Data repositories (per-BC convention, {@code IdentityJpaConfig}). */
@Configuration(proxyBeanMethods = false)
@EntityScan(basePackageClasses = PlaybackItemJpaEntity.class)
@EnableJpaRepositories(basePackageClasses = JpaPlaybackItemRepository.class)
class PlaybackJpaConfig {}
