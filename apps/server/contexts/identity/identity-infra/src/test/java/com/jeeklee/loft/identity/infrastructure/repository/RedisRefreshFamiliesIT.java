package com.jeeklee.loft.identity.infrastructure.repository;

import static org.assertj.core.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.identity.application.dto.RefreshFamily;
import com.jeeklee.loft.identity.application.enums.AuthErrorCode;
import com.jeeklee.loft.shared.exception.AbstractException;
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
class RedisRefreshFamiliesIT {
    private static final String IMAGE =
            "redis:7.4.12-alpine3.22@sha256:52d1ea8a654b10f06af3ecda4e9dbcd035c7868b5c49ee7975de917f81de13db";
    private static final String PASSWORD = "integration-only-password";
    private static GenericContainer<?> redis;
    private static LettuceConnectionFactory connectionFactory;
    private static StringRedisTemplate template;
    private static RedisRefreshFamilies families;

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
        families = new RedisRefreshFamilies(template, new ObjectMapper());
    }

    @AfterAll
    static void stop() {
        if (connectionFactory != null) connectionFactory.destroy();
        if (redis != null) redis.stop();
    }

    private RefreshFamily create() {
        Instant now = Instant.now();
        var family = new RefreshFamily(
                UUID.randomUUID().toString(),
                UUID.randomUUID().toString(),
                7,
                now,
                now.plus(Duration.ofDays(30)),
                0,
                "digest-0");
        families.create(family);
        return family;
    }

    private void error(Runnable action, AuthErrorCode code) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(
                        AbstractException.class, e -> assertThat(e.errorCode()).isEqualTo(code));
    }

    @Test
    void concurrentRotationHasExactlyOneSuccessorAndPreservesExpiry() throws Exception {
        var family = create();
        String key = "loft:auth:v1:family:" + family.id();
        long ttl = Objects.requireNonNull(template.getExpire(key, TimeUnit.MILLISECONDS));
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(8)) {
            List<Future<String>> results = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                String successor = "digest-" + (i + 1);
                results.add(executor.submit(() -> {
                    start.await();
                    try {
                        families.rotate(family.id(), 0, "digest-0", successor);
                        return "ok";
                    } catch (AbstractException e) {
                        return e.errorCode().getCode();
                    }
                }));
            }
            start.countDown();
            List<String> outcomes = new ArrayList<>();
            for (var result : results) outcomes.add(result.get(10, TimeUnit.SECONDS));
            assertThat(outcomes.stream().filter("ok"::equals).count()).isEqualTo(1);
            assertThat(outcomes.stream()
                            .filter(AuthErrorCode.REFRESH_RACE.getCode()::equals)
                            .count())
                    .isEqualTo(7);
        }
        var stored = families.find(family.id()).orElseThrow();
        assertThat(stored.generation()).isEqualTo(1);
        assertThat(stored.absoluteExpiresAt().toEpochMilli())
                .isEqualTo(family.absoluteExpiresAt().toEpochMilli());
        assertThat(template.getExpire(key, TimeUnit.MILLISECONDS)).isBetween(ttl - 15000, ttl);
        Thread.sleep(3100);
        error(() -> families.rotate(family.id(), 0, "digest-0", "unused"), AuthErrorCode.REFRESH_REUSED);
        assertThat(families.find(family.id())).isEmpty();
    }

    @Test
    void onlyPreviousGenerationGetsGraceAndWrongDigestsNeverRotate() {
        var family = create();
        error(() -> families.rotate(family.id(), 1, "digest-0", "bad"), AuthErrorCode.REFRESH_INVALID);
        error(() -> families.rotate(family.id(), 0, "wrong", "bad"), AuthErrorCode.REFRESH_INVALID);
        assertThat(families.find(family.id()).orElseThrow().generation()).isZero();
        families.rotate(family.id(), 0, "digest-0", "digest-1");
        error(() -> families.rotate(family.id(), 0, "digest-0", "unused"), AuthErrorCode.REFRESH_RACE);
        families.rotate(family.id(), 1, "digest-1", "digest-2");
        error(() -> families.rotate(family.id(), 0, "digest-0", "unused"), AuthErrorCode.REFRESH_REUSED);
        assertThat(families.find(family.id())).isEmpty();
    }

    @Test
    void expiredAndRevokedFamiliesCannotBeResurrected() {
        var family = create();
        families.revoke(family.id());
        error(() -> families.rotate(family.id(), 0, "digest-0", "bad"), AuthErrorCode.REFRESH_EXPIRED);
        var expired = new RefreshFamily(
                UUID.randomUUID().toString(),
                family.userId(),
                0,
                Instant.now().minusSeconds(10),
                Instant.now().minusSeconds(1),
                0,
                "digest");
        error(() -> families.create(expired), AuthErrorCode.REFRESH_INVALID);
        assertThat(families.find(expired.id())).isEmpty();
    }
}
