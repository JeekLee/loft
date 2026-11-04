package com.jeeklee.loft.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import javax.sql.DataSource;
import org.junit.jupiter.api.ClassOrderer;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestClassOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;

/**
 * Closing one cached test context must not stop the PostgreSQL container that other cached contexts
 * still use. Order: a context is cached (1), a second, distinct context is closed by
 * {@code @DirtiesContext} (2), and the first cached context must still reach the database (3).
 */
@Tag("integration")
@TestClassOrder(ClassOrderer.OrderAnnotation.class)
class SharedContainerLifecycleIT {

    // Shared by (1) and (3) so they reuse one cached context; a short timeout makes a stopped
    // container fail fast instead of waiting Hikari's default 30 s.
    private static final String CACHED = "spring.datasource.hikari.connection-timeout=2000";

    @Nested
    @Order(1)
    @IntegrationTest
    @TestPropertySource(properties = CACHED)
    class CachedContextBefore {
        @Autowired
        DataSource dataSource;

        @Test
        void reachesDatabase() throws SQLException {
            assertThat(selectOne(dataSource)).isEqualTo(1);
        }
    }

    @Nested
    @Order(2)
    @IntegrationTest
    @TestPropertySource(properties = "loft.test.context=dirtied")
    @DirtiesContext
    class DirtiedContext {
        @Autowired
        DataSource dataSource;

        @Test
        void reachesDatabase() throws SQLException {
            assertThat(selectOne(dataSource)).isEqualTo(1);
        }
    }

    @Nested
    @Order(3)
    @IntegrationTest
    @TestPropertySource(properties = CACHED)
    class CachedContextAfter {
        @Autowired
        DataSource dataSource;

        @Test
        void stillReachesDatabase() throws SQLException {
            assertThat(selectOne(dataSource)).isEqualTo(1);
        }
    }

    static int selectOne(DataSource dataSource) throws SQLException {
        try (Connection c = dataSource.getConnection();
                Statement s = c.createStatement();
                ResultSet rs = s.executeQuery("select 1")) {
            rs.next();
            return rs.getInt(1);
        }
    }
}
