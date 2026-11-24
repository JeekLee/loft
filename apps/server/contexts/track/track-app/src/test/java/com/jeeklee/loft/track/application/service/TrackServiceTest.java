package com.jeeklee.loft.track.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.track.application.dto.CoverInput;
import com.jeeklee.loft.track.application.dto.TrackMeta;
import com.jeeklee.loft.track.application.dto.TrackView;
import com.jeeklee.loft.track.application.event.UploadTrackDeleted;
import com.jeeklee.loft.track.application.support.MutableClock;
import com.jeeklee.loft.track.application.support.RecordingEvents;
import com.jeeklee.loft.track.application.testing.FakeTrackFiles;
import com.jeeklee.loft.track.application.testing.InMemoryTrackRepository;
import com.jeeklee.loft.track.application.testing.InMemoryTrackWriteJournal;
import com.jeeklee.loft.track.application.testing.Mp3Fixtures;
import com.jeeklee.loft.track.application.testing.StubMp3Probe;
import com.jeeklee.loft.track.domain.model.common.MemberId;
import com.jeeklee.loft.track.domain.model.track.AudioFacts;
import com.jeeklee.loft.track.domain.model.track.TrackId;
import com.jeeklee.loft.track.domain.model.track.TrackTitle;
import com.jeeklee.loft.track.domain.model.track.UploadTrack;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.SplittableRandom;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

class TrackServiceTest {

    private static final long MIB = 1024L * 1024L;
    private static final MemberId LUNA = new MemberId("0190a000-0000-7000-8000-0000000000aa");
    private static final MemberId MIRO = new MemberId("0190a000-0000-7000-8000-0000000000bb");

    @TempDir
    Path staging;

    private final MutableClock clock = new MutableClock(Instant.parse("2026-11-05T10:00:00Z"));
    private final InMemoryTrackRepository uploads = new InMemoryTrackRepository();
    private final FakeTrackFiles objects = new FakeTrackFiles(clock);
    private final InMemoryTrackWriteJournal journal = new InMemoryTrackWriteJournal();
    private final StubMp3Probe probe = new StubMp3Probe();
    private final RecordingEvents events = new RecordingEvents();
    private TrackService service;

    @BeforeEach
    void setUp() {
        service = new TrackService(
                uploads,
                new com.jeeklee.loft.track.application.testing.InMemoryTrackObjectRemovals(uploads, objects),
                objects,
                probe,
                new TrackIdGenerator(clock, new SplittableRandom(7)),
                clock,
                com.jeeklee.loft.track.application.testing.UploadTransactionsFixture.create(
                        uploads, journal, events, clock),
                staging);
    }

    @AfterEach
    void stagingIsAlwaysEmptyAfterwards() throws IOException {
        try (Stream<Path> left = Files.list(staging)) {
            assertThat(left).isEmpty();
        }
    }

    @Test
    void storesTheMp3AndItsRow() {
        TrackView view = service.upload(LUNA, mp3(10), "My Song.mp3", TrackMeta.empty(), null);

        assertThat(view.title()).isEqualTo("My Song");
        assertThat(view.ownerId()).isEqualTo(LUNA);
        assertThat(view.sizeBytes()).isEqualTo(10 * Mp3Fixtures.FRAME_128);
        assertThat(view.durationMs()).isEqualTo(180_000);
        assertThat(view.encoderDelaySamples()).isEqualTo(576);
        assertThat(view.encoderPaddingSamples()).isEqualTo(1_000);
        assertThat(view.hasCover()).isFalse();
        assertThat(view.createdAt()).isEqualTo(clock.instant());
        String key = "uploads/" + LUNA + "/" + view.uploadId() + ".mp3";
        assertThat(objects.objects()).containsOnlyKeys(key);
        assertThat(objects.contentType(key)).isEqualTo("audio/mpeg");
        assertThat(uploads.find(view.uploadId())).isPresent();
        assertThat(uploads.locks()).containsExactly(LUNA);
    }

    @Test
    void exactlyTwentyMegabytesIsAccepted() {
        TrackView view = service.upload(
                LUNA, new ByteArrayInputStream(Mp3Fixtures.cbrOfSize(20 * MIB)), "big.mp3", TrackMeta.empty(), null);

        assertThat(view.sizeBytes()).isEqualTo(20 * MIB);
    }

    @Test
    void oneByteMoreIsRefusedWithoutReadingTheRest() {
        CountingStream body = new CountingStream(25 * MIB);

        assertCode(() -> service.upload(LUNA, body, "big.mp3", TrackMeta.empty(), null), "UPL-002");
        assertThat(body.read).isLessThanOrEqualTo(20 * MIB + 64 * 1024);
        assertThat(objects.objects()).isEmpty();

        byte[] overByOne = Mp3Fixtures.cbrOfSize(20 * MIB + 1);
        assertCode(
                () -> service.upload(LUNA, new ByteArrayInputStream(overByOne), "big.mp3", TrackMeta.empty(), null),
                "UPL-002");
    }

    @Test
    void notAnMp3IsRefused() {
        byte[] png = Mp3Fixtures.png(5_000);

        assertCode(
                () -> service.upload(LUNA, new ByteArrayInputStream(png), "cover.mp3", TrackMeta.empty(), null),
                "UPL-001");
        assertCode(
                () -> service.upload(LUNA, new ByteArrayInputStream(new byte[0]), "empty.mp3", TrackMeta.empty(), null),
                "UPL-001");
        assertThat(objects.objects()).isEmpty();
    }

    @Test
    void titleComesFromTheUserThenId3ThenTheFileName() {
        probe.tags("Song", "Band");
        assertThat(service.upload(LUNA, mp3(1), "a.mp3", new TrackMeta("  Mine "), null)
                        .title())
                .isEqualTo("Mine");
        assertThat(service.upload(LUNA, mp3(1), "a.mp3", TrackMeta.empty(), null)
                        .title())
                .isEqualTo("Band - Song");
        probe.tags("Song", null);
        assertThat(service.upload(LUNA, mp3(1), "a.mp3", TrackMeta.empty(), null)
                        .title())
                .isEqualTo("Song");
        probe.tags(null, "Band");
        assertThat(service.upload(LUNA, mp3(1), "dir/노래 파일.MP3", TrackMeta.empty(), null)
                        .title())
                .isEqualTo("노래 파일");
        assertThat(service.upload(LUNA, mp3(1), null, TrackMeta.empty(), null).title())
                .isEqualTo("Untitled");
    }

    @Test
    void badMetaIsRefusedBeforeAnythingIsStored() {
        assertCode(() -> service.upload(LUNA, mp3(1), "a.mp3", new TrackMeta(" "), null), "UPL-006");
        assertCode(() -> service.upload(LUNA, mp3(1), "a.mp3", new TrackMeta("x".repeat(101)), null), "UPL-006");
        assertThat(objects.objects()).isEmpty();
    }

    @Test
    void aSentCoverIsStoredByItsBytesFormat() {
        TrackView view = service.upload(
                LUNA, mp3(1), "a.mp3", TrackMeta.empty(), new CoverInput(stream(Mp3Fixtures.png(1_000))));

        assertThat(view.hasCover()).isTrue();
        String key = coverKey(view);
        assertThat(key).matches("covers/" + view.uploadId() + "-[0-9a-f]{16}\\.png");
        assertThat(objects.objects()).containsKey(key);
        assertThat(objects.contentType(key)).isEqualTo("image/png");
        assertThat(uploads.usedBytes(LUNA)).isEqualTo(Mp3Fixtures.FRAME_128 + 1_000);
    }

    @Test
    void aBadCoverIsRefused() {
        assertCode(
                () -> service.upload(
                        LUNA, mp3(1), "a.mp3", TrackMeta.empty(), new CoverInput(stream(new byte[] {'G', 'I', 'F'}))),
                "UPL-007");
        assertCode(
                () -> service.upload(
                        LUNA,
                        mp3(1),
                        "a.mp3",
                        TrackMeta.empty(),
                        new CoverInput(stream(Mp3Fixtures.jpeg((int) (2 * MIB) + 1)))),
                "UPL-007");
        assertThat(objects.objects()).isEmpty();
        TrackView exact = service.upload(
                LUNA, mp3(1), "a.mp3", TrackMeta.empty(), new CoverInput(stream(Mp3Fixtures.jpeg((int) (2 * MIB)))));
        assertThat(exact.hasCover()).isTrue();
    }

    @Test
    void theId3PictureIsTheCoverWhenNoneIsSent() {
        probe.picture(Mp3Fixtures.jpeg(3_000));
        TrackView fromTag = service.upload(LUNA, mp3(1), "a.mp3", TrackMeta.empty(), null);
        assertThat(coverKey(fromTag)).endsWith(".jpg");
        assertThat(objects.objects()).containsKey(coverKey(fromTag));

        TrackView sent =
                service.upload(LUNA, mp3(1), "a.mp3", TrackMeta.empty(), new CoverInput(stream(Mp3Fixtures.png(10))));
        assertThat(coverKey(sent)).endsWith(".png");
        assertThat(objects.objects()).containsKey(coverKey(sent));

        probe.picture(new byte[] {'G', 'I', 'F', '8', '9', 'a'});
        assertThat(service.upload(LUNA, mp3(1), "a.mp3", TrackMeta.empty(), null)
                        .hasCover())
                .isFalse();
        probe.picture(Mp3Fixtures.png((int) (2 * MIB) + 1));
        assertThat(service.upload(LUNA, mp3(1), "a.mp3", TrackMeta.empty(), null)
                        .hasCover())
                .isFalse();
    }

    @Test
    void quotaCountsMp3sAndCovers() {
        seed(LUNA, 199 * MIB);
        byte[] twoMegabytes = Mp3Fixtures.cbrOfSize(2 * MIB);

        assertCode(() -> service.upload(LUNA, stream(twoMegabytes), "a.mp3", TrackMeta.empty(), null), "UPL-003");
        assertThat(objects.objects()).isEmpty();
        assertThat(uploads.usedBytes(LUNA)).isEqualTo(199 * MIB);

        // Someone else's usage does not count.
        assertThat(service.upload(MIRO, stream(twoMegabytes), "a.mp3", TrackMeta.empty(), null)
                        .sizeBytes())
                .isEqualTo(2 * MIB);
        // What is left (1 MB) still fits.
        assertThat(service.upload(LUNA, stream(Mp3Fixtures.cbrOfSize(MIB)), "a.mp3", TrackMeta.empty(), null)
                        .sizeBytes())
                .isEqualTo(MIB);
    }

    @Test
    void storageFailureLeavesNoRow() {
        objects.failPuts(true);

        assertCode(() -> service.upload(LUNA, mp3(1), "a.mp3", TrackMeta.empty(), null), "UPL-008");
        assertThat(uploads.byOwner(LUNA)).isEmpty();
    }

    @Test
    void ownersEditTitle() {
        TrackView view = service.upload(LUNA, mp3(1), "a.mp3", TrackMeta.empty(), null);

        TrackView renamed = service.update(LUNA, view.uploadId(), new TrackMeta("New"));
        assertThat(renamed.title()).isEqualTo("New");

        assertCode(() -> service.update(LUNA, view.uploadId(), new TrackMeta("")), "UPL-006");
        assertCode(() -> service.update(MIRO, view.uploadId(), new TrackMeta("Theirs")), "UPL-004");
        assertCode(
                () -> service.update(LUNA, new TrackId("0190a000-0000-7000-8000-00000000ffff"), new TrackMeta("x")),
                "UPL-004");
    }

    @Test
    void replacingTheCoverStoresANewKeyAndRemovesTheOldObject() {
        TrackView view =
                service.upload(LUNA, mp3(1), "a.mp3", TrackMeta.empty(), new CoverInput(stream(Mp3Fixtures.png(100))));
        String oldKey = coverKey(view);

        TrackView replaced = service.replaceCover(LUNA, view.uploadId(), new CoverInput(stream(Mp3Fixtures.png(50))));

        assertThat(replaced.hasCover()).isTrue();
        String newKey = coverKey(replaced);
        assertThat(newKey).isNotEqualTo(oldKey).endsWith(".png");
        assertThat(objects.objects()).containsKey(newKey).doesNotContainKey(oldKey);
        assertThat(uploads.removalQueue()).isEmpty();
        assertThat(uploads.usedBytes(LUNA)).isEqualTo(Mp3Fixtures.FRAME_128 + 50);
        assertCode(
                () -> service.replaceCover(MIRO, view.uploadId(), new CoverInput(stream(Mp3Fixtures.png(10)))),
                "UPL-004");
        assertCode(
                () -> service.replaceCover(LUNA, view.uploadId(), new CoverInput(stream(new byte[] {1, 2, 3}))),
                "UPL-007");
    }

    @Test
    void aQueuedRemovalNeverHitsTheLiveCover() {
        // Review I1: jpg -> png while the store refuses deletes (the jpg stays queued), then png -> jpg. The queued
        // removals run later and must leave the live jpg alone.
        TrackView view =
                service.upload(LUNA, mp3(1), "a.mp3", TrackMeta.empty(), new CoverInput(stream(Mp3Fixtures.jpeg(100))));
        String firstJpg = coverKey(view);
        objects.failDeletes(true);
        String png = coverKey(service.replaceCover(LUNA, view.uploadId(), new CoverInput(stream(Mp3Fixtures.png(60)))));
        String secondJpg =
                coverKey(service.replaceCover(LUNA, view.uploadId(), new CoverInput(stream(Mp3Fixtures.jpeg(70)))));
        assertThat(uploads.removalQueue()).containsExactlyInAnyOrder(firstJpg, png);
        assertThat(secondJpg).isNotEqualTo(firstJpg).endsWith(".jpg");

        objects.failDeletes(false);
        assertThat(service.removeQueuedObjects()).isEqualTo(2);

        assertThat(objects.objects()).containsOnlyKeys(audioKey(view), secondJpg);
        assertThat(uploads.removalQueue()).isEmpty();
    }

    @Test
    void aQueuedKeyThatALiveRowStillUsesIsDequeuedNotDeleted() {
        TrackView view =
                service.upload(LUNA, mp3(1), "a.mp3", TrackMeta.empty(), new CoverInput(stream(Mp3Fixtures.png(10))));
        uploads.queueObjectRemoval(List.of(audioKey(view), coverKey(view)));

        assertThat(service.removeQueuedObjects()).isZero();

        assertThat(objects.objects()).containsOnlyKeys(audioKey(view), coverKey(view));
        assertThat(uploads.removalQueue()).isEmpty();
    }

    @Test
    void aDeleteRemovesOnlyItsOwnObjectsAndLeavesTheBacklogToTheSweeper() {
        // Review M1: someone else's queued key is not removed inside this request.
        String backlog = "covers/0190a000-0000-7000-8000-00000000beef-0123456789abcdef.png";
        uploads.queueObjectRemoval(List.of(backlog));
        TrackView view = service.upload(LUNA, mp3(1), "a.mp3", TrackMeta.empty(), null);

        service.delete(LUNA, view.uploadId());

        assertThat(uploads.removalQueue()).containsExactly(backlog);
        assertThat(objects.objects()).isEmpty();
        assertThat(service.removeQueuedObjects()).isEqualTo(1);
        assertThat(uploads.removalQueue()).isEmpty();
    }

    @Test
    void aCoverStoredWhileTheUploadIsDeletedIsRemovedAgain() {
        TrackView view =
                service.upload(LUNA, mp3(1), "a.mp3", TrackMeta.empty(), new CoverInput(stream(Mp3Fixtures.png(100))));
        FakeTrackFiles racing = new FakeTrackFiles(clock) {
            @Override
            public void put(String key, Path file, String contentType) {
                super.put(key, file, contentType);
                uploads.remove(view.uploadId()); // the owner deletes it from another tab meanwhile
            }
        };
        TrackService raced = new TrackService(
                uploads,
                new com.jeeklee.loft.track.application.testing.InMemoryTrackObjectRemovals(uploads, racing),
                racing,
                probe,
                new TrackIdGenerator(clock, new SplittableRandom(8)),
                clock,
                com.jeeklee.loft.track.application.testing.UploadTransactionsFixture.create(
                        uploads, journal, events, clock),
                staging);

        assertCode(
                () -> raced.replaceCover(LUNA, view.uploadId(), new CoverInput(stream(Mp3Fixtures.png(50)))),
                "UPL-004");
        assertThat(racing.objects()).isEmpty();
    }

    // TD-024: every object is journaled (committed) before it is written, and the row's transaction claims it.

    @Test
    void everyObjectIsJournaledBeforeItIsWrittenAndClaimedWithTheRow() {
        List<String> journaledAtPut = new java.util.ArrayList<>();
        TrackService checked = serviceOver(new FakeTrackFiles(clock) {
            @Override
            public void put(String key, Path file, String contentType) {
                assertThat(journal.intents()).as("intent before put").containsKey(key);
                journaledAtPut.add(key);
                super.put(key, file, contentType);
            }
        });

        TrackView view =
                checked.upload(LUNA, mp3(1), "a.mp3", TrackMeta.empty(), new CoverInput(stream(Mp3Fixtures.png(10))));

        String firstCover = coverKey(view);
        assertThat(journaledAtPut).containsExactly(audioKey(view), firstCover);
        assertThat(journal.intents()).isEmpty();

        TrackView replaced = checked.replaceCover(LUNA, view.uploadId(), new CoverInput(stream(Mp3Fixtures.png(20))));

        assertThat(journaledAtPut).containsExactly(audioKey(view), firstCover, coverKey(replaced));
        assertThat(journal.intents()).isEmpty();
    }

    @Test
    void aFailedRowCommitWhoseCleanupAlsoFailsLeavesTheIntentsForTheSweep() {
        seed(LUNA, 200 * MIB - Mp3Fixtures.FRAME_128 - 10 - 20);
        // Another tab fills the quota while this one writes: the row's transaction then refuses (UPL-003).
        TrackService racing = serviceOver(new FakeTrackFiles(clock) {
            @Override
            public void put(String key, Path file, String contentType) {
                super.put(key, file, contentType);
                if (key.startsWith("covers/")) {
                    seed(LUNA, 25);
                    failDeletes(true);
                    uploads.failQueueing(true);
                }
            }
        });

        assertCode(
                () -> racing.upload(
                        LUNA, mp3(1), "b.mp3", TrackMeta.empty(), new CoverInput(stream(Mp3Fixtures.png(10)))),
                "UPL-003");

        assertThat(uploads.byOwner(LUNA)).noneMatch(upload -> upload.title().equals("b"));
        // Neither the immediate delete nor the removal queue took them: the durable intents name both objects.
        assertThat(journal.intents())
                .hasSize(2)
                .allSatisfy((key, at) -> assertThat(at).isEqualTo(clock.instant()));
        assertThat(journal.intents().keySet())
                .anyMatch(key -> key.startsWith("uploads/"))
                .anyMatch(key -> key.startsWith("covers/"));
    }

    @Test
    void aFailedRowCommitQueuesWhatItCannotDeleteAndForgetsTheIntentsTogether() {
        seed(LUNA, 200 * MIB - Mp3Fixtures.FRAME_128 - 20);
        TrackService racing = serviceOver(new FakeTrackFiles(clock) {
            @Override
            public void put(String key, Path file, String contentType) {
                super.put(key, file, contentType);
                seed(LUNA, 25);
                failDeletes(true);
            }
        });

        assertCode(() -> racing.upload(LUNA, mp3(1), "b.mp3", TrackMeta.empty(), null), "UPL-003");

        assertThat(uploads.removalQueue()).hasSize(1).allMatch(key -> key.startsWith("uploads/"));
        assertThat(journal.intents()).isEmpty();
    }

    @Test
    void anUploadWhoseIntentTheSweepAlreadyTookIsRefused() {
        // The sweep (grace one hour) took the intent of a write that outlived it: committing the row now would name
        // an object that is about to be removed.
        journal.beforeClaim = () -> journal.intents().keySet().forEach(journal::remove);

        assertCode(() -> service.upload(LUNA, mp3(1), "a.mp3", TrackMeta.empty(), null), "UPL-008");

        // (The row's rollback is the database's: UploadOrphanRecoveryIT. These fakes have no transactions.)
        assertThat(objects.objects()).isEmpty();
        assertThat(journal.intents()).isEmpty();
    }

    private TrackService serviceOver(FakeTrackFiles store) {
        return new TrackService(
                uploads,
                new com.jeeklee.loft.track.application.testing.InMemoryTrackObjectRemovals(uploads, store),
                store,
                probe,
                new TrackIdGenerator(clock, new SplittableRandom(11)),
                clock,
                com.jeeklee.loft.track.application.testing.UploadTransactionsFixture.create(
                        uploads, journal, events, clock),
                staging);
    }

    @Test
    void aCoverThatDoesNotFitIsRefused() {
        TrackView view = service.upload(LUNA, mp3(1), "a.mp3", TrackMeta.empty(), null);
        seed(LUNA, 200 * MIB - Mp3Fixtures.FRAME_128 - 10);

        assertCode(
                () -> service.replaceCover(LUNA, view.uploadId(), new CoverInput(stream(Mp3Fixtures.png(11)))),
                "UPL-003");
        assertThat(objects.objects()).containsOnlyKeys(audioKey(view));
    }

    @Test
    void deletingPublishesUploadDeletedOnceAndRemovesTheObjects() {
        TrackView view =
                service.upload(LUNA, mp3(1), "a.mp3", TrackMeta.empty(), new CoverInput(stream(Mp3Fixtures.png(100))));

        assertCode(() -> service.delete(MIRO, view.uploadId()), "UPL-004");
        service.delete(LUNA, view.uploadId());

        assertThat(events.events()).containsExactly(new UploadTrackDeleted(view.uploadId(), LUNA));
        assertThat(uploads.find(view.uploadId())).isEmpty();
        assertThat(objects.objects()).isEmpty();
        assertThat(uploads.removalQueue()).isEmpty();
        assertCode(() -> service.delete(LUNA, view.uploadId()), "UPL-004");
        assertThat(events.events()).hasSize(1);
    }

    @Test
    void anObjectThatCannotBeRemovedStaysQueued() {
        TrackView view = service.upload(LUNA, mp3(1), "a.mp3", TrackMeta.empty(), null);
        objects.failDeletes(true);

        service.delete(LUNA, view.uploadId());

        String key = "uploads/" + LUNA + "/" + view.uploadId() + ".mp3";
        assertThat(uploads.removalQueue()).containsExactly(key);
        objects.failDeletes(false);
        assertThat(service.removeQueuedObjects()).isEqualTo(1);
        assertThat(uploads.removalQueue()).isEmpty();
        assertThat(objects.objects()).isEmpty();
    }

    @Test
    void deletingAnAccountDeletesEveryUpload() {
        TrackView first = service.upload(LUNA, mp3(1), "a.mp3", TrackMeta.empty(), null);
        clock.advance(Duration.ofSeconds(1));
        TrackView second = service.upload(LUNA, mp3(1), "b.mp3", TrackMeta.empty(), null);
        service.upload(MIRO, mp3(1), "c.mp3", TrackMeta.empty(), null);

        assertThat(service.deleteAllOf(LUNA)).isEqualTo(2);

        assertThat(uploads.byOwner(LUNA)).isEmpty();
        assertThat(uploads.byOwner(MIRO)).hasSize(1);
        assertThat(events.events())
                .containsExactlyInAnyOrder(
                        new UploadTrackDeleted(first.uploadId(), LUNA),
                        new UploadTrackDeleted(second.uploadId(), LUNA));
        assertThat(objects.objects()).hasSize(1);
    }

    private String coverKey(TrackView view) {
        return uploads.find(view.uploadId()).orElseThrow().coverKey().orElseThrow();
    }

    private static String audioKey(TrackView view) {
        return "uploads/" + view.ownerId() + "/" + view.uploadId() + ".mp3";
    }

    private void seed(MemberId owner, long bytes) {
        uploads.add(UploadTrack.create(
                new TrackId("0190a000-0000-7000-8000-" + String.format("%012x", bytes)),
                owner,
                TrackTitle.of("seed"),
                new AudioFacts(1_000, null, null),
                Math.min(bytes, 20 * MIB),
                null,
                clock.instant().minusSeconds(60)));
        long rest = bytes - Math.min(bytes, 20 * MIB);
        if (rest > 0) {
            seed(owner, rest);
        }
    }

    private static InputStream mp3(int frames) {
        return stream(Mp3Fixtures.cbr(frames));
    }

    private static InputStream stream(byte[] bytes) {
        return new ByteArrayInputStream(bytes);
    }

    private static void assertCode(Executable call, String code) {
        assertThatThrownBy(call::execute)
                .isInstanceOf(AbstractException.class)
                .extracting(e -> ((AbstractException) e).errorCode().getCode())
                .isEqualTo(code);
    }

    /** An endless-looking mp3 body that counts what was read from it. */
    private static final class CountingStream extends InputStream {

        private final long size;
        long read;

        CountingStream(long size) {
            this.size = size;
        }

        @Override
        public int read() {
            if (read >= size) {
                return -1;
            }
            int b = read < 2 ? (read == 0 ? 0xFF : 0xFB) : 0;
            read++;
            return b;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) {
            if (read >= size) {
                return -1;
            }
            int n = (int) Math.min(length, size - read);
            for (int i = 0; i < n; i++) {
                buffer[offset + i] = (byte) (read + i == 0 ? 0xFF : read + i == 1 ? 0xFB : 0);
            }
            read += n;
            return n;
        }
    }
}
