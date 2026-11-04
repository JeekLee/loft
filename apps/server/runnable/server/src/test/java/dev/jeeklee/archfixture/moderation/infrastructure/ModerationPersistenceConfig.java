package dev.jeeklee.archfixture.moderation.infrastructure;

import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/** Violation: outside moderation.infrastructure.persistence (it would scan all of infrastructure). */
@Configuration(proxyBeanMethods = false)
@EntityScan
@EnableJpaRepositories
public class ModerationPersistenceConfig {}
