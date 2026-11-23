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
    TrackRepository repository;

    @Test
    void migratedColumnsAndUploadRoundTrip() {
        assertThat(jdbc.queryForList("""
                SELECT column_name FROM information_schema.columns
                WHERE table_schema = 'loft' AND table_name = 'library_tracks'
                """, String.class))
                .containsExactlyInAnyOrder(
                        "id",
                        "owner_id",
                        "title",
                        "duration_ms",
                        "size_bytes",
                        "cover_format",
                        "cover_bytes",
                        "cover_token",
                        "encoder_delay_samples",
                        "encoder_padding_samples",
                        "created_at");
        var owner = new MemberId("0190a000-0000-7000-8000-0000000000aa");
        var view = uploads.upload(
                owner, new ByteArrayInputStream(Mp3Fixtures.cbr(100)), "song.mp3", new TrackMeta("My song"), null);
        var saved = repository.find(view.uploadId()).orElseThrow();
        assertThat(saved.owner()).isEqualTo(owner);
        assertThat(saved.title().value()).isEqualTo("My song");
        assertThat(saved.durationMs()).isEqualTo(view.durationMs());
        assertThat(saved.sizeBytes()).isEqualTo(view.sizeBytes());
        assertThat(saved.cover()).isNull();
    }
}
