package com.jeeklee.loft.playback.infrastructure.config;

import com.jeeklee.loft.playback.infrastructure.entity.PlaybackItemJpaEntity;
import com.jeeklee.loft.playback.infrastructure.repository.jpa.JpaPlaybackItemRepository;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/** Registers playback's JPA entities and Spring Data repositories (per-BC convention, {@code IdentityJpaConfig}). */
@Configuration(proxyBeanMethods = false)
@EntityScan(basePackageClasses = PlaybackItemJpaEntity.class)
@EnableJpaRepositories(basePackageClasses = JpaPlaybackItemRepository.class)
class PlaybackJpaConfig {
    @org.springframework.context.annotation.Bean
    java.util.random.RandomGenerator itemIdGeneratorRandom() {
        return new java.security.SecureRandom();
    }
}
