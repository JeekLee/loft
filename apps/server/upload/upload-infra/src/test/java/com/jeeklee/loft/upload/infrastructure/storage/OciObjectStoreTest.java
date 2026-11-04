package com.jeeklee.loft.upload.infrastructure.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.upload.application.port.ObjectStoreException;
import com.jeeklee.loft.upload.application.port.ReadUrl;
import java.net.URI;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** M5 plan P3: object-scoped ObjectRead PARs, 1 h, reused while ≥15 min are left, expired ones cleaned up. */
class OciObjectStoreTest {

    static final URI ENDPOINT = URI.create("https://ns.objectstorage.ap-chuncheon-1.oci.customer-oci.com");
    static final String MP3 = "uploads/0190f0a0-0000-7000-8000-000000000001/0190f0a0-0000-7000-8000-000000000002.mp3";
    static final String COVER = "covers/0190f0a0-0000-7000-8000-000000000002-0123456789abcdef.png";
    static final Duration HOUR = Duration.ofHours(1);

    final MutableClock clock = new MutableClock(Instant.parse("2026-11-05T10:00:00Z"));
    final FakeOciStorageClient oci = new FakeOciStorageClient();
    final OciObjectStore store = new OciObjectStore(oci, ENDPOINT, clock);

    @Test
    void aReadUrlIsAnObjectScopedReadParForOneHourOnTheNamespaceHost() {
        ReadUrl url = store.readUrl(MP3, HOUR);

        assertThat(oci.created).hasSize(1);
        FakeOciStorageClient.Par par = oci.created.getFirst();
        assertThat(par.objectName()).isEqualTo(MP3);
        assertThat(par.name()).startsWith(OciObjectStore.PAR_NAME_PREFIX);
        assertThat(par.expiresAt()).isEqualTo(Instant.parse("2026-11-05T11:00:00Z"));
        assertThat(url.expiresAt()).isEqualTo(par.expiresAt());
        assertThat(url.uri()).isEqualTo(URI.create(ENDPOINT + "/p/token-1/n/ns/b/loft-uploads-prod/o/" + MP3));
    }

    @Test
    void theSameParIsReusedWhileAtLeastFifteenMinutesAreLeft() {
        ReadUrl first = store.readUrl(MP3, HOUR);

        clock.advance(Duration.ofMinutes(45)); // exactly 15 min left
        ReadUrl again = store.readUrl(MP3, HOUR);

        assertThat(again).isEqualTo(first);
        assertThat(oci.created).hasSize(1);
    }

    @Test
    void aNewParIsMadeOnceLessThanFifteenMinutesAreLeft() {
        ReadUrl first = store.readUrl(MP3, HOUR);

        clock.advance(Duration.ofMinutes(45).plusMillis(1));
        ReadUrl fresh = store.readUrl(MP3, HOUR);

        assertThat(oci.created).hasSize(2);
        assertThat(fresh.uri()).isNotEqualTo(first.uri());
        assertThat(fresh.expiresAt()).isEqualTo(clock.instant().plus(HOUR));
    }

    @Test
    void eachObjectGetsItsOwnPar() {
        store.readUrl(MP3, HOUR);
        store.readUrl(COVER, HOUR);

        assertThat(oci.created).extracting(FakeOciStorageClient.Par::objectName).containsExactly(MP3, COVER);
    }

    @Test
    void aShorterTtlIsHonoured() {
        ReadUrl url = store.readUrl(MP3, Duration.ofMinutes(30));

        assertThat(url.expiresAt()).isEqualTo(clock.instant().plus(Duration.ofMinutes(30)));
    }

    @Test
    void deletingAnObjectForgetsItsParSoTheKeyNeverServesAnOldUrl() {
        store.readUrl(MP3, HOUR);

        store.delete(MP3);
        store.readUrl(MP3, HOUR);

        assertThat(oci.deletedObjects).containsExactly(MP3);
        assertThat(oci.created).hasSize(2);
        assertThat(oci.deletedPars).containsExactly("par-1");
    }

    @Test
    void putAndDeleteGoToTheBucket() {
        store.put(MP3, Path.of("/tmp/x.mp3"), "audio/mpeg");

        assertThat(oci.puts).containsExactly(MP3 + " audio/mpeg /tmp/x.mp3");
    }

    @Test
    void onlyUploadKeysAreAccepted() {
        for (String key : new String[] {"postgres/loft-20261105.dump.zst", "covers/x.png", "../uploads/a.mp3", ""}) {
            assertThatThrownBy(() -> store.put(key, Path.of("/tmp/x"), "audio/mpeg"))
                    .isInstanceOf(ObjectStoreException.class);
            assertThatThrownBy(() -> store.delete(key)).isInstanceOf(ObjectStoreException.class);
            assertThatThrownBy(() -> store.readUrl(key, HOUR)).isInstanceOf(ObjectStoreException.class);
        }
        assertThat(oci.puts).isEmpty();
        assertThat(oci.deletedObjects).isEmpty();
        assertThat(oci.created).isEmpty();
    }

    @Test
    void storeFailuresBecomeObjectStoreExceptions() {
        oci.failNext = new IllegalStateException("503 from OCI");

        assertThatThrownBy(() -> store.put(MP3, Path.of("/tmp/x.mp3"), "audio/mpeg"))
                .isInstanceOf(ObjectStoreException.class)
                .hasCauseInstanceOf(IllegalStateException.class);

        oci.failNext = new IllegalStateException("503 from OCI");
        assertThatThrownBy(() -> store.readUrl(MP3, HOUR)).isInstanceOf(ObjectStoreException.class);

        oci.failNext = new IllegalStateException("503 from OCI");
        assertThatThrownBy(() -> store.delete(MP3)).isInstanceOf(ObjectStoreException.class);
    }

    @Test
    void cleanupDeletesOnlyExpiredLoftMediaPars() {
        Instant now = clock.instant();
        oci.existing.put("a", new FakeOciStorageClient.Par("a", "loft-media-old", MP3, now.minusSeconds(1)));
        oci.existing.put("b", new FakeOciStorageClient.Par("b", "loft-media-edge", MP3, now));
        oci.existing.put("c", new FakeOciStorageClient.Par("c", "loft-media-live", MP3, now.plusSeconds(60)));
        oci.existing.put("d", new FakeOciStorageClient.Par("d", "someone-else", MP3, now.minusSeconds(3600)));
        oci.existing.put("e", new FakeOciStorageClient.Par("e", "loft-mediaX", MP3, now.minusSeconds(3600)));

        int removed = store.deleteExpiredPars();

        assertThat(removed).isEqualTo(2);
        assertThat(oci.deletedPars).containsExactlyInAnyOrder("a", "b");
        assertThat(oci.listedWithPrefix).containsExactly(OciObjectStore.PAR_NAME_PREFIX);
    }

    @Test
    void cleanupKeepsGoingWhenOneDeleteFails() {
        Instant past = clock.instant().minusSeconds(10);
        oci.existing.put("a", new FakeOciStorageClient.Par("a", "loft-media-1", MP3, past));
        oci.existing.put("b", new FakeOciStorageClient.Par("b", "loft-media-2", MP3, past));
        oci.failParDelete = "a";

        assertThat(store.deleteExpiredPars()).isEqualTo(1);
        assertThat(oci.deletedPars).containsExactly("b");
    }

    @Test
    void cleanupAlsoForgetsExpiredCacheEntries() {
        store.readUrl(MP3, HOUR);
        clock.advance(HOUR.plusSeconds(1));

        store.deleteExpiredPars();

        assertThat(store.cachedUrls()).isZero();
    }

    /** A fake OCI Object Storage bucket: records calls, hands out PAR tokens in order. */
    static final class FakeOciStorageClient implements OciStorageClient {

        record Par(String id, String name, String objectName, Instant expiresAt) {}

        final List<String> puts = new ArrayList<>();
        final List<String> deletedObjects = new ArrayList<>();
        final List<Par> created = new ArrayList<>();
        final List<String> deletedPars = new ArrayList<>();
        final List<String> listedWithPrefix = new ArrayList<>();
        final Map<String, Par> existing = new LinkedHashMap<>();

        @Nullable
        RuntimeException failNext;

        @Nullable
        String failParDelete;

        private void maybeFail() {
            RuntimeException e = failNext;
            if (e != null) {
                failNext = null;
                throw e;
            }
        }

        @Override
        public void putObject(String key, Path file, String contentType) {
            maybeFail();
            puts.add(key + " " + contentType + " " + file);
        }

        @Override
        public void deleteObject(String key) {
            maybeFail();
            deletedObjects.add(key);
        }

        @Override
        public CreatedPar createObjectReadPar(String name, String objectName, Instant expiresAt) {
            maybeFail();
            int n = created.size() + 1;
            Par par = new Par("par-" + n, name, objectName, expiresAt);
            created.add(par);
            existing.put(par.id(), par);
            return new CreatedPar(par.id(), "/p/token-" + n + "/n/ns/b/loft-uploads-prod/o/" + objectName);
        }

        @Override
        public List<ParSummary> listPars(String namePrefix) {
            maybeFail();
            listedWithPrefix.add(namePrefix);
            return existing.values().stream()
                    .filter(p -> p.name().startsWith(namePrefix))
                    .map(p -> new ParSummary(p.id(), p.name(), p.expiresAt()))
                    .toList();
        }

        @Override
        public void deletePar(String parId) {
            maybeFail();
            if (parId.equals(failParDelete)) {
                throw new IllegalStateException("refused");
            }
            deletedPars.add(parId);
            existing.remove(parId);
        }
    }

    static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration d) {
            now = now.plus(d);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
