package com.jeeklee.archfixture.admin.infrastructure.persistence;

import com.jeeklee.archfixture.upload.infrastructure.persistence.UploadJpaEntity;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/** Violation: scans another BC (upload) and a package outside admin.infrastructure.persistence. */
@Configuration(proxyBeanMethods = false)
@EntityScan(basePackageClasses = UploadJpaEntity.class)
@EnableJpaRepositories(basePackages = "com.jeeklee.archfixture.admin.infrastructure")
public class AdminJpaConfig {}
