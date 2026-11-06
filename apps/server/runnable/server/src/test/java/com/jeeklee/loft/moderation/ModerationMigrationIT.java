package com.jeeklee.loft.moderation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.support.IntegrationTest;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

/** The moderation tables as Flyway creates them: keys, checks and indexes the code relies on. */
@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(properties = "loft.identity.admin-bootstrap.email=owner@example.com")
class ModerationMigrationIT {

    private static final Timestamp AT = Timestamp.from(Instant.parse("2026-11-05T10:00:00Z"));

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void blocksHaveOneRowPerPairAndNoSelfBlocks() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        insertBlock(a, b);
        insertBlock(b, a); // the other direction is its own row

        assertThatThrownBy(() -> insertBlock(a, b))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("blocks_pk");
        assertThatThrownBy(() -> insertBlock(a, a))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("blocks_not_self_ck");
    }

    @Test
    void reportsCheckReasonSelfAndOtherDetail() {
        insertReport("SPAM", null, UUID.randomUUID(), UUID.randomUUID());
        insertReport("OTHER", "x".repeat(500), UUID.randomUUID(), UUID.randomUUID());
        UUID same = UUID.randomUUID();

        assertThatThrownBy(() -> insertReport("RUDE", null, UUID.randomUUID(), UUID.randomUUID()))
                .hasMessageContaining("reports_reason_ck");
        assertThatThrownBy(() -> insertReport("OTHER", null, UUID.randomUUID(), UUID.randomUUID()))
                .hasMessageContaining("reports_other_has_detail_ck");
        assertThatThrownBy(() -> insertReport("SPAM", null, same, same)).hasMessageContaining("reports_not_self_ck");
        assertThatThrownBy(() -> insertReport("OTHER", "x".repeat(501), UUID.randomUUID(), UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void legacyRowsAreMembersAndSubjectCoordinatesAreAllOrNothing() {
        insertReport("SPAM", null, UUID.randomUUID(), UUID.randomUUID());
        assertThat(jdbc.queryForObject("select count(*) from loft.reports where subject_kind is null", Integer.class))
                .isEqualTo(1);
        for (String update : java.util.List.of(
                "subject_kind = 'DOOR_PHOTO'",
                "subject_kind = 'DOOR_PHOTO', subject_studio_id = 'room', subject_photo_version = 0",
                "subject_kind = 'MEMBER', subject_studio_id = 'room'",
                "subject_studio_id = 'room'",
                "subject_kind = 'UNKNOWN'")) {
            assertThatThrownBy(() -> jdbc.update("update loft.reports set " + update))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("reports_subject_check");
        }
        jdbc.update(
                "update loft.reports set subject_kind = 'DOOR_PHOTO', subject_studio_id = 'room', subject_photo_version = 41");
    }

    @Test
    void indexesForTheReadPathsExist() {
        assertThat(jdbc.queryForList(
                        "select indexname from pg_indexes where schemaname = 'loft' and tablename in ('blocks',"
                                + " 'reports')",
                        String.class))
                .contains("blocks_pk", "blocks_blocked_idx", "reports_pk", "reports_newest_idx");
        // No foreign key to identity's users table: BCs reference each other by id only.
        assertThat(jdbc.queryForObject(
                        "select count(*) from information_schema.table_constraints where table_schema = 'loft'"
                                + " and table_name in ('blocks', 'reports') and constraint_type = 'FOREIGN KEY'",
                        Integer.class))
                .isZero();
    }

    private void insertBlock(UUID blocker, UUID blocked) {
        jdbc.update(
                "insert into loft.blocks (blocker_id, blocked_id, created_at) values (?, ?, ?)", blocker, blocked, AT);
    }

    private void insertReport(
            String reason, @org.jspecify.annotations.Nullable String detail, UUID reporter, UUID target) {
        jdbc.update(
                "insert into loft.reports (id, reporter_id, target_id, reason, detail, context, created_at)"
                        + " values (?, ?, ?, ?, ?, cast('{}' as jsonb), ?)",
                UUID.randomUUID(),
                reporter,
                target,
                reason,
                detail,
                AT);
    }
}
