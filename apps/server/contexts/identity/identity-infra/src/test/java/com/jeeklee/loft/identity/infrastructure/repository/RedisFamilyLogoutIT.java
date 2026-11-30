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
class RedisFamilyLogoutIT {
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
    void wrongBearerCannotRevokeAndRepeatedLogoutIsIdempotent() {
        var family = create();
        error(() -> families.revokeBearer(family.id(), 0, "wrong"), AuthErrorCode.REFRESH_INVALID);
        assertThat(families.find(family.id())).isPresent();
        families.revokeBearer(family.id(), 0, "digest-0");
        families.revokeBearer(family.id(), 0, "digest-0");
        assertThat(families.find(family.id())).isEmpty();
    }

    @Test
    void precedingBearerRacesAndCurrentBearerRevokesWithoutAffectingOtherFamilies() {
        var family = create();
        var other = create();
        families.rotate(family.id(), 0, "digest-0", "digest-1");
        error(() -> families.revokeBearer(family.id(), 0, "digest-0"), AuthErrorCode.REFRESH_RACE);
        families.revokeBearer(family.id(), 1, "digest-1");
        assertThat(families.find(family.id())).isEmpty();
        assertThat(families.find(other.id())).isPresent();
        error(() -> families.rotate(family.id(), 1, "digest-1", "digest-2"), AuthErrorCode.REFRESH_EXPIRED);
    }

    @Test
    void unverifiableOlderLogoutBearerIsInvalidWithoutMutation() {
        var family = create();
        families.rotate(family.id(), 0, "digest-0", "digest-1");
        families.rotate(family.id(), 1, "digest-1", "digest-2");
        error(() -> families.revokeBearer(family.id(), 0, "digest-0"), AuthErrorCode.REFRESH_INVALID);
        assertThat(families.find(family.id())).isPresent();
    }
}
