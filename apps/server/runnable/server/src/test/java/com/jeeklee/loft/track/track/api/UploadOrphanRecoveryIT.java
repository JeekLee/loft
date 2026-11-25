package com.jeeklee.loft.track.track.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.shared.setting.storage.ImageObjects;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import com.jeeklee.loft.track.application.port.TrackFiles;
import com.jeeklee.loft.track.application.service.TrackService;
import com.jeeklee.loft.track.application.testing.Mp3Fixtures;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * TD-024 (#539): an mp3 or cover written before its row commits is never left behind. A write that never commits
 * (the process died, or the commit and its cleanup failed) keeps its durable write intent, and the removal sweep
 * removes the object once the intent is older than {@link ImageObjects#ORPHAN_GRACE}. Both orders of the race between
 * the row's claim and the sweep are pinned: sweep first refuses the late row (UPL-008); claim first makes the sweep
 * skip the claimed intents, and the committed upload's objects stay. Faults and stalls come from database triggers
 * and advisory locks on the real schema (no new Spring context, KI-008); the store is the context's local store.
 */
@IntegrationTest
@ActiveProfiles("e2e")
class UploadOrphanRecoveryIT {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final long BLOCK_KEY = 539_539L;
    private static final long CLAIM_KEY = 539_540L;

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    DataSource dataSource;

    @Autowired
    ImageObjects images;

    @Autowired
    TrackService uploads;

    @Autowired
    TrackFiles objects;

    @AfterEach
    void dropTriggers() {
        jdbc.execute("drop trigger if exists td024_upload_insert on loft.upload_tracks");
        jdbc.execute("drop function if exists loft.td024_upload_insert()");
        jdbc.execute("drop trigger if exists td024_intent_delete on loft.storage_write_intents");
        jdbc.execute("drop function if exists loft.td024_intent_delete()");
    }

    @Test
    void anObjectWhoseRowNeverCommitsIsSweptAfterTheGraceAndTheLateRowIsRefused() throws Exception {
        String session = new LoftHttp(port).devLogin("orphan-mp3@example.com", "고아");
        // The row's insert waits on an advisory lock this test holds: the object is written, the row not committed —
        // the state a process that dies right here leaves behind.
        insertTrigger("perform pg_advisory_lock(" + BLOCK_KEY + "); perform pg_advisory_unlock(" + BLOCK_KEY + ");");
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try (Connection holder = dataSource.getConnection();
                Statement lock = holder.createStatement()) {
            lock.execute("select pg_advisory_lock(" + BLOCK_KEY + ")");
            Future<HttpResponse<String>> upload = executor.submit(() -> new Multipart()
                    .file("file", "late.mp3", "audio/mpeg", Mp3Fixtures.cbr(50))
                    .send(port, "POST", "/api/uploads", session, true));
            await("the row's insert waits", () -> waitingOnAdvisoryLock() > 0);

            List<String> intents = intents();
            assertThat(intents).as("committed before the write").hasSize(1);
            String key = intents.getFirst();
            assertThat(key).startsWith("uploads/").endsWith(".mp3");
            assertThat(status(key)).as("written").isEqualTo(200);
            assertThat(count("upload_tracks")).isZero();
            assertThat(count("tracks")).isZero();
            assertThat(count("library_tracks")).isZero();

            assertThat(images.reconcile())
                    .as("young intents wait for the grace")
                    .isZero();
            jdbc.update("update loft.storage_write_intents set started_at = started_at - interval '2 hours'");
            assertThat(images.reconcile()).isEqualTo(1);
            assertThat(uploads.removeQueuedObjects()).isEqualTo(1);
            assertThat(status(key)).as("swept").isEqualTo(404);
            assertThat(intents()).isEmpty();

            // The stalled writer resumes: its intent is gone, so it must not commit a row naming a removed object.
            lock.execute("select pg_advisory_unlock(" + BLOCK_KEY + ")");
            HttpResponse<String> late = upload.get(20, TimeUnit.SECONDS);
            assertThat(late.statusCode()).as(late.body()).isEqualTo(503);
            assertThat(JSON.readTree(late.body()).get("code").asText()).isEqualTo("UPL-008");
            assertThat(count("upload_tracks")).isZero();
            assertThat(count("tracks")).isZero();
            assertThat(count("library_tracks")).isZero();
            assertThat(intents()).isEmpty();
            assertThat(status(key)).isEqualTo(404);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void aFailedRowCommitRemovesItsObjectsAndLeavesNoIntent() throws Exception {
        String session = new LoftHttp(port).devLogin("failed-commit@example.com", "실패");
        // Stall the insert long enough to see what was written, then fail it.
        insertTrigger("perform pg_advisory_lock(" + BLOCK_KEY + "); perform pg_advisory_unlock(" + BLOCK_KEY + ");"
                + " raise exception 'injected upload insert failure';");
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try (Connection holder = dataSource.getConnection();
                Statement lock = holder.createStatement()) {
            lock.execute("select pg_advisory_lock(" + BLOCK_KEY + ")");
            Future<HttpResponse<String>> upload = executor.submit(() -> new Multipart()
                    .file("file", "song.mp3", "audio/mpeg", Mp3Fixtures.cbr(50))
                    .file("cover", "cover.png", "image/png", Mp3Fixtures.png(500))
                    .send(port, "POST", "/api/uploads", session, true));
            await("the row's insert waits", () -> waitingOnAdvisoryLock() > 0);
            List<String> written = intents();
            assertThat(written).hasSize(2);
            for (String key : written) {
                assertThat(status(key)).as(key).isEqualTo(200);
            }
            lock.execute("select pg_advisory_unlock(" + BLOCK_KEY + ")");

            HttpResponse<String> failed = upload.get(20, TimeUnit.SECONDS);
            assertThat(failed.statusCode()).as(failed.body()).isEqualTo(500);
            assertThat(count("upload_tracks")).isZero();
            assertThat(count("tracks")).isZero();
            assertThat(count("library_tracks")).isZero();
            assertThat(intents()).isEmpty();
            assertThat(count("storage_object_removals")).isZero();
            for (String key : written) {
                assertThat(status(key)).as(key).isEqualTo(404);
            }
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void aSweepWhileTheRowCommitsSkipsTheClaimedIntentsAndTheUploadIsKept() throws Exception {
        String session = new LoftHttp(port).devLogin("kept@example.com", "보존");
        // The row's insert waits on lock A (to age the intents first); the claim's DELETE then holds the intent rows
        // and its AFTER DELETE trigger (fired at the end of the statement) waits on lock B: claimed, not committed.
        insertTrigger("perform pg_advisory_lock(" + BLOCK_KEY + "); perform pg_advisory_unlock(" + BLOCK_KEY + ");");
        jdbc.execute("create function loft.td024_intent_delete() returns trigger language plpgsql as $$ begin perform"
                + " pg_advisory_lock(" + CLAIM_KEY + "); perform pg_advisory_unlock(" + CLAIM_KEY + "); return old;"
                + " end $$");
        jdbc.execute("create trigger td024_intent_delete after delete on loft.storage_write_intents for each row"
                + " execute function loft.td024_intent_delete()");
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try (Connection holder = dataSource.getConnection();
                Statement lock = holder.createStatement()) {
            lock.execute("select pg_advisory_lock(" + BLOCK_KEY + "), pg_advisory_lock(" + CLAIM_KEY + ")");
            try {
                Future<HttpResponse<String>> upload = executor.submit(() -> new Multipart()
                        .file("file", "song.mp3", "audio/mpeg", Mp3Fixtures.cbr(50))
                        .file("cover", "cover.png", "image/png", Mp3Fixtures.png(500))
                        .send(port, "POST", "/api/uploads", session, true));
                await("the row's insert waits", () -> waitingOn(BLOCK_KEY) > 0);
                List<String> keys = intents();
                assertThat(keys).hasSize(2);
                jdbc.update("update loft.storage_write_intents set started_at = started_at - interval '2 hours'");
                lock.execute("select pg_advisory_unlock(" + BLOCK_KEY + ")");
                await("the claim holds the intents", () -> waitingOn(CLAIM_KEY) > 0);

                // Aged intents, but claimed by an uncommitted row: the sweep skips them (SKIP LOCKED), never waits.
                Future<Integer> sweep = executor.submit(images::reconcile);
                assertThat(sweep.get(5, TimeUnit.SECONDS)).isZero();
                assertThat(count("storage_object_removals")).isZero();

                lock.execute("select pg_advisory_unlock(" + CLAIM_KEY + ")");
                HttpResponse<String> created = upload.get(20, TimeUnit.SECONDS);
                assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
                assertThat(intents()).isEmpty();
                assertThat(storedObjects()).containsExactlyInAnyOrderElementsOf(keys);
                assertThat(images.reconcile()).isZero();
                uploads.removeQueuedObjects();
                for (String key : keys) {
                    assertThat(status(key)).as(key).isEqualTo(200);
                }
            } finally {
                lock.execute("select pg_advisory_unlock_all()");
            }
        } finally {
            executor.shutdownNow();
        }
    }

    private void insertTrigger(String body) {
        jdbc.execute("create function loft.td024_upload_insert() returns trigger language plpgsql as $$ begin " + body
                + " return new; end $$");
        jdbc.execute(
                "create trigger td024_upload_insert before insert on loft.upload_tracks for each row execute function"
                        + " loft.td024_upload_insert()");
    }

    /** The keys the stored upload rows name (audio and cover). */
    private List<String> storedObjects() {
        return jdbc.queryForList(
                "select object_key from (select 'uploads/' || owner_id || '/' || id || '.mp3' as object_key from"
                        + " loft.upload_tracks u join loft.tracks t using(id) union all select 'covers/' || id || '-' || cover_token || '.' ||"
                        + " lower(cover_format) from loft.upload_tracks where cover_token is not null) k order by 1",
                String.class);
    }

    private List<String> intents() {
        return jdbc.queryForList("select object_key from loft.storage_write_intents order by object_key", String.class);
    }

    private int count(String table) {
        Integer n = jdbc.queryForObject("select count(*) from loft." + table, Integer.class);
        return n == null ? 0 : n;
    }

    private int waitingOnAdvisoryLock() {
        return waitingOn(BLOCK_KEY);
    }

    /** Sessions waiting for advisory lock {@code key} (a small bigint key: classid 0, objid = key). */
    private int waitingOn(long key) {
        Integer n = jdbc.queryForObject(
                "select count(*) from pg_locks where locktype = 'advisory' and not granted and classid = 0 and objid = ?",
                Integer.class,
                key);
        return n == null ? 0 : n;
    }

    private int status(String key) {
        return Multipart.getBytes(
                        port, objects.readUrl(key, Duration.ofMinutes(5)).uri().toString())
                .statusCode();
    }

    /** Polls a database condition (no Awaitility on this classpath); not a fixed sleep. */
    private static void await(String what, BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("timed out: " + what);
            }
            Thread.sleep(20);
        }
    }
}
