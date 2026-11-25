package com.jeeklee.loft.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.boot.actuate.autoconfigure.health.HealthEndpointAutoConfiguration;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthEndpoint;
import org.springframework.boot.actuate.health.HealthEndpointGroups;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.boot.actuate.health.Status;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class RedisHealthConfigTest {
    @Test
    void aggregateSkipsRedisButPrivateGroupStillChecksItAndOtherFailuresRemainVisible() {
        var redisCalls = new AtomicInteger();
        var dbDown = new java.util.concurrent.atomic.AtomicBoolean();
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(HealthEndpointAutoConfiguration.class))
                .withUserConfiguration(RedisHealthConfig.class)
                .withPropertyValues("management.endpoint.health.group.redis.include=redis")
                .withBean("redisHealthIndicator", HealthIndicator.class, () -> () -> {
                    redisCalls.incrementAndGet();
                    return Health.down().build();
                })
                .withBean(
                        "dbHealthIndicator",
                        HealthIndicator.class,
                        () -> () -> dbDown.get()
                                ? Health.down().build()
                                : Health.up().build())
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var endpoint = context.getBean(HealthEndpoint.class);
                    assertThat(endpoint.health().getStatus()).isEqualTo(Status.UP);
                    assertThat(redisCalls).hasValue(0);
                    assertThat(endpoint.healthForPath("redis").getStatus()).isEqualTo(Status.DOWN);
                    assertThat(redisCalls).hasValue(1);
                    var groups = context.getBean(HealthEndpointGroups.class);
                    assertThat(groups.getPrimary().isMember("redis")).isFalse();
                    assertThat(groups.getPrimary().isMember("db")).isTrue();
                    assertThat(groups.get("redis").isMember("redis")).isTrue();
                    dbDown.set(true);
                    assertThat(endpoint.health().getStatus()).isEqualTo(Status.DOWN);
                    assertThat(redisCalls).hasValue(1);
                });
    }
}
