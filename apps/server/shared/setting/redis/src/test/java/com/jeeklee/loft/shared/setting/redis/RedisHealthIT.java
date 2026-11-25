package com.jeeklee.loft.shared.setting.redis;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.actuate.data.redis.RedisHealthIndicator;
import org.springframework.boot.actuate.health.Status;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.utility.DockerImageName;

/** Opt-in real connection/authentication/health proof; excluded from test/build by the integration tag. */
@Tag("integration")
class RedisHealthIT {
    @Test
    void authenticatesAgainstTheProductionPatchAndReportsStoppedRedisDown() {
        // Same exact patch, with platform selection so developer machines need not be arm64.
        try (var redis = new GenericContainer<>(DockerImageName.parse("redis:7.4.12-alpine3.22"))
                .withExposedPorts(6379)
                .withCopyToContainer(
                        Transferable.of(
                                "requirepass deadc0de\nmaxmemory 128mb\nmaxmemory-policy noeviction\nappendonly no\nsave \"\"\n",
                                0644),
                        "/tmp/redis.conf")
                .withCommand("redis-server", "/tmp/redis.conf")) {
            redis.start();
            new ApplicationContextRunner()
                    .withUserConfiguration(RedisConfiguration.class)
                    .withPropertyValues(
                            "loft.redis.host=" + redis.getHost(),
                            "loft.redis.port=" + redis.getMappedPort(6379),
                            "loft.redis.password=deadc0de",
                            "loft.redis.command-timeout=250ms",
                            "loft.redis.connect-timeout=250ms")
                    .run(context -> {
                        assertThat(context).hasNotFailed();
                        var health = new RedisHealthIndicator(context.getBean(RedisConnectionFactory.class));
                        assertThat(health.health().getStatus()).isEqualTo(Status.UP);
                        redis.stop();
                        assertThat(health.health().getStatus()).isEqualTo(Status.DOWN);
                    });
        }
    }
}
