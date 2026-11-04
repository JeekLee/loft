package dev.jeeklee.archfixture.voice.infrastructure.persistence;

import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/** Violation: a persistence config not named VoicePersistenceConfig. */
@Configuration(proxyBeanMethods = false)
@EntityScan
@EnableJpaRepositories
public class VoiceJpaSetup {}
