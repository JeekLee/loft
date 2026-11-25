package com.jeeklee.loft.track;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.application.service.AccountService;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.support.*;
import com.jeeklee.loft.track.application.dto.TrackMeta;
import com.jeeklee.loft.track.application.port.TrackPlayback.Resolved;
import com.jeeklee.loft.track.application.service.*;
import com.jeeklee.loft.track.application.testing.Mp3Fixtures;
import com.jeeklee.loft.track.domain.model.common.MemberId;
import java.io.ByteArrayInputStream;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@IntegrationTest
@ActiveProfiles("e2e")
class TrackAccountDeletionIT {
    @Autowired
    LibraryService library;

    @Autowired
    TrackService uploads;

    @Autowired
    TrackAccountDeletion deletion;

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

    @Autowired
    org.springframework.transaction.PlatformTransactionManager transactions;

    @Autowired
    com.jeeklee.loft.shared.setting.storage.config.StorageProperties storage;

    @Test
    void uploadBetweenPhasesIsRejectedAndLeavesNoRowsOrObjects() throws Exception {
        UUID owner = create("review-gap@example.com");
        populate(owner);
        // Commit the identity deletion without delivering its event, to pause between cleanup phases.
        new org.springframework.transaction.support.TransactionTemplate(transactions)
                .executeWithoutResult(status -> users.delete(new UserId(owner.toString())));
        uploads.deleteAllOf(MemberId.of(owner));
        rejectLateUpload(owner);
        deletion.delete(owner);
        assertThat(counts(owner).values()).allMatch(count -> count == 0);
    }

    @Test
    void uploadAfterCleanupIsRejectedAndCannotRecreateLibrary() throws Exception {
        UUID owner = create("review-late@example.com");
        populate(owner);
        accounts.delete(new UserId(owner.toString()));
        rejectLateUpload(owner);
        assertThat(counts(owner).values()).allMatch(count -> count == 0);
    }

    @Test
    void collectionWriterAfterDeletionCannotRecreateOwner() {
        UUID owner = create("late-folder@example.com");
        accounts.delete(new UserId(owner.toString()));
        assertThatThrownBy(() -> library.createFolder(owner, "late", null)).hasMessageStartingWith("IDN-005:");
        assertThat(counts(owner).values()).allMatch(count -> count == 0);
    }

    @Test
    void phaseTwoRefusesToStrandAnUpload() {
        UUID owner = create("defensive-phase-two@example.com");
        populate(owner);
        Map<String, Integer> before = counts(owner);
        assertThatThrownBy(() -> deletion.delete(owner))
                .hasRootCauseInstanceOf(IllegalStateException.class)
                .hasMessage("Uploads must be removed through TrackService before collection cleanup");
        assertThat(counts(owner)).isEqualTo(before);
    }

    @Test
    void cleanupWaitsForUncommittedFirstCollectionWriter() throws Exception {
        UUID owner = create("first-writer@example.com");
        var inserted = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        var writerPid = new java.util.concurrent.atomic.AtomicInteger();
        try (var executor = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            var writer =
                    executor.submit(() -> new org.springframework.transaction.support.TransactionTemplate(transactions)
                            .executeWithoutResult(status -> {
                                writerPid.set(jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class));
                                library.createFolder(owner, "in flight", null);
                                inserted.countDown();
                                try {
                                    if (!release.await(10, java.util.concurrent.TimeUnit.SECONDS)) {
                                        throw new AssertionError("cleanup never waited for writer");
                                    }
                                } catch (InterruptedException e) {
                                    Thread.currentThread().interrupt();
                                    throw new AssertionError(e);
                                }
                            }));
            try {
                assertThat(inserted.await(10, java.util.concurrent.TimeUnit.SECONDS))
                        .isTrue();
                new org.springframework.transaction.support.TransactionTemplate(transactions)
                        .executeWithoutResult(status -> users.delete(new UserId(owner.toString())));
                uploads.deleteAllOf(MemberId.of(owner));
                var cleanup = executor.submit(() -> deletion.delete(owner));
                org.awaitility.Awaitility.await()
                        .atMost(java.time.Duration.ofSeconds(5))
                        .untilAsserted(() -> assertThat(jdbc.queryForObject(
                                        "SELECT count(*) FROM pg_stat_activity WHERE ? = ANY(pg_blocking_pids(pid))",
                                        Integer.class,
                                        writerPid.get()))
                                .isGreaterThan(0));
                release.countDown();
                writer.get(10, java.util.concurrent.TimeUnit.SECONDS);
                cleanup.get(10, java.util.concurrent.TimeUnit.SECONDS);
                assertThat(counts(owner).values()).allMatch(count -> count == 0);
            } finally {
                release.countDown();
            }
        }
    }

    void rejectLateUpload(UUID owner) throws Exception {
        var root = java.nio.file.Path.of(
                storage.local().dir().isEmpty()
                        ? System.getProperty("java.io.tmpdir") + "/loft-storage"
                        : storage.local().dir());
        Set<java.nio.file.Path> before;
        try (var paths = java.nio.file.Files.walk(root)) {
            before = paths.filter(java.nio.file.Files::isRegularFile).collect(java.util.stream.Collectors.toSet());
        }
        assertThatThrownBy(() -> uploads.upload(
                        MemberId.of(owner),
                        new ByteArrayInputStream(Mp3Fixtures.cbr(100)),
                        "late.mp3",
                        new TrackMeta("late"),
                        null))
                .hasMessageStartingWith("IDN-005:");
        try (var paths = java.nio.file.Files.walk(root)) {
            assertThat(paths.filter(java.nio.file.Files::isRegularFile).collect(java.util.stream.Collectors.toSet()))
                    .isEqualTo(before);
        }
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
