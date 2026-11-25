package com.jeeklee.loft.track;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.support.*;
import com.jeeklee.loft.track.application.port.TrackPlayback.Resolved;
import com.jeeklee.loft.track.application.repository.LibraryRepository;
import com.jeeklee.loft.track.application.service.LibraryService;
import com.jeeklee.loft.track.domain.model.library.Library;
import com.jeeklee.loft.track.domain.model.library.LibraryFolder;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@IntegrationTest
@ActiveProfiles("e2e")
class LibraryDiffSaveIT {
    @Autowired
    LibraryService library;

    @Autowired
    LibraryRepository repository;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    UserRepository users;

    @Autowired
    PlatformTransactionManager transactions;

    @LocalServerPort
    int port;

    UUID owner() {
        new LoftHttp(port).devLogin("diff@example.com", "차이");
        return UUID.fromString(users.findByGoogleSubject("dev:diff@example.com")
                .orElseThrow()
                .id()
                .value());
    }

    UUID item(UUID owner, List<UUID> folders) {
        return library.saveSoundCloud(
                        owner,
                        new Resolved("https://soundcloud.com/a/b", "diff-track", "title", "artist", null),
                        120000,
                        folders)
                .item()
                .id();
    }

    @Test
    void readdingMembershipInOneTransactionPreservesBagAndTrackIdentity() {
        UUID owner = owner();
        UUID folder = library.createFolder(owner, "folder", null).id();
        UUID item = item(owner, List.of(folder));
        jdbc.update(
                "update loft.library_membership set created_at=? where library_track_id=?",
                java.sql.Timestamp.from(Instant.parse("2026-01-01T00:00:00Z")),
                item);
        var before = jdbc.queryForMap(
                "select id,track_id,created_at,xmin::text as version from loft.library_tracks where id=?", item);
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            library.removeMembership(owner, item, folder);
            var readded = library.folders(owner, item, List.of(folder));
            assertThat(readded.folderAddedAt().get(folder)).isAfter(Instant.parse("2026-01-01T00:00:00Z"));
        });
        assertThat(jdbc.queryForMap(
                        "select id,track_id,created_at,xmin::text as version from loft.library_tracks where id=?",
                        item))
                .isEqualTo(before);
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.library_membership where library_track_id=? and folder_id=?",
                        Integer.class,
                        item,
                        folder))
                .isEqualTo(1);
        assertThat(library.get(owner).items().getFirst().folderAddedAt()).containsKey(folder);
    }

    @Test
    void movingParentChangesDescendantDepthWithoutReplacingRows() {
        UUID owner = owner();
        var root = library.createFolder(owner, "root", null);
        var child = library.createFolder(owner, "child", root.id());
        var target = library.createFolder(owner, "target", null);
        var created = jdbc.queryForList("select id,created_at from loft.library_folder order by id");
        library.move(owner, root.id(), target.id());
        assertThat(jdbc.queryForObject("select depth from loft.library_folder where id=?", Integer.class, child.id()))
                .isEqualTo(3);
        assertThat(jdbc.queryForList("select id,created_at from loft.library_folder order by id"))
                .isEqualTo(created);
        library.move(owner, root.id(), null);
        assertThat(jdbc.queryForObject("select depth from loft.library_folder where id=?", Integer.class, child.id()))
                .isEqualTo(2);
    }

    @Test
    void deletingSubtreeCascadesOnlyItsMemberships() {
        UUID owner = owner();
        var root = library.createFolder(owner, "root", null);
        var child = library.createFolder(owner, "child", root.id());
        var keep = library.createFolder(owner, "keep", null);
        UUID item = item(owner, List.of(root.id(), child.id(), keep.id()));
        var bag = jdbc.queryForMap("select *,xmin::text as version from loft.library_tracks where id=?", item);
        var membership = jdbc.queryForMap(
                "select *,xmin::text as version from loft.library_membership where library_track_id=? and folder_id=?",
                item,
                keep.id());
        library.deleteFolder(owner, root.id());
        assertThat(library.get(owner).folders())
                .extracting(com.jeeklee.loft.track.application.dto.LibraryView.Folder::id)
                .containsExactly(keep.id());
        assertThat(jdbc.queryForMap("select *,xmin::text as version from loft.library_tracks where id=?", item))
                .isEqualTo(bag);
        assertThat(jdbc.queryForList(
                        "select *,xmin::text as version from loft.library_membership where library_track_id=?", item))
                .containsExactly(membership);
    }

    @Test
    void deferredFolderFkAllowsChildBeforeParentAndDeleteBeforeReplacement() {
        UUID owner = owner();
        UUID parent = UUID.randomUUID(), child = UUID.randomUUID();
        Instant at = Instant.parse("2026-01-01T00:00:00Z");
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            repository.lock(owner);
            Library before = repository.load(owner);
            repository.save(
                    owner,
                    before,
                    new Library(
                            List.of(
                                    new LibraryFolder(child, parent, "child", at),
                                    new LibraryFolder(parent, null, "parent", at)),
                            List.of()));
        });
        assertThat(library.get(owner).folders()).hasSize(2);
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            repository.lock(owner);
            Library before = repository.load(owner);
            repository.save(
                    owner,
                    before,
                    new Library(List.of(new LibraryFolder(UUID.randomUUID(), null, "parent", at)), List.of()));
        });
        assertThat(library.get(owner).folders()).hasSize(1);
    }
}
