package com.jeeklee.loft.track;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.support.*;
import com.jeeklee.loft.track.application.dto.TrackMeta;
import com.jeeklee.loft.track.application.service.*;
import com.jeeklee.loft.track.application.service.LibraryService;
import com.jeeklee.loft.track.application.testing.Mp3Fixtures;
import java.io.ByteArrayInputStream;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@IntegrationTest
@ActiveProfiles("e2e")
class LibraryPersistenceIT {
    @Autowired
    LibraryService library;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    UserRepository users;

    @Autowired
    TrackService uploads;

    @LocalServerPort
    int port;

    @Test
    void fullMatrixRenameAndUploadReconciliationTouchOnlyChangedRows() {
        new LoftHttp(port).devLogin("matrix@example.com", "행렬");
        UUID owner = UUID.fromString(users.findByGoogleSubject("dev:matrix@example.com")
                .orElseThrow()
                .id()
                .value());
        jdbc.update(
                "INSERT INTO loft.library_folder(id,owner_id,name,depth,created_at) SELECT md5('matrix-folder-'||n)::uuid,?,'folder-'||n,1,'2026-11-07T00:00:00Z'::timestamptz FROM generate_series(1,200) n",
                owner.toString());
        jdbc.update(
                "INSERT INTO loft.tracks(id,owner_id,kind,title,duration_ms,created_at) SELECT md5('matrix-track-'||n)::uuid,?::uuid,'SOUNDCLOUD','track-'||n,120000,'2026-11-07T00:00:00Z'::timestamptz FROM generate_series(1,1000) n",
                owner.toString());
        jdbc.update(
                "INSERT INTO loft.soundcloud_tracks(id,owner_id,soundcloud_id,url,playable) SELECT md5('matrix-track-'||n)::uuid,?::uuid,n::text,'https://soundcloud.com/a/b',true FROM generate_series(1,1000) n",
                owner.toString());
        jdbc.update(
                "INSERT INTO loft.library_tracks(id,owner_id,track_id,created_at) SELECT md5('matrix-item-'||n)::uuid,?,md5('matrix-track-'||n)::uuid,'2026-11-07T00:00:00Z'::timestamptz FROM generate_series(1,1000) n",
                owner.toString());
        jdbc.update(
                "INSERT INTO loft.library_membership(library_track_id,folder_id,created_at) SELECT i.id,f.id,'2026-11-07T00:00:00Z'::timestamptz FROM loft.library_tracks i CROSS JOIN loft.library_folder f WHERE i.owner_id=? AND f.owner_id=?",
                owner.toString(),
                owner.toString());
        String foldersVersion = version("library_folder"),
                itemsVersion = version("library_tracks"),
                membershipsVersion = version("library_membership");
        UUID first = jdbc.queryForObject("SELECT id FROM loft.library_folder WHERE name='folder-1'", UUID.class);
        long start = System.nanoTime();
        var renamed = library.rename(owner, first, "renamed");
        System.out.printf(
                "LIBRARY_FULL_MATRIX_RENAME items=1000 folders=200 memberships=200000 elapsedMs=%.3f%n",
                (System.nanoTime() - start) / 1_000_000.0);
        assertThat(renamed.id()).isEqualTo(first);
        assertThat(renamed.createdAt()).isEqualTo(java.time.Instant.parse("2026-11-07T00:00:00Z"));
        assertThat(countVersion("library_folder", foldersVersion)).isEqualTo(199);
        assertThat(countVersion("library_tracks", itemsVersion)).isEqualTo(1000);
        assertThat(countVersion("library_membership", membershipsVersion)).isEqualTo(200000);
        var upload = uploads.upload(
                new com.jeeklee.loft.track.domain.model.common.MemberId(owner.toString()),
                new ByteArrayInputStream(Mp3Fixtures.cbr(100)),
                "new.mp3",
                new TrackMeta("new upload"),
                null);
        UUID second = jdbc.queryForObject("SELECT id FROM loft.library_folder WHERE name='folder-2'", UUID.class);
        var unused = library.rename(owner, second, "after upload");
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM loft.library_tracks WHERE track_id=?::uuid",
                        Integer.class,
                        upload.uploadId().value()))
                .isEqualTo(1);
        assertThat(countVersion("library_tracks", itemsVersion)).isEqualTo(1000);
        assertThat(countVersion("library_membership", membershipsVersion)).isEqualTo(200000);
        assertThat(countVersion("library_folder", foldersVersion)).isEqualTo(198);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM loft.library_membership WHERE created_at='2026-11-07T00:00:00Z'::timestamptz",
                        Integer.class))
                .isEqualTo(200000);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM loft.library_tracks l JOIN loft.soundcloud_tracks s ON s.id=l.track_id WHERE l.id=md5('matrix-item-'||s.soundcloud_id)::uuid AND l.created_at='2026-11-07T00:00:00Z'::timestamptz",
                        Integer.class))
                .isEqualTo(1000);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM pg_indexes WHERE schemaname='loft' AND tablename='library_membership' AND indexdef LIKE '%(folder_id)%'",
                        Integer.class))
                .isGreaterThan(0);
    }

    String version(String table) {
        return jdbc.queryForObject("SELECT xmin::text FROM loft." + table + " LIMIT 1", String.class);
    }

    int countVersion(String table, String version) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM loft." + table + " WHERE xmin::text=?", Integer.class, version);
    }
}
