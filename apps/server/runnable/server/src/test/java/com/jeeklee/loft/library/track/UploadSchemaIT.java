package com.jeeklee.loft.library.track;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.library.application.repository.TrackRepository;
import com.jeeklee.loft.library.application.service.TrackMeta;
import com.jeeklee.loft.library.application.service.TrackService;
import com.jeeklee.loft.library.application.testing.Mp3Fixtures;
import com.jeeklee.loft.library.domain.model.common.MemberId;
import com.jeeklee.loft.support.IntegrationTest;
import java.io.ByteArrayInputStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** The migrated schema and the upload mapper agree after removing the retired metadata. */
@IntegrationTest
class UploadSchemaIT {
    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TrackService uploads;

    @Autowired
    com.jeeklee.loft.identity.application.repository.UserRepository users;

    @Autowired
    TrackRepository repository;

    @Autowired
    org.springframework.transaction.PlatformTransactionManager transactionManager;

    @Test
    void migratedColumnsAndUploadRoundTrip() {
        assertThat(jdbc.queryForList("""
                SELECT column_name FROM information_schema.columns
                WHERE table_schema = 'loft' AND table_name = 'upload_tracks'
                """, String.class))
                .containsExactlyInAnyOrder(
                        "id",
                        "size_bytes",
                        "cover_format",
                        "cover_bytes",
                        "cover_token",
                        "encoder_delay_samples",
                        "encoder_padding_samples");
        var owner = new MemberId("0190a000-0000-7000-8000-0000000000aa");
        com.jeeklee.loft.support.TestAccounts.ensure(users, owner.value());
        var view = uploads.upload(
                owner, new ByteArrayInputStream(Mp3Fixtures.cbr(100)), "song.mp3", new TrackMeta("My song"), null);
        var saved = repository.find(view.uploadId()).orElseThrow();
        assertThat(saved.owner()).isEqualTo(owner);
        assertThat(saved.title()).isEqualTo("My song");
        assertThat(saved.durationMs()).isEqualTo(view.durationMs());
        assertThat(saved.sizeBytes()).isEqualTo(view.sizeBytes());
        assertThat(saved.cover()).isNull();
        // Upload creates the bag entry before any LibraryService read, without folder membership.
        java.util.UUID libraryId = jdbc.queryForObject(
                "select id from loft.library_tracks where track_id=?",
                java.util.UUID.class,
                saved.id().uuid());
        assertThat(jdbc.queryForObject(
                                "select created_at from loft.library_tracks where id=?",
                                java.sql.Timestamp.class,
                                libraryId)
                        .toInstant())
                .isEqualTo(saved.createdAt());
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.library_membership where library_track_id=?",
                        Integer.class,
                        libraryId))
                .isZero();
        var tx = new org.springframework.transaction.support.TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> {
            repository.remove(saved.id());
            assertThat(jdbc.queryForObject(
                            "select count(*) from loft.library_tracks where id=?", Integer.class, libraryId))
                    .isZero();
            assertThat(jdbc.queryForObject(
                            "select count(*) from loft.tracks where id=?",
                            Integer.class,
                            saved.id().uuid()))
                    .isZero();
            status.setRollbackOnly();
        });
        assertThat(repository.find(saved.id())).contains(saved);
        assertThat(jdbc.queryForObject(
                        "select id from loft.library_tracks where track_id=?",
                        java.util.UUID.class,
                        saved.id().uuid()))
                .isEqualTo(libraryId);
    }
}
