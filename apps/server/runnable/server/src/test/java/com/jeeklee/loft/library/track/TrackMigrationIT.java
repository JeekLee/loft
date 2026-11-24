package com.jeeklee.loft.library.track;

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

/** V35 preserves a stored track and renames only its table metadata. */
@IntegrationTest
class TrackMigrationIT {

    private static final String DATABASE = "loft_track_migration_check";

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
    void renamesTrackAndMetadataWithoutChangingItsStoredMusic() {
        DriverManagerDataSource dataSource =
                new DriverManagerDataSource(databaseUrl(), connection.getUsername(), connection.getPassword());
        flyway(dataSource).target("34").load().migrate();
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.update("""
                insert into loft.uploads(id,owner_id,title,duration_ms,size_bytes,cover_format,cover_bytes,
                    cover_token,encoder_delay_samples,encoder_padding_samples,created_at)
                values ('0190a000-0000-7000-8000-000000000001','0190a000-0000-7000-8000-000000000002',
                    'Stored song',61000,1024,'PNG',42,'0123456789abcdef',576,1200,'2026-11-05T10:00:00Z')
                """);
        var before = jdbc.queryForList("select * from loft.uploads");
        jdbc.update("insert into loft.storage_object_removals(object_key) values ('queued')");
        jdbc.update(
                "insert into loft.storage_write_intents(object_key,started_at) values ('intent','2026-11-05T11:00:00Z')");
        var queueBefore = jdbc.queryForList("select * from loft.storage_object_removals");
        var journalBefore = jdbc.queryForList("select * from loft.storage_write_intents");

        flyway(dataSource).target("35").load().migrate();

        assertThat(jdbc.queryForList("select * from loft.library_tracks")).isEqualTo(before);
        assertThat(jdbc.queryForList("select * from loft.storage_object_removals"))
                .isEqualTo(queueBefore);
        assertThat(jdbc.queryForList("select * from loft.storage_write_intents"))
                .isEqualTo(journalBefore);
        assertThat(jdbc.queryForObject("select to_regclass('loft.uploads')::text", String.class))
                .isNull();
        assertThat(jdbc.queryForList(
                        "select indexname from pg_indexes where schemaname='loft' and tablename='library_tracks'",
                        String.class))
                .containsExactlyInAnyOrder("library_tracks_pk", "library_tracks_owner_idx");
        assertThat(jdbc.queryForList(
                        "select conname from pg_constraint where conrelid='loft.library_tracks'::regclass",
                        String.class))
                .containsExactlyInAnyOrder(
                        "library_tracks_pk",
                        "library_tracks_duration_ck",
                        "library_tracks_size_ck",
                        "library_tracks_cover_ck",
                        "library_tracks_encoder_ck");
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
