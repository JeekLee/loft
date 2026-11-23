package com.jeeklee.loft.social.infrastructure.persistence;

import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/** Registers social's JPA entities and repositories, including persistence sub-packages. */
@Configuration(proxyBeanMethods = false)
@EntityScan(basePackageClasses = SocialJpaConfig.class)
@EnableJpaRepositories(basePackageClasses = SocialJpaConfig.class)
class SocialJpaConfig {}
