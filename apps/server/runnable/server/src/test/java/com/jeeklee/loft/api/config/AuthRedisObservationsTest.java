package com.jeeklee.loft.api.config;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;

class AuthRedisObservationsTest {
    @Test
    void samplesPrivateCapacitySignalsAndRecoversAfterDependencyFailure() {
        var redis = mock(StringRedisTemplate.class);
        var registry = new SimpleMeterRegistry();
        var sampler = new AuthRedisObservationConfig.RedisAuthSampler(redis, registry);
        var info = new Properties();
        info.setProperty("used_memory", "7000");
        info.setProperty("maxmemory", "10000");
        info.setProperty("used_memory_rss", "8000");
        info.setProperty("evicted_keys", "0");
        info.setProperty("uptime_in_seconds", "100");
        info.setProperty("errorstat_OOM", "count=1");
        when(redis.execute(any(RedisCallback.class))).thenReturn(info);
        @SuppressWarnings("unchecked")
        Cursor<String> cursor = mock(Cursor.class);
        when(redis.scan(any(ScanOptions.class))).thenReturn(cursor);
        when(cursor.hasNext()).thenReturn(false);
        sampler.sample();
        assertThat(registry.get("auth_redis_used_memory").gauge().value()).isEqualTo(7000);
        assertThat(registry.get("auth_redis_oom_errors").gauge().value()).isOne();
        assertThat(registry.get("auth_redis_available").gauge().value()).isOne();
        when(redis.execute(any(RedisCallback.class)))
                .thenThrow(new IllegalStateException("private connection diagnostic"));
        sampler.sample();
        assertThat(registry.get("auth_redis_available").gauge().value()).isZero();
        assertThat(registry.get("auth_redis_used_memory").gauge().value()).isNaN();
        when(redis.execute(any(RedisCallback.class))).thenReturn(info);
        sampler.sample();
        assertThat(registry.get("auth_redis_available").gauge().value()).isOne();
        assertThat(registry.getMeters())
                .allSatisfy(meter -> assertThat(meter.getId().getTags()).isEmpty());
    }
}
