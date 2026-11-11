package com.jeeklee.loft.studio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.support.IntegrationTest;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.jdbc.JdbcConnectionDetails;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * The studio migration on a fresh database (the shared one is truncated between tests, seed rows included): floor
 * 2 and the two public studios are seeded (ruling R2), and the partial unique indexes back "one active studio per
 * slot", "one active studio per owner" and "one pending application per user".
 */
@IntegrationTest
class StudioMigrationIT {

    private static final String DATABASE = "loft_studio_migration_check";
    private static final String OWNER = "0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a5b";

    @Autowired
    JdbcConnectionDetails connection;

    private JdbcTemplate jdbc;

    @BeforeEach
    void migrateFreshDatabase() throws SQLException {
        execute("drop database if exists " + DATABASE);
        execute("create database " + DATABASE);
        DriverManagerDataSource dataSource =
                new DriverManagerDataSource(databaseUrl(), connection.getUsername(), connection.getPassword());
        Flyway.configure()
                .dataSource(dataSource)
                .schemas("loft")
                .defaultSchema("loft")
                .locations("classpath:db/migration")
                .load()
                .migrate();
        jdbc = new JdbcTemplate(dataSource);
    }

    @AfterEach
    void dropDatabase() throws SQLException {
        execute("drop database if exists " + DATABASE + " with (force)");
    }

    @Test
    void studioDesignMigrationDefaultsExistingSeedRowsAndChecksValues() {
        assertThat(jdbc.queryForList("select design from loft.studio order by id", String.class))
                .containsExactly("DEFAULT", "DEFAULT");
        assertThatThrownBy(() -> jdbc.update("update loft.studio set design='unknown' where id='public-1'"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("studio_design_check");
        assertThatThrownBy(() -> jdbc.update("update loft.studio set design=null where id='public-1'"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void seedsFloorTwoAndTheTwoPublicStudios() {
        assertThat(jdbc.queryForList("select number from loft.studio_floor", Integer.class))
                .containsExactly(2);
        List<Map<String, Object>> studios = jdbc.queryForList(
                "select id, kind, floor, slot, name, owner_id, lock_hash, status from loft.studio order by id");
        assertThat(studios).hasSize(2);
        assertThat(studios.get(0))
                .containsEntry("id", "public-1")
                .containsEntry("kind", "PUBLIC")
                .containsEntry("floor", 1)
                .containsEntry("slot", 1)
                .containsEntry("name", "공개 작업실 1")
                .containsEntry("owner_id", null)
                .containsEntry("lock_hash", null)
                .containsEntry("status", "ALLOCATED");
        assertThat(studios.get(1))
                .containsEntry("id", "public-2")
                .containsEntry("slot", 2)
                .containsEntry("name", "공개 작업실 2");
    }

    @Test
    void activeStudiosCannotShareASlotOrAnOwner() {
        insertStudio("s1", 2, 1, OWNER, "ALLOCATED");
        // Same slot, another owner.
        assertThatThrownBy(() -> insertStudio("s2", 2, 1, "0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a5c", "ALLOCATED"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("studio_location_active_uk");
        // Same owner, another slot.
        assertThatThrownBy(() -> insertStudio("s3", 2, 2, OWNER, "ALLOCATED"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("studio_owner_active_uk");
        // Ended studios keep their history without blocking either.
        jdbc.update("update loft.studio set status = 'REVOKED', ended_at = now() where id = 's1'");
        insertStudio("s4", 2, 1, OWNER, "ALLOCATED");
    }

    @Test
    void aUserHasAtMostOnePendingApplication() {
        insertApplication("a1", "PENDING");
        assertThatThrownBy(() -> insertApplication("a2", "PENDING"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("studio_application_pending_uk");
        jdbc.update(
                "update loft.studio_application set status = 'REJECTED', decided_at = now(), decided_by = ?,"
                        + " reject_reason = 'r' where id = 'a1'",
                OWNER);
        insertApplication("a3", "PENDING");
    }

    private void insertStudio(String id, int floor, int slot, String owner, String status) {
        jdbc.update(
                "insert into loft.studio (id, kind, floor, slot, name, intro, owner_id, lock_hash, lock_version,"
                        + " status, allocated_at, ended_at, version)"
                        + " values (?, 'ALLOCATED', ?, ?, 'n', '', ?, null, 0, ?, now(), null, 0)",
                id,
                floor,
                slot,
                owner,
                status);
    }

    private void insertApplication(String id, String status) {
        jdbc.update(
                "insert into loft.studio_application (id, applicant_id, name, intro, status, submitted_at, version)"
                        + " values (?, ?, 'n', '', ?, now(), 0)",
                id,
                OWNER,
                status);
    }

    private String databaseUrl() {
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
