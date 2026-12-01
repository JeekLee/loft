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

/** Verifies the historical V4 wipe and the V44 wipe followed by the V45 session table drop. */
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

        flyway(dataSource).target("4").load().migrate();

        assertThat(count(jdbc, "spring_session")).isZero();
        assertThat(count(jdbc, "spring_session_attributes")).isZero();
    }

    @Test
    void jwtCutoverWipesRowsThenDropsOnlySessionTablesAndPreservesBusinessData() {
        var dataSource = new DriverManagerDataSource(databaseUrl(), connection.getUsername(), connection.getPassword());
        flyway(dataSource).target("43").load().migrate();
        var jdbc = new JdbcTemplate(dataSource);
        jdbc.update(
                "insert into loft.users (id, google_subject, email, role, created_at, last_login_at, version, auth_version) values ('migration-user', 'migration-subject', 'migration@example.test', 'USER', '2026-01-01T00:00:00Z', '2026-01-01T00:00:00Z', 7, 9)");
        var businessData = businessData(jdbc);
        var otherObjects = otherObjects(jdbc);
        jdbc.update("insert into loft.spring_session values ('p1', 's1', 0, 0, 2592000, 9999999999999, 'u1')");
        jdbc.update("insert into loft.spring_session_attributes values ('p1', 'SPRING_SECURITY_CONTEXT', '\\x00')");
        flyway(dataSource).target("44").load().migrate();
        assertThat(count(jdbc, "spring_session")).isZero();
        assertThat(count(jdbc, "spring_session_attributes")).isZero();
        assertThat(businessData(jdbc)).isEqualTo(businessData);
        assertThat(otherObjects(jdbc)).isEqualTo(otherObjects);

        flyway(dataSource).target("45").load().migrate();
        assertThat(jdbc.queryForList(
                        "select relname from pg_class c join pg_namespace n on n.oid=c.relnamespace where n.nspname='loft' and c.relname like 'spring_session%'",
                        String.class))
                .isEmpty();
        assertThat(businessData(jdbc)).isEqualTo(businessData);
        assertThat(otherObjects(jdbc)).isEqualTo(otherObjects);
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.flyway_schema_history where version in ('3', '4', '43', '44', '45') and success",
                        Integer.class))
                .isEqualTo(5);
        assertThat(jdbc.queryForObject(
                        "select count(*) from information_schema.columns where table_schema='loft' and table_name='users' and column_name='auth_version'",
                        Integer.class))
                .isOne();
    }

    private static java.util.Map<String, String> businessData(JdbcTemplate jdbc) {
        var snapshot = new java.util.TreeMap<String, String>();
        for (String table : jdbc.queryForList(
                "select table_name from information_schema.tables where table_schema='loft' and table_type='BASE TABLE' and table_name not like 'spring_session%' and table_name <> 'flyway_schema_history'",
                String.class)) {
            snapshot.put(
                    table,
                    jdbc.queryForObject(
                            "select coalesce(jsonb_agg(row_data order by row_data::text), '[]'::jsonb)::text from (select to_jsonb(t) row_data from loft.\""
                                    + table + "\" t) rows",
                            String.class));
        }
        return snapshot;
    }

    private static java.util.List<String> otherObjects(JdbcTemplate jdbc) {
        return jdbc.queryForList(
                "select c.relkind::text || ':' || c.relname from pg_class c join pg_namespace n on n.oid=c.relnamespace where n.nspname='loft' and c.relname not like 'spring_session%' order by c.relname",
                String.class);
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
