package com.jeeklee.archfixture.studio.infrastructure.persistence;

import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/** Violation: the pre-ADR-0011 name; a BC's JPA config is named StudioJpaConfig. */
@Configuration(proxyBeanMethods = false)
@EntityScan
@EnableJpaRepositories
public class StudioPersistenceConfig {}
