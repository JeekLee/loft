package com.jeeklee.loft.track.infrastructure.config;

import com.jeeklee.loft.track.infrastructure.entity.TrackJpaEntity;
import com.jeeklee.loft.track.infrastructure.repository.jpa.JpaTrackRepository;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/** Registers track's Track hierarchy JPA entities and Spring Data repositories (per-BC convention, {@code IdentityJpaConfig}). */
@Configuration(proxyBeanMethods = false)
@EntityScan(basePackageClasses = TrackJpaEntity.class)
@EnableJpaRepositories(basePackageClasses = JpaTrackRepository.class)
class TrackJpaConfig {
    @org.springframework.context.annotation.Bean
    java.util.random.RandomGenerator trackIdGeneratorRandom() {
        return new java.security.SecureRandom();
    }

    @org.springframework.context.annotation.Bean
    java.nio.file.Path trackStaging() {
        return java.nio.file.Path.of(System.getProperty("java.io.tmpdir"));
    }
}
