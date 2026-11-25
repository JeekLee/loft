package com.jeeklee.loft.shared.setting.redis;

import io.lettuce.core.ClientOptions;
import io.lettuce.core.SocketOptions;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;

/** Lazy connections: startup and unit tests do not require a reachable Redis. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(RedisProperties.class)
public class RedisConfiguration {
    @Bean
    LettuceConnectionFactory redisConnectionFactory(RedisProperties properties) {
        var server = new RedisStandaloneConfiguration(properties.host(), properties.port());
        if (!properties.password().isEmpty()) {
            server.setPassword(properties.password());
        }
        var options = ClientOptions.builder()
                .socketOptions(SocketOptions.builder()
                        .connectTimeout(properties.connectTimeout())
                        .build())
                .build();
        var client = LettuceClientConfiguration.builder()
                .clientOptions(options)
                .commandTimeout(properties.commandTimeout())
                .build();
        return new LettuceConnectionFactory(server, client);
    }
}
