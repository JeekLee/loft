package com.jeeklee.loft.shared.setting.redis;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Redis connection settings. Passwords must never be logged. */
@ConfigurationProperties("loft.redis")
public record RedisProperties(
        @DefaultValue("localhost") String host,
        @DefaultValue("6379") int port,
        @DefaultValue("") String password,
        @DefaultValue("2s") Duration connectTimeout,
        @DefaultValue("2s") Duration commandTimeout) {
    public RedisProperties {
        if (host.isBlank() || port < 1 || port > 65535) {
            throw new IllegalArgumentException("loft.redis host/port must identify a valid endpoint");
        }
        if (connectTimeout.isNegative()
                || connectTimeout.isZero()
                || commandTimeout.isNegative()
                || commandTimeout.isZero()) {
            throw new IllegalArgumentException("loft.redis timeouts must be positive");
        }
    }

    @Override
    public String toString() {
        return "RedisProperties[host=" + host + ", port=" + port + ", password=(redacted), connectTimeout="
                + connectTimeout + ", commandTimeout=" + commandTimeout + "]";
    }
}
