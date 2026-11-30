package com.jeeklee.loft.identity.infrastructure.repository;

import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.identity.application.dto.OAuthContext;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

/** Integration-only: exact production image, auth, no persistence and noeviction. */
@Tag("integration")
class RedisOAuthContextsIT {
    private static final String IMAGE =
            "redis:7.4.12-alpine3.22@sha256:52d1ea8a654b10f06af3ecda4e9dbcd035c7868b5c49ee7975de917f81de13db";
    private static final String PASSWORD = "integration-only-password";
    private static GenericContainer<?> redis;
    private static LettuceConnectionFactory connectionFactory;
    private static StringRedisTemplate template;
    private static RedisOAuthContexts contexts;

    @BeforeAll
    static void start() {
        redis = new GenericContainer<>(DockerImageName.parse(IMAGE))
                .withExposedPorts(6379)
                .withCommand(
                        "redis-server",
                        "--requirepass",
                        PASSWORD,
                        "--maxmemory",
                        "128mb",
                        "--maxmemory-policy",
                        "noeviction",
                        "--appendonly",
                        "no",
                        "--save",
                        "");
        redis.start();
        var config = new org.springframework.data.redis.connection.RedisStandaloneConfiguration(
                redis.getHost(), redis.getMappedPort(6379));
        config.setPassword(PASSWORD);
        connectionFactory = new LettuceConnectionFactory(config);
        connectionFactory.afterPropertiesSet();
        template = new StringRedisTemplate(connectionFactory);
        contexts = new RedisOAuthContexts(
                template,
                org.springframework.http.converter.json.Jackson2ObjectMapperBuilder.json()
                        .build());
    }

    @AfterAll
    static void stop() {
        if (connectionFactory != null) connectionFactory.destroy();
        if (redis != null) redis.stop();
    }

    private OAuthContext create() {
        Instant now = Instant.now();
        var c = new OAuthContext(
                com.jeeklee.loft.identity.application.service.TokenIssuance.digest(
                        UUID.randomUUID().toString()),
                "v".repeat(43),
                "n".repeat(32),
                "b".repeat(64),
                "https://loft.test/login/oauth2/code/google",
                now,
                now.plusSeconds(600));
        contexts.create(c);
        return c;
    }

    @Test
    void bindingMismatchDoesNotConsumeAndConcurrentCallbacksHaveOneWinner() throws Exception {
        var c = create();
        assertThat(contexts.consume(c.stateDigest(), "c".repeat(64))).isEmpty();
        assertThat(contexts.consume("c".repeat(64), c.bindingDigest())).isEmpty();
        var executor = Executors.newFixedThreadPool(8);
        try {
            var barrier = new CyclicBarrier(8);
            var jobs = new ArrayList<Future<Boolean>>();
            for (int i = 0; i < 8; i++)
                jobs.add(executor.submit(() -> {
                    barrier.await();
                    return contexts.consume(c.stateDigest(), c.bindingDigest()).isPresent();
                }));
            int winners = 0;
            for (var job : jobs) if (job.get()) winners++;
            assertThat(winners).isEqualTo(1);
            assertThat(contexts.consume(c.stateDigest(), c.bindingDigest())).isEmpty();
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void ttlExpiryAndBoundedKey() throws Exception {
        var c = create();
        String key = "loft:auth:v1:oauth:" + c.stateDigest();
        assertThat(template.getExpire(key)).isBetween(598L, 600L);
        template.expire(key, Duration.ofMillis(10));
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        while (Boolean.TRUE.equals(template.hasKey(key)) && System.nanoTime() < deadline) Thread.sleep(10);
        assertThat(contexts.consume(c.stateDigest(), c.bindingDigest())).isEmpty();
        assertThat(contexts.consume("x".repeat(10000), c.bindingDigest())).isEmpty();
    }
}
