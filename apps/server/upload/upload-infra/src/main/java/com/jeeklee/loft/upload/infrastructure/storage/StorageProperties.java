package com.jeeklee.loft.upload.infrastructure.storage;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code loft.storage.*}: which object store holds uploads.
 *
 * @param kind {@code local} (default: development, tests, e2e) or {@code oci} (production, M5 P3)
 * @param local the local store's settings
 * @param oci the OCI store's settings (read only when {@code kind=oci})
 */
@ConfigurationProperties("loft.storage")
public record StorageProperties(
        @DefaultValue("local") String kind,
        @DefaultValue Local local,
        @DefaultValue Oci oci) {

    /**
     * The local store's directory and URL secret.
     *
     * @param dir where objects are written; empty = {@code <java.io.tmpdir>/loft-storage}
     * @param secret the HMAC key of read URLs; empty = random per boot. Never logged.
     */
    public record Local(
            @DefaultValue("") String dir, @DefaultValue("") String secret) {

        @Override
        public String toString() {
            return "Local[dir=" + dir + ", secret=" + (secret.isEmpty() ? "(random)" : "(set)") + "]";
        }
    }

    /**
     * OCI Object Storage, authenticated as the VM's instance principal (no keys here). None of these are secrets.
     *
     * @param namespace the tenancy's Object Storage namespace ({@code LOFT_STORAGE_OCI_NAMESPACE})
     * @param bucket the private uploads bucket ({@code LOFT_STORAGE_OCI_BUCKET}, production {@code loft-uploads-prod})
     * @param region the region id ({@code LOFT_STORAGE_OCI_REGION}, e.g. {@code ap-chuncheon-1})
     * @param endpoint the origin read URLs point at; empty = {@code https://<namespace>.objectstorage.<region>.oci.
     *     customer-oci.com}. The web CSP names this origin for media and images.
     * @param parCleanupInterval how often expired read PARs are deleted (default daily)
     * @param parCleanupFirstDelay the first cleanup after start
     */
    public record Oci(
            @DefaultValue("") String namespace,
            @DefaultValue("") String bucket,
            @DefaultValue("") String region,
            @DefaultValue("") String endpoint,
            @DefaultValue("24h") Duration parCleanupInterval,
            @DefaultValue("10m") Duration parCleanupFirstDelay) {}
}
