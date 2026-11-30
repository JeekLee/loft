package com.jeeklee.loft.support;

import org.springframework.boot.autoconfigure.jdbc.JdbcConnectionDetails;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * One PostgreSQL container per JVM, shared by every cached Spring test context.
 *
 * <p>The container is started here, not by Spring, and only its connection details are published as
 * a bean. A container bean (even with {@code @Bean(destroyMethod = "")}) is closed by Boot's
 * Testcontainers lifecycle post-processor whenever any context closes, e.g. on
 * {@code @DirtiesContext} or context-cache eviction, which breaks every other cached context. Ryuk
 * removes the container when the JVM exits. See {@code SharedContainerLifecycleIT}.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestContainersConfig {

    // Every distinct cached test context keeps its own Hikari pool (10 connections by default). PostgreSQL's
    // default max_connections=100 allows only ~9 contexts before "too many clients" fails context startup, so a
    // new IT with its own configuration would break unrelated tests. 300 leaves room for ~29 contexts.
    private static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:17").withCommand("postgres", "-c", "max_connections=300");

    private static final org.testcontainers.containers.GenericContainer<?> REDIS =
            new org.testcontainers.containers.GenericContainer<>(
                            org.testcontainers.utility.DockerImageName.parse(
                                    "redis:7.4.12-alpine3.22@sha256:52d1ea8a654b10f06af3ecda4e9dbcd035c7868b5c49ee7975de917f81de13db"))
                    .withExposedPorts(6379)
                    .withCommand(
                            "redis-server",
                            "--requirepass",
                            "integration-only-password",
                            "--maxmemory",
                            "128mb",
                            "--maxmemory-policy",
                            "noeviction",
                            "--appendonly",
                            "no",
                            "--save",
                            "");

    static {
        POSTGRES.start();
        REDIS.start();
    }

    @Bean
    org.springframework.test.context.DynamicPropertyRegistrar authTestProperties() {
        return registry -> {
            registry.add("loft.redis.host", REDIS::getHost);
            registry.add("loft.redis.port", () -> REDIS.getMappedPort(6379));
            registry.add("loft.redis.password", () -> "integration-only-password");
            registry.add("LOFT_JWT_ACTIVE_KID", () -> "integration-key");
            registry.add("LOFT_JWT_ACTIVE_SECRET_B64", () -> "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=");
        };
    }

    @Bean
    JdbcConnectionDetails postgresConnectionDetails() {
        return new JdbcConnectionDetails() {
            @Override
            public String getJdbcUrl() {
                return POSTGRES.getJdbcUrl();
            }

            @Override
            public String getUsername() {
                return POSTGRES.getUsername();
            }

            @Override
            public String getPassword() {
                return POSTGRES.getPassword();
            }
        };
    }
}
