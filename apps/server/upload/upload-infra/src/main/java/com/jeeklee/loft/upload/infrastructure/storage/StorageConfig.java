package com.jeeklee.loft.upload.infrastructure.storage;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The object store behind uploads: the local one unless {@code loft.storage.kind} says otherwise (P3: {@code oci}). */
@Slf4j
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(StorageProperties.class)
class StorageConfig {

    @Bean
    @ConditionalOnProperty(name = "loft.storage.kind", havingValue = "local", matchIfMissing = true)
    LocalObjectStore localObjectStore(StorageProperties properties, Clock clock) {
        StorageProperties.Local local = properties.local();
        Path dir = local.dir().isBlank()
                ? Path.of(System.getProperty("java.io.tmpdir"), "loft-storage")
                : Path.of(local.dir());
        byte[] secret;
        if (local.secret().isBlank()) {
            secret = new byte[32];
            new SecureRandom().nextBytes(secret);
        } else {
            secret = local.secret().getBytes(StandardCharsets.UTF_8);
        }
        log.info("Uploads are stored locally in {}", dir.toAbsolutePath());
        return new LocalObjectStore(dir, secret, clock);
    }
}
