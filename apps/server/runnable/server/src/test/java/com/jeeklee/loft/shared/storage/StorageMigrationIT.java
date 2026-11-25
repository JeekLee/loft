package com.jeeklee.loft.shared.setting.storage;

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

/** Nonempty pre-extraction storage tables survive V34, including their constraint and index names. */
@IntegrationTest
class StorageMigrationIT {

    private static final String DATABASE = "loft_storage_migration_check";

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
    void renamesStorageTablesAndMetadataWithoutLosingPendingWork() {
        DriverManagerDataSource dataSource =
                new DriverManagerDataSource(databaseUrl(), connection.getUsername(), connection.getPassword());
        flyway(dataSource).target("33").load().migrate();
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.update(
                "insert into loft.upload_object_removals (object_key, queued_at) values ('queued', '2026-11-05T10:00:00Z')");
        jdbc.update(
                "insert into loft.image_write_intents (object_key, started_at) values ('intent', '2026-11-05T11:00:00Z')");

        flyway(dataSource).target("34").load().migrate();

        assertThat(jdbc.queryForObject("select object_key from loft.storage_object_removals", String.class))
                .isEqualTo("queued");
        assertThat(jdbc.queryForObject("select object_key from loft.storage_write_intents", String.class))
                .isEqualTo("intent");
        assertThat(jdbc.queryForObject(
                        "select queued_at = '2026-11-05T10:00:00Z'::timestamptz from loft.storage_object_removals",
                        Boolean.class))
                .isTrue();
        assertThat(jdbc.queryForObject(
                        "select started_at = '2026-11-05T11:00:00Z'::timestamptz from loft.storage_write_intents",
                        Boolean.class))
                .isTrue();
        assertThat(jdbc.queryForList(
                        "select indexname from pg_indexes where schemaname='loft' and tablename in ('storage_object_removals','storage_write_intents')",
                        String.class))
                .containsExactlyInAnyOrder(
                        "storage_object_removals_pk",
                        "storage_write_intents_pkey",
                        "storage_write_intents_started_idx");
        assertThat(jdbc.queryForList(
                        "select conname from pg_constraint where connamespace='loft'::regnamespace and conrelid in ('loft.storage_object_removals'::regclass,'loft.storage_write_intents'::regclass)",
                        String.class))
                .containsExactlyInAnyOrder("storage_object_removals_pk", "storage_write_intents_pkey");
        assertThat(jdbc.queryForObject("select to_regclass('loft.uploads')::text", String.class))
                .isEqualTo("loft.uploads");
        assertThat(jdbc.queryForObject("select to_regclass('loft.upload_object_removals')::text", String.class))
                .isNull();
        assertThat(jdbc.queryForObject("select to_regclass('loft.image_write_intents')::text", String.class))
                .isNull();
    }

    private static org.flywaydb.core.api.configuration.FluentConfiguration flyway(DriverManagerDataSource dataSource) {
        // Same settings as application.yml (spring.flyway.schemas/default-schema), same classpath migrations.
        return Flyway.configure()
                .dataSource(dataSource)
                .schemas("loft")
                .defaultSchema("loft")
                .locations("classpath:db/migration");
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
