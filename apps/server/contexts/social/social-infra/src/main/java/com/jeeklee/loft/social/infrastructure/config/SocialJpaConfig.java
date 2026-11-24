package com.jeeklee.loft.social.infrastructure.config;

import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/** Registers social's JPA entities and repositories, including persistence sub-packages. */
@Configuration(proxyBeanMethods = false)
@EntityScan(basePackages = "com.jeeklee.loft.social.infrastructure.entity")
@EnableJpaRepositories(basePackages = "com.jeeklee.loft.social.infrastructure.repository.jpa")
class SocialJpaConfig {}
