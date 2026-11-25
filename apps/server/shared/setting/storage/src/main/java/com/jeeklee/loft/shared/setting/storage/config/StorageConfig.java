package com.jeeklee.loft.shared.setting.storage.config;

import com.jeeklee.loft.shared.setting.storage.local.LocalObjectStore;
import com.jeeklee.loft.shared.setting.storage.oci.OciObjectStore;
import com.jeeklee.loft.shared.setting.storage.oci.SdkOciStorageClient;
import com.jeeklee.loft.shared.setting.storage.scheduler.OciParCleanup;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The object store behind uploads, chosen by {@code loft.storage.kind}: {@code local} (default; never touches OCI) or
 * {@code oci} (production). Any other kind, or {@code oci} without its settings, stops the startup with a message
 * naming what is missing.
 */
@Slf4j
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(StorageProperties.class)
@RequiredArgsConstructor
class StorageConfig implements org.springframework.beans.factory.InitializingBean {

    private static final String KIND = "loft.storage.kind";

    @Bean
    @ConditionalOnProperty(name = KIND, havingValue = "local", matchIfMissing = true)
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
        return new LocalObjectStore(
                dir.toAbsolutePath().normalize(),
                new javax.crypto.spec.SecretKeySpec(secret.clone(), "HmacSHA256"),
                clock);
    }

    @Bean
    @ConditionalOnProperty(name = KIND, havingValue = "oci")
    SdkOciStorageClient sdkOciStorageClient(StorageProperties properties, Clock clock) {
        StorageProperties.Oci oci = requireOci(properties.oci());
        return new SdkOciStorageClient(
                oci.namespace(), oci.bucket(), clock, SdkOciStorageClient.instancePrincipal(oci.region()));
    }

    @Bean
    @ConditionalOnProperty(name = KIND, havingValue = "oci")
    OciObjectStore ociObjectStore(SdkOciStorageClient client, StorageProperties properties, Clock clock) {
        StorageProperties.Oci oci = properties.oci();
        // The web CSP (apps/web/nginx/security-headers.conf) names exactly this origin, so it is not configurable.
        URI endpoint =
                URI.create("https://" + oci.namespace() + ".objectstorage." + oci.region() + ".oci.customer-oci.com");
        log.info("Uploads are stored in OCI bucket {} ({}), read URLs on {}", oci.bucket(), oci.region(), endpoint);
        return new OciObjectStore(client, endpoint, clock);
    }

    @Bean
    @ConditionalOnProperty(name = KIND, havingValue = "oci")
    OciParCleanup ociParCleanup(OciObjectStore store, SdkOciStorageClient client, StorageProperties properties) {
        return new OciParCleanup(
                store,
                client::started,
                properties.oci().parCleanupFirstDelay(),
                properties.oci().parCleanupInterval());
    }

    @Bean(name = "storageHealthIndicator")
    @ConditionalOnProperty(name = KIND, havingValue = "local", matchIfMissing = true)
    HealthIndicator localStorageHealth() {
        return () -> Health.up().build();
    }

    @Bean(name = "storageHealthIndicator")
    @ConditionalOnProperty(name = KIND, havingValue = "oci")
    HealthIndicator ociStorageHealth(SdkOciStorageClient client) {
        return () -> {
            try {
                client.checkBucket();
                return Health.up().build();
            } catch (RuntimeException e) {
                // Public health is status only, even for authenticated users: no bucket, principal or exception.
                return Health.down().build();
            }
        };
    }

    private static StorageProperties.Oci requireOci(StorageProperties.Oci oci) {
        List<String> missing = new ArrayList<>();
        if (oci.namespace().isBlank()) {
            missing.add("loft.storage.oci.namespace (LOFT_STORAGE_OCI_NAMESPACE)");
        }
        if (oci.bucket().isBlank()) {
            missing.add("loft.storage.oci.bucket (LOFT_STORAGE_OCI_BUCKET)");
        }
        if (oci.region().isBlank()) {
            missing.add("loft.storage.oci.region (LOFT_STORAGE_OCI_REGION)");
        }
        if (!missing.isEmpty()) {
            throw new IllegalStateException(KIND + "=oci needs " + String.join(", ", missing));
        }
        return oci;
    }

    private final StorageProperties storageProperties;

    @Override
    public void afterPropertiesSet() {

        if (!storageProperties.kind().equals("local")
                && !storageProperties.kind().equals("oci")) {
            throw new IllegalStateException(
                    KIND + " must be 'local' or 'oci' (LOFT_STORAGE_KIND), not '" + storageProperties.kind() + "'");
        }
    }
}
