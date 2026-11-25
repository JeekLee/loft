package com.jeeklee.loft.shared.setting.redis;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class RedisPropertiesTest {
    private final ApplicationContextRunner runner =
            new ApplicationContextRunner().withUserConfiguration(RedisConfiguration.class);

    @Test
    void bindsWithoutConnectingAndRedactsPassword() {
        runner.withPropertyValues(
                        "loft.redis.host=redis.invalid",
                        "loft.redis.port=16379",
                        "loft.redis.password=test-secret-never-log",
                        "loft.redis.connect-timeout=750ms",
                        "loft.redis.command-timeout=1s")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var properties = context.getBean(RedisProperties.class);
                    assertThat(properties.host()).isEqualTo("redis.invalid");
                    assertThat(properties.port()).isEqualTo(16379);
                    assertThat(properties.password()).isEqualTo("test-secret-never-log");
                    assertThat(properties.connectTimeout()).isEqualTo(Duration.ofMillis(750));
                    assertThat(properties.commandTimeout()).isEqualTo(Duration.ofSeconds(1));
                    assertThat(properties.toString())
                            .doesNotContain(properties.password())
                            .contains("redacted");
                });
    }

    @Test
    void rejectsUnboundedTimeout() {
        runner.withPropertyValues("loft.redis.command-timeout=0s")
                .run(context -> assertThat(context).hasFailed());
    }
}
