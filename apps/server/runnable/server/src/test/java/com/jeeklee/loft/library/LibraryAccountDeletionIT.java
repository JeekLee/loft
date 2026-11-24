package com.jeeklee.loft.library;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.application.service.AccountService;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.library.application.port.LibraryPlayback.Resolved;
import com.jeeklee.loft.library.application.service.*;
import com.jeeklee.loft.library.application.testing.Mp3Fixtures;
import com.jeeklee.loft.library.domain.model.common.MemberId;
import com.jeeklee.loft.support.*;
import java.io.ByteArrayInputStream;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@IntegrationTest
@ActiveProfiles("e2e")
class LibraryAccountDeletionIT {
    @Autowired
    LibraryService library;

    @Autowired
    TrackService uploads;

    @Autowired
    LibraryAccountDeletion deletion;

    @Autowired
    AccountService accounts;

    @Autowired
    UserRepository users;

    @Autowired
    JdbcTemplate jdbc;

    @LocalServerPort
    int port;

    @Test
    void accountDeletionRemovesEveryLibraryTableAndReplayPreservesOtherOwner() {
        UUID owner = create("deleted-library@example.com");
        UUID other = create("retained-library@example.com");
        populate(owner);
        populate(other);
        Map<String, Integer> retained = counts(other);
        var retainedLibrary = library.get(other);
        assertThat(counts(owner).values()).allMatch(count -> count > 0);

        accounts.delete(new UserId(owner.toString()));

        assertThat(counts(owner).values()).allMatch(count -> count == 0);
        assertThat(counts(other)).isEqualTo(retained);
        assertThat(library.get(other)).isEqualTo(retainedLibrary);
        assertThat(uploads.deleteAllOf(MemberId.of(owner))).isZero();
        deletion.delete(owner);
        deletion.delete(owner);
        assertThat(counts(owner).values()).allMatch(count -> count == 0);
        assertThat(counts(other)).isEqualTo(retained);
        assertThat(library.get(other)).isEqualTo(retainedLibrary);
    }

    UUID create(String email) {
        new LoftHttp(port).devLogin(email, "Library");
        return UUID.fromString(
                users.findByGoogleSubject("dev:" + email).orElseThrow().id().value());
    }

    void populate(UUID owner) {
        UUID parent = library.createFolder(owner, "parent", null).id();
        UUID child = library.createFolder(owner, "child", parent).id();
        var upload = uploads.upload(
                MemberId.of(owner),
                new ByteArrayInputStream(Mp3Fixtures.cbr(100)),
                "song.mp3",
                new TrackMeta("song"),
                null);
        library.saveUpload(owner, UUID.fromString(upload.uploadId().value()), List.of(parent, child));
        library.saveSoundCloud(
                owner,
                new Resolved("https://soundcloud.com/artist/song", "12345", "SC song", "artist", null),
                120000,
                List.of(parent, child));
    }

    Map<String, Integer> counts(UUID owner) {
        Map<String, Integer> result = new LinkedHashMap<>();
        for (String table :
                List.of("tracks", "soundcloud_tracks", "library_tracks", "library_folder", "library_owner")) {
            result.put(
                    table,
                    jdbc.queryForObject(
                            "SELECT count(*) FROM loft." + table + " WHERE owner_id::text=?",
                            Integer.class,
                            owner.toString()));
        }
        result.put(
                "upload_tracks",
                jdbc.queryForObject(
                        "SELECT count(*) FROM loft.upload_tracks u JOIN loft.tracks t ON t.id=u.id WHERE t.owner_id=?",
                        Integer.class,
                        owner));
        result.put(
                "library_membership",
                jdbc.queryForObject(
                        "SELECT count(*) FROM loft.library_membership m JOIN loft.library_folder f ON f.id=m.folder_id WHERE f.owner_id=?",
                        Integer.class,
                        owner.toString()));
        return result;
    }
}
