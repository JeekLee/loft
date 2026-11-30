package com.jeeklee.loft.api.config;

import io.micrometer.core.instrument.MeterRegistry;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.springframework.context.SmartLifecycle;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;

/** Private actuator gauges sampled away from request threads; no bearer/key labels. */
@Configuration(proxyBeanMethods = false)
public class AuthRedisObservationConfig {
    @Bean
    RedisAuthSampler redisAuthSampler(StringRedisTemplate redis, MeterRegistry registry) {
        return new RedisAuthSampler(redis, registry);
    }

    public static final class RedisAuthSampler implements SmartLifecycle {
        private final StringRedisTemplate stringRedisTemplate;
        private final Map<String, Double> values = new ConcurrentHashMap<>();
        private @org.jspecify.annotations.Nullable ScheduledExecutorService executor;

        RedisAuthSampler(StringRedisTemplate redis, MeterRegistry registry) {
            this.stringRedisTemplate = redis;
            for (String name : new String[] {
                "used_memory",
                "maxmemory",
                "used_memory_rss",
                "evicted_keys",
                "oom_errors",
                "uptime_seconds",
                "auth_keys",
                "available"
            }) {
                values.put(name, Double.NaN);
                registry.gauge("auth_redis_" + name, values, map -> map.get(name));
            }
        }

        void sample() {
            try {
                Properties info = stringRedisTemplate.execute((RedisCallback<Properties>)
                        connection -> connection.serverCommands().info());
                if (info == null) throw new IllegalStateException("Redis observations unavailable");
                for (String name : new String[] {"used_memory", "maxmemory", "used_memory_rss", "evicted_keys"})
                    values.put(name, Double.parseDouble(info.getProperty(name, "NaN")));
                values.put("uptime_seconds", Double.parseDouble(info.getProperty("uptime_in_seconds", "NaN")));
                String oom = info.getProperty("errorstat_OOM", "count=0");
                values.put(
                        "oom_errors",
                        Double.parseDouble(oom.substring("count=".length()).split(",")[0]));
                long count = 0;
                try (var keys = stringRedisTemplate.scan(org.springframework.data.redis.core.ScanOptions.scanOptions()
                        .match("loft:auth:v1:*")
                        .count(500)
                        .build())) {
                    while (keys.hasNext()) {
                        keys.next();
                        count++;
                    }
                }
                values.put("auth_keys", (double) count);
                values.put("available", 1.0);
            } catch (RuntimeException ignored) {
                values.replaceAll((name, value) -> name.equals("available") ? 0.0 : Double.NaN);
            }
        }

        @Override
        public synchronized void start() {
            if (executor != null) return;
            executor = Executors.newSingleThreadScheduledExecutor(task -> {
                Thread thread = new Thread(task, "auth-redis-observations");
                thread.setDaemon(true);
                return thread;
            });
            executor.scheduleWithFixedDelay(this::sample, 0, 30, TimeUnit.SECONDS);
        }

        @Override
        public synchronized void stop() {
            if (executor != null) {
                executor.shutdownNow();
                executor = null;
            }
        }

        @Override
        public synchronized boolean isRunning() {
            return executor != null;
        }
    }
}
