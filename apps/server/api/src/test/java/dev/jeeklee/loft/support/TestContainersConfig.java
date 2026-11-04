package dev.jeeklee.loft.support;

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

    static {
        POSTGRES.start();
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
