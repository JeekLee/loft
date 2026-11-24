package com.jeeklee.archfixture.track.infrastructure.config;

import com.jeeklee.archfixture.track.infrastructure.entity.TrackJpaEntity;
import com.jeeklee.archfixture.track.infrastructure.repository.jpa.JpaTrackRepository;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/** Allowed: the per-BC convention, scanning exactly its own persistence package. */
@Configuration(proxyBeanMethods = false)
@EntityScan(basePackageClasses = TrackJpaEntity.class)
@EnableJpaRepositories(basePackageClasses = JpaTrackRepository.class)
public class TrackJpaConfig {}
