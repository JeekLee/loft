package com.jeeklee.loft.upload.infrastructure.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code loft.storage.*}: which object store holds uploads.
 *
 * @param kind {@code local} (default: development, tests, e2e) or {@code oci} (production, M5 P3)
 * @param local the local store's settings
 */
@ConfigurationProperties("loft.storage")
public record StorageProperties(
        @DefaultValue("local") String kind, @DefaultValue Local local) {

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
}
