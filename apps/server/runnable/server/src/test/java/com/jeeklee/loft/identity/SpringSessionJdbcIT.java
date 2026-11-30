package com.jeeklee.loft.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

/** Cutover preserves rollback tables and migration history while disabling session persistence. */
@IntegrationTest
class SpringSessionJdbcIT {
    @Autowired
    ApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void legacyTablesRemainEmptyAndNoSessionRepositoryIsConfigured() {
        for (String name : context.getBeanDefinitionNames()) {
            Class<?> type = context.getType(name);
            if (type != null) assertThat(type.getName()).doesNotStartWith("org.springframework.session.");
        }
        for (String table : new String[] {"spring_session", "spring_session_attributes"}) {
            assertThat(jdbc.queryForObject("select count(*) from loft." + table, Integer.class))
                    .as(table)
                    .isZero();
        }
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.flyway_schema_history where version in ('3', '4', '39') and success",
                        Integer.class))
                .isEqualTo(3);
    }
}
