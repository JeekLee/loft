package com.jeeklee.loft.identity.infrastructure.repository;

import com.jeeklee.loft.identity.application.enums.AuthErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.util.Properties;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;

/** Reserve headroom for existing-family rotation/revocation; call only before new auth keys. */
public final class AuthMemoryAdmission {
    private final StringRedisTemplate redisTemplate;

    public AuthMemoryAdmission(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    public void requireCapacity() {
        try {
            Properties memory = redisTemplate.execute((RedisCallback<Properties>)
                    connection -> connection.serverCommands().info("memory"));
            if (memory == null) throw new IllegalStateException("Memory admission unavailable");
            long used = Long.parseLong(memory.getProperty("used_memory", "-1"));
            long maximum = Long.parseLong(memory.getProperty("maxmemory", "0"));
            if (used < 0 || maximum <= 0 || (double) used / maximum >= 0.85)
                throw new IllegalStateException("Memory admission refused");
        } catch (RuntimeException ignored) {
            throw ExceptionCreator.create(AuthErrorCode.AUTH_UNAVAILABLE);
        }
    }
}
