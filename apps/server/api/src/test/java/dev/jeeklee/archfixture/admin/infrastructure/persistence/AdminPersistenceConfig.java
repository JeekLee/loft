package dev.jeeklee.archfixture.admin.infrastructure.persistence;

import dev.jeeklee.archfixture.media.infrastructure.persistence.MediaJpaEntity;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/** Violation: scans another BC (media) and a package outside admin.infrastructure.persistence. */
@Configuration(proxyBeanMethods = false)
@EntityScan(basePackageClasses = MediaJpaEntity.class)
@EnableJpaRepositories(basePackages = "dev.jeeklee.archfixture.admin.infrastructure")
public class AdminPersistenceConfig {}
