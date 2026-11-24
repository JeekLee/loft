package com.jeeklee.loft.bulletin.infrastructure.config;

import com.jeeklee.loft.bulletin.infrastructure.entity.NoticeJpaEntity;
import com.jeeklee.loft.bulletin.infrastructure.repository.jpa.JpaNoticeRepository;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/** Registers the bulletin BC's JPA entities and Spring Data repositories (this package only, like IdentityJpaConfig). */
@Configuration(proxyBeanMethods = false)
@EntityScan(basePackageClasses = NoticeJpaEntity.class)
@EnableJpaRepositories(basePackageClasses = JpaNoticeRepository.class)
class BulletinJpaConfig {
    @org.springframework.context.annotation.Bean
    java.util.random.RandomGenerator noticeIdGeneratorRandom() {
        return new java.security.SecureRandom();
    }
}
