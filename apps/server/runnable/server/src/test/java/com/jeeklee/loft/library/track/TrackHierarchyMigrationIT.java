package com.jeeklee.loft.library.track;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.support.IntegrationTest;
import java.sql.*;
import java.time.Instant;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.jdbc.JdbcConnectionDetails;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** Exercises V36 against both legacy sources and the states repaired by owner-scoped upload reconciliation. */
@IntegrationTest
class TrackHierarchyMigrationIT {
    private static final String DATABASE = "loft_track_hierarchy_migration_check";
    private static final UUID OWNER = UUID.fromString("0190a000-0000-7000-8000-000000000001");
    private static final UUID UPLOAD = UUID.fromString("0190a000-0000-7000-8000-000000000002");
    private static final UUID UNSEEN = UUID.fromString("0190a000-0000-7000-8000-000000000003");
    private static final UUID UPLOAD_ITEM = UUID.fromString("0190a000-0000-7000-8000-000000000004");
    private static final UUID SC_ITEM = UUID.fromString("0190a000-0000-7000-8000-000000000005");
    private static final UUID TOP = UUID.fromString("0190a000-0000-7000-8000-000000000006");
    private static final UUID CHILD = UUID.fromString("0190a000-0000-7000-8000-000000000007");

    private static final UUID STALE_ITEM = UUID.fromString("0190a000-0000-7000-8000-000000000008");
    private static final UUID WRONG_OWNER_ITEM = UUID.fromString("0190a000-0000-7000-8000-000000000009");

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
    void preservesTrackAndBagIdentitiesAndSoundCloudState() {
        var ds = new DriverManagerDataSource(
                connection.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + DATABASE + "$1"),
                connection.getUsername(),
                connection.getPassword());
        flyway(ds).target("35").load().migrate();
        var jdbc = new JdbcTemplate(ds);
        for (UUID id : java.util.List.of(UPLOAD, UNSEEN))
            jdbc.update(
                    "insert into loft.library_tracks(id,owner_id,title,duration_ms,size_bytes,cover_format,cover_bytes,cover_token,encoder_delay_samples,encoder_padding_samples,created_at) values (?,?,'live upload',61000,1024,'PNG',42,'0123456789abcdef',576,1200,'2026-11-05T10:00:00Z')",
                    id,
                    OWNER);
        var uploadsBefore = jdbc.queryForList("select * from loft.library_tracks order by id");
        jdbc.update("insert into loft.library_owner values (?)", OWNER.toString());
        jdbc.update(
                "insert into loft.library_folder(id,owner_id,name,depth,created_at) values (?,?,'top',1,'2026-11-05T10:01:00Z')",
                TOP,
                OWNER.toString());
        jdbc.update(
                "insert into loft.library_folder(id,owner_id,parent_id,name,depth,created_at) values (?,?,?,'child',2,'2026-11-05T10:02:00Z')",
                CHILD,
                OWNER.toString(),
                TOP);
        jdbc.update(
                "insert into loft.library_item(id,owner_id,source,upload_id,title,duration_ms,playable,created_at) values (?,?,'UPLOAD',?,'stale snapshot',61000,true,'2026-11-05T10:03:00Z')",
                UPLOAD_ITEM,
                OWNER.toString(),
                UPLOAD);
        jdbc.update(
                "insert into loft.library_item(id,owner_id,source,track_id,url,title,artist,duration_ms,artwork_url,playable,refresh_revision,created_at) values (?,?,'SOUNDCLOUD','123','https://soundcloud.com/a/b','saved title','artist',120000,'https://example.com/art',false,7,'2026-11-05T10:04:00Z')",
                SC_ITEM,
                OWNER.toString());
        jdbc.update(
                "insert into loft.library_membership values (?,?,'2026-11-05T10:05:00Z'),(?,?,'2026-11-05T10:06:00Z'),(?,?,'2026-11-05T10:07:00Z')",
                UPLOAD_ITEM,
                TOP,
                UPLOAD_ITEM,
                CHILD,
                SC_ITEM,
                CHILD);
        var foldersBefore = jdbc.queryForList("select * from loft.library_folder order by id");
        var membersBefore = jdbc.queryForList(
                "select item_id as library_track_id,folder_id,created_at from loft.library_membership order by item_id,folder_id");
        // V18 has no upload FK or upload-owner consistency constraint. The old read path
        // removed both cases, even when a different owner had an item for the same upload.
        jdbc.update(
                "insert into loft.library_item(id,owner_id,source,upload_id,title,duration_ms,playable,created_at) values (?, ?,'UPLOAD',?,'deleted upload',61000,true,'2026-11-05T10:03:00Z'),(?,?,'UPLOAD',?,'wrong owner',61000,true,'2026-11-05T10:03:00Z')",
                STALE_ITEM,
                OWNER.toString(),
                UUID.fromString("0190a000-0000-7000-8000-000000000010"),
                WRONG_OWNER_ITEM,
                "0190a000-0000-7000-8000-000000000011",
                UPLOAD);
        jdbc.update(
                "insert into loft.library_membership values (?, ?,'2026-11-05T10:05:00Z'),(?,?,'2026-11-05T10:06:00Z'),(?,?,'2026-11-05T10:07:00Z')",
                STALE_ITEM,
                TOP,
                STALE_ITEM,
                CHILD,
                WRONG_OWNER_ITEM,
                CHILD);
        flyway(ds).load().migrate();
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.library_tracks where id in (?,?)",
                        Integer.class,
                        STALE_ITEM,
                        WRONG_OWNER_ITEM))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.library_membership where library_track_id in (?,?)",
                        Integer.class,
                        STALE_ITEM,
                        WRONG_OWNER_ITEM))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.library_tracks l left join loft.tracks t on t.id=l.track_id where t.id is null or l.owner_id<>t.owner_id::text",
                        Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.library_membership m left join loft.library_tracks l on l.id=m.library_track_id left join loft.library_folder f on f.id=m.folder_id where l.id is null or f.id is null",
                        Integer.class))
                .isZero();

        assertThat(
                        jdbc.queryForList(
                                "select u.id,t.owner_id,t.title,t.duration_ms,u.size_bytes,u.cover_format,u.cover_bytes,u.cover_token,u.encoder_delay_samples,u.encoder_padding_samples,t.created_at from loft.upload_tracks u join loft.tracks t using(id) order by u.id"))
                .isEqualTo(uploadsBefore);
        assertThat(jdbc.queryForObject("select track_id from loft.library_tracks where id=?", UUID.class, UPLOAD_ITEM))
                .isEqualTo(UPLOAD);
        assertThat(jdbc.queryForObject(
                                "select created_at from loft.library_tracks where id=?", Timestamp.class, UPLOAD_ITEM)
                        .toInstant())
                .isEqualTo(Instant.parse("2026-11-05T10:03:00Z"));
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.library_tracks where track_id=? and created_at='2026-11-05T10:00:00Z'",
                        Integer.class,
                        UNSEEN))
                .isEqualTo(1);
        UUID sc = jdbc.queryForObject("select track_id from loft.library_tracks where id=?", UUID.class, SC_ITEM);
        assertThat(sc).isNotEqualTo(SC_ITEM).isNotEqualTo(UPLOAD);
        assertThat(jdbc.queryForMap(
                        "select t.owner_id,t.kind,t.title,t.artist,t.duration_ms,s.soundcloud_id,s.url,s.artwork_url,s.playable,s.refresh_revision from loft.tracks t join loft.soundcloud_tracks s using(id) where t.id=?",
                        sc))
                .containsEntry("owner_id", OWNER)
                .containsEntry("kind", "SOUNDCLOUD")
                .containsEntry("title", "saved title")
                .containsEntry("artist", "artist")
                .containsEntry("duration_ms", 120000L)
                .containsEntry("soundcloud_id", "123")
                .containsEntry("url", "https://soundcloud.com/a/b")
                .containsEntry("artwork_url", "https://example.com/art")
                .containsEntry("playable", false)
                .containsEntry("refresh_revision", 7L);
        assertThat(jdbc.queryForList("select * from loft.library_folder order by id"))
                .isEqualTo(foldersBefore);
        assertThat(jdbc.queryForList("select * from loft.library_membership order by library_track_id,folder_id"))
                .isEqualTo(membersBefore);
        assertThat(jdbc.queryForObject("select to_regclass('loft.library_item')::text", String.class))
                .isNull();
        assertThat(jdbc.queryForObject("select count(*) from loft.tracks", Integer.class))
                .isEqualTo(3);
        assertThat(jdbc.queryForObject("select count(*) from loft.library_tracks", Integer.class))
                .isEqualTo(3);
        jdbc.update("delete from loft.tracks where id=?", UPLOAD);
        assertThat(jdbc.queryForObject("select count(*) from loft.upload_tracks where id=?", Integer.class, UPLOAD))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.library_tracks where id=?", Integer.class, UPLOAD_ITEM))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.library_membership where library_track_id=?",
                        Integer.class,
                        UPLOAD_ITEM))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.library_membership where library_track_id=?",
                        Integer.class,
                        SC_ITEM))
                .isEqualTo(1);
    }

    private static org.flywaydb.core.api.configuration.FluentConfiguration flyway(DriverManagerDataSource ds) {
        return Flyway.configure()
                .dataSource(ds)
                .schemas("loft")
                .defaultSchema("loft")
                .locations("classpath:db/migration");
    }

    private void execute(String sql) throws SQLException {
        try (Connection admin = DriverManager.getConnection(
                        connection.getJdbcUrl(), connection.getUsername(), connection.getPassword());
                Statement st = admin.createStatement()) {
            st.execute(sql);
        }
    }
}
