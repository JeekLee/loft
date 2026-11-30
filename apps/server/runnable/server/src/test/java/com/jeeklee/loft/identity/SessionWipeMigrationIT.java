package com.jeeklee.loft.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.support.IntegrationTest;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.jdbc.JdbcConnectionDetails;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * V4 (ADR-0011, KI-004): the package rename changed the class name of the JDK-serialized session principal, so
 * every session stored before it would fail to deserialize (500, also on logout). The migration deletes them
 * before the new server serves traffic; users simply log in again. Runs the real migrations on a separate, fresh
 * database in the shared container: up to V3, old sessions in place, then up to the latest version.
 */
@IntegrationTest
class SessionWipeMigrationIT {

    private static final String DATABASE = "loft_session_wipe_check";

    @Autowired
    JdbcConnectionDetails connection;

    @BeforeEach
    void createDatabase() throws SQLException {
        execute("drop database if exists " + DATABASE);
        execute("create database " + DATABASE);
    }

    @AfterEach
    void dropDatabase() throws SQLException {
        execute("drop database if exists " + DATABASE + " with (force)");
    }

    @Test
    void migratingPastV3DeletesEveryStoredSessionAndItsAttributes() {
        DriverManagerDataSource dataSource =
                new DriverManagerDataSource(databaseUrl(), connection.getUsername(), connection.getPassword());
        flyway(dataSource).target("3").load().migrate();
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.update("insert into loft.spring_session values ('p1', 's1', 0, 0, 2592000, 9999999999999, 'u1')");
        jdbc.update("insert into loft.spring_session values ('p2', 's2', 0, 0, 2592000, 9999999999999, null)");
        jdbc.update("insert into loft.spring_session_attributes values ('p1', 'SPRING_SECURITY_CONTEXT', '\\x00')");
        assertThat(count(jdbc, "spring_session")).isEqualTo(2);

        flyway(dataSource).load().migrate();

        assertThat(count(jdbc, "spring_session")).isZero();
        assertThat(count(jdbc, "spring_session_attributes")).isZero();
    }

    @Test
    void jwtCutoverDeletesOnlySessionRowsAndPreservesHistoryAndBusinessData() {
        var dataSource = new DriverManagerDataSource(databaseUrl(), connection.getUsername(), connection.getPassword());
        flyway(dataSource).target("38").load().migrate();
        var jdbc = new JdbcTemplate(dataSource);
        int studios = count(jdbc, "studios");
        jdbc.update("insert into loft.spring_session values ('p1', 's1', 0, 0, 2592000, 9999999999999, 'u1')");
        jdbc.update("insert into loft.spring_session_attributes values ('p1', 'SPRING_SECURITY_CONTEXT', '\\x00')");
        flyway(dataSource).load().migrate();
        assertThat(count(jdbc, "spring_session")).isZero();
        assertThat(count(jdbc, "spring_session_attributes")).isZero();
        assertThat(count(jdbc, "studios")).isEqualTo(studios);
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.flyway_schema_history where version in ('3', '4', '38', '39') and success",
                        Integer.class))
                .isEqualTo(4);
        assertThat(jdbc.queryForObject(
                        "select count(*) from information_schema.columns where table_schema='loft' and table_name='users' and column_name='auth_version'",
                        Integer.class))
                .isOne();
    }

    private static org.flywaydb.core.api.configuration.FluentConfiguration flyway(DriverManagerDataSource dataSource) {
        // Same settings as application.yml (spring.flyway.schemas/default-schema), same classpath migrations.
        return Flyway.configure()
                .dataSource(dataSource)
                .schemas("loft")
                .defaultSchema("loft")
                .locations("classpath:db/migration");
    }

    private static int count(JdbcTemplate jdbc, String table) {
        Integer count = jdbc.queryForObject("select count(*) from loft." + table, Integer.class);
        return count == null ? -1 : count;
    }

    private String databaseUrl() {
        // jdbc:postgresql://host:port/<db>[?params] -> same server, the check database.
        return connection.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + DATABASE + "$1");
    }

    private void execute(String sql) throws SQLException {
        try (Connection admin = DriverManager.getConnection(
                        connection.getJdbcUrl(), connection.getUsername(), connection.getPassword());
                Statement statement = admin.createStatement()) {
            statement.execute(sql);
        }
    }
}
