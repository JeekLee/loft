package com.jeeklee.loft.library.application.service;

import com.jeeklee.loft.library.application.event.UploadTrackDeleted;
import com.jeeklee.loft.library.application.port.Mp3Probe;
import com.jeeklee.loft.library.application.port.ProbedMp3;
import com.jeeklee.loft.library.application.port.TrackFileException;
import com.jeeklee.loft.library.application.port.TrackFiles;
import com.jeeklee.loft.library.application.port.TrackObjectRemovals;
import com.jeeklee.loft.library.application.port.TrackWriteJournal;
import com.jeeklee.loft.library.application.repository.TrackRepository;
import com.jeeklee.loft.library.domain.exception.TrackErrorCode;
import com.jeeklee.loft.library.domain.model.common.MemberId;
import com.jeeklee.loft.library.domain.model.track.Cover;
import com.jeeklee.loft.library.domain.model.track.CoverFormat;
import com.jeeklee.loft.library.domain.model.track.StorageQuota;
import com.jeeklee.loft.library.domain.model.track.TrackId;
import com.jeeklee.loft.library.domain.model.track.TrackLimits;
import com.jeeklee.loft.library.domain.model.track.TrackTitle;
import com.jeeklee.loft.library.domain.model.track.UploadTrack;
import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.shared.exception.ErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A person's mp3 library (M5 P2): upload, edit, replace the cover, delete.
 *
 * <p>An upload goes through the server (ruling R8). The servlet container has already received the multipart body
 * (bounded by {@code spring.servlet.multipart}: 21 MiB per file, 24 MiB per request, else {@code COM-413}); this use
 * case copies the mp3 part to a staging file and stops one byte past 20 MiB ({@code UPL-002}); then the file is checked as an mp3 ({@code UPL-001}), its tags read and the quota
 * pre-checked, the objects stored, and finally the row inserted in a short transaction that takes the owner's lock
 * and checks the quota again ({@code UPL-003}), so concurrent uploads of one person never pass 200 MB together. A
 * store failure is {@code UPL-008} with no row; objects stored for an upload that then fails are removed again.
 *
 * <p>Every object is journaled ({@link TrackWriteJournal}, committed on its own) before it is written, and the row's
 * transaction claims those intents (TD-024). A process that dies between the write and the commit, or a failed
 * commit whose cleanup also fails, leaves intents behind; storage reconciliation hands them to the removal
 * queue after the one-hour orphan grace period. A row commits only if all its intents are still there, so the
 * sweep never removes an object a committed row names. Lock order: the owner's lock, then the intents.
 *
 * <p>Object keys are never reused (a cover key carries a fresh token). Objects of deleted uploads and replaced covers
 * are queued in the same transaction as the change and removed right after it commits (only that change's keys); a removal that fails stays queued for {@link #removeQueuedObjects()}, which
 * shared storage also runs periodically.
 *
 * <p>Writes run in their own transaction ({@code REQUIRES_NEW}): {@link #deleteAllOf} is called from an after-commit
 * listener (KNOWN_ISSUES D-1).
 */
@Service
public class TrackService {

    static final String MP3_CONTENT_TYPE = "audio/mpeg";
    private static final int BUFFER = 64 * 1024;

    private final TrackObjectRemovals removals;
    private final TrackRepository uploads;
    private final TrackFiles objects;
    private final TrackWriteJournal journal;
    private final Mp3Probe probe;
    private final TrackIdGenerator ids;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final TransactionOperations transaction;
    private final Path staging;

    @Autowired
    public TrackService(
            TrackRepository uploads,
            TrackObjectRemovals removals,
            TrackFiles objects,
            TrackWriteJournal journal,
            Mp3Probe probe,
            TrackIdGenerator ids,
            ApplicationEventPublisher events,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this(
                uploads,
                removals,
                objects,
                journal,
                probe,
                ids,
                events,
                clock,
                requiresNew(transactionManager),
                Path.of(System.getProperty("java.io.tmpdir")));
    }

    public TrackService(
            TrackRepository uploads,
            TrackObjectRemovals removals,
            TrackFiles objects,
            TrackWriteJournal journal,
            Mp3Probe probe,
            TrackIdGenerator ids,
            ApplicationEventPublisher events,
            Clock clock,
            TransactionOperations transaction,
            Path staging) {
        this.removals = removals;
        this.uploads = uploads;
        this.objects = objects;
        this.journal = journal;
        this.probe = probe;
        this.ids = ids;
        this.events = events;
        this.clock = clock;
        this.transaction = transaction;
        this.staging = staging;
    }

    /**
     * Stores a new mp3 for {@code owner}.
     *
     * @param filename the client's file name, the title of last resort (its extension dropped)
     * @param cover a cover to store; without one the ID3 picture is used when it is a jpg/png/webp of at most 2 MB
     * @throws AbstractException {@code UPL-001} not an mp3, {@code UPL-002} over 20 MB, {@code UPL-003} over the
     *     quota, {@code UPL-006} bad title, {@code UPL-007} bad cover, {@code UPL-008}
     *     the store failed
     */
    public TrackView upload(
            MemberId owner, InputStream mp3, @Nullable String filename, TrackMeta meta, @Nullable CoverInput cover) {
        TrackTitle sentTitle = meta.title() == null ? null : TrackTitle.of(meta.title());
        List<Path> staged = new ArrayList<>(2);
        try {
            Path audioFile = stage(mp3, TrackLimits.MAX_MP3_BYTES, TrackErrorCode.FILE_TOO_LARGE, staged);
            long size = Files.size(audioFile);
            if (size == 0) {
                throw ExceptionCreator.create(TrackErrorCode.NOT_MP3);
            }
            StagedCover sentCover = cover == null ? null : stageCover(cover.data(), staged);
            ProbedMp3 probed = probe.probe(audioFile);
            StagedCover finalCover = sentCover != null ? sentCover : tagCover(probed, staged);
            TrackTitle title = sentTitle != null ? sentTitle : derivedTitle(probed, filename);

            UploadTrack upload = UploadTrack.create(
                    ids.next(),
                    owner,
                    title,
                    probed.audio(),
                    size,
                    finalCover == null ? null : finalCover.cover(),
                    clock.instant());
            StorageQuota.requireRoom(uploads.usedBytes(owner), upload.storedBytes());

            List<String> journaled = upload.objectKeys();
            List<String> stored = new ArrayList<>(2);
            journal(journaled);
            try {
                put(upload.audioKey(), audioFile, MP3_CONTENT_TYPE, stored);
                if (finalCover != null) {
                    put(
                            upload.coverKey().orElseThrow(),
                            finalCover.file(),
                            finalCover.format().contentType(),
                            stored);
                }
                transaction.executeWithoutResult(status -> {
                    uploads.lockOwner(owner);
                    StorageQuota.requireRoom(uploads.usedBytes(owner), upload.storedBytes());
                    uploads.add(upload);
                    claim(journaled);
                });
            } catch (RuntimeException e) {
                discard(stored, journaled);
                throw e;
            }
            return TrackView.of(upload);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            deleteStaged(staged);
        }
    }

    /** Changes the title of the owner's upload; a missing title stays as it is. */
    public TrackView update(MemberId owner, TrackId id, TrackMeta meta) {
        TrackTitle title = meta.title() == null ? null : TrackTitle.of(meta.title());
        UploadTrack saved = transaction.execute(status -> {
            uploads.lockOwner(owner);
            UploadTrack upload = owned(owner, id);
            if (title != null) {
                upload = upload.rename(title);
            }
            uploads.update(upload);
            return upload;
        });
        return TrackView.of(Objects.requireNonNull(saved));
    }

    /**
     * Replaces (or adds) the cover of the owner's upload. The new cover counts against the quota instead of the old.
     *
     * @throws AbstractException {@code UPL-003}, {@code UPL-004}, {@code UPL-007}, {@code UPL-008}
     */
    public TrackView replaceCover(MemberId owner, TrackId id, CoverInput cover) {
        UploadTrack current = owned(owner, id);
        List<Path> staged = new ArrayList<>(1);
        try {
            StagedCover next = stageCover(cover.data(), staged);
            UploadTrack preview = current.replaceCover(next.cover());
            StorageQuota.requireRoom(uploads.usedBytes(owner), preview.storedBytes() - current.storedBytes());
            // A fresh key (Cover.token): the live cover is never overwritten, and no queued removal names this key.
            String newKey = preview.coverKey().orElseThrow();
            List<String> journaled = List.of(newKey);
            List<String> stored = new ArrayList<>(1);
            List<String> released = new ArrayList<>(1);
            UploadTrack saved;
            journal(journaled);
            try {
                put(newKey, next.file(), next.format().contentType(), stored);
                saved = transaction.execute(status -> {
                    uploads.lockOwner(owner);
                    UploadTrack fresh = owned(owner, id);
                    UploadTrack changed = fresh.replaceCover(next.cover());
                    StorageQuota.requireRoom(uploads.usedBytes(owner), changed.storedBytes() - fresh.storedBytes());
                    uploads.update(changed);
                    fresh.coverKey().ifPresent(released::add);
                    uploads.queueObjectRemoval(released);
                    claim(journaled);
                    return changed;
                });
            } catch (RuntimeException e) {
                discard(stored, journaled);
                throw e;
            }
            removeObjects(released);
            return TrackView.of(Objects.requireNonNull(saved));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            deleteStaged(staged);
        }
    }

    /**
     * Deletes the owner's upload and publishes {@link UploadTrackDeleted}; its objects are removed after commit (only
     * this upload's: older queued removals are the sweeper's).
     *
     * @throws AbstractException {@code UPL-004} no such upload of {@code owner}
     */
    public void delete(MemberId owner, TrackId id) {
        List<String> released = new ArrayList<>(2);
        transaction.executeWithoutResult(status -> {
            uploads.lockOwner(owner);
            released.addAll(remove(owned(owner, id)));
        });
        removeObjects(released);
    }

    /** Deletes every upload of {@code owner} (their account is gone); one {@link UploadTrackDeleted} each. */
    public int deleteAllOf(MemberId owner) {
        List<String> released = new ArrayList<>();
        Integer removed = transaction.execute(status -> {
            uploads.lockOwner(owner);
            List<UploadTrack> all = uploads.byOwner(owner);
            all.forEach(upload -> released.addAll(remove(upload)));
            return all.size();
        });
        removeObjects(released);
        return removed == null ? 0 : removed;
    }

    /**
     * Delegates whole-queue cleanup to storage: removes each queued object from the store,
     * except one a live upload still references, which is only dequeued. One the store refuses stays queued.
     *
     * @return how many objects were removed from the store
     */
    public int removeQueuedObjects() {
        return removals.removeQueuedObjects();
    }

    private void removeObjects(List<String> keys) {
        removals.removeObjects(keys);
    }

    /** Removes the row, queues its objects and publishes {@link UploadTrackDeleted}; returns the queued keys. */
    private List<String> remove(UploadTrack upload) {
        uploads.remove(upload.id());
        uploads.queueObjectRemoval(upload.objectKeys());
        events.publishEvent(new UploadTrackDeleted(upload.id(), upload.owner()));
        return upload.objectKeys();
    }

    private UploadTrack owned(MemberId owner, TrackId id) {
        return uploads.find(id)
                .filter(upload -> upload.ownedBy(owner))
                .orElseThrow(() -> ExceptionCreator.create(TrackErrorCode.UPLOAD_NOT_FOUND));
    }

    private void put(String key, Path file, String contentType, List<String> stored) {
        try {
            objects.put(key, file, contentType);
        } catch (TrackFileException e) {
            throw ExceptionCreator.create(TrackErrorCode.STORAGE_UNAVAILABLE, e);
        }
        stored.add(key);
    }

    /** Commits the write intents of {@code keys} before any of them is written (its own transaction). */
    private void journal(List<String> keys) {
        transaction.executeWithoutResult(status -> keys.forEach(key -> journal.record(key, clock.instant())));
    }

    /**
     * In the row's transaction: forgets the intents of {@code keys}. One already gone means the sweep took it (the
     * write outlived the one-hour orphan grace period) and its object is queued for removal: refuse the row.
     */
    private void claim(List<String> keys) {
        if (journal.claim(keys) != keys.size()) {
            throw ExceptionCreator.create(TrackErrorCode.STORAGE_UNAVAILABLE);
        }
    }

    /**
     * Best effort: removes what was stored for a failed change; what cannot be removed now is queued, and the change's
     * intents are forgotten in that same transaction. If even that fails, the intents stay and the sweep removes the
     * objects later.
     */
    private void discard(List<String> stored, List<String> journaled) {
        List<String> left = new ArrayList<>();
        for (String key : stored) {
            try {
                objects.delete(key);
            } catch (TrackFileException e) {
                left.add(key);
            }
        }
        try {
            transaction.executeWithoutResult(status -> {
                if (!left.isEmpty()) {
                    uploads.queueObjectRemoval(left);
                }
                journaled.forEach(journal::remove);
            });
        } catch (RuntimeException e) {
            // Nothing else to do now: the original failure is what the caller must see.
        }
    }

    private @Nullable StagedCover tagCover(ProbedMp3 probed, List<Path> staged) throws IOException {
        Optional<byte[]> picture = probed.picture();
        if (picture.isEmpty() || picture.get().length > TrackLimits.MAX_COVER_BYTES) {
            return null;
        }
        Optional<CoverFormat> format = CoverFormat.sniff(head(picture.get()));
        if (format.isEmpty() || picture.get().length == 0) {
            return null;
        }
        Path file = Files.createTempFile(staging, "loft-cover-", ".img");
        staged.add(file);
        Files.write(file, picture.get());
        return new StagedCover(file, new Cover(format.get(), picture.get().length, ids.nextCoverToken()));
    }

    private StagedCover stageCover(InputStream data, List<Path> staged) throws IOException {
        Path file = stage(data, TrackLimits.MAX_COVER_BYTES, TrackErrorCode.INVALID_COVER, staged);
        byte[] head;
        try (InputStream in = Files.newInputStream(file)) {
            head = in.readNBytes(CoverFormat.SNIFF_BYTES);
        }
        CoverFormat format =
                CoverFormat.sniff(head).orElseThrow(() -> ExceptionCreator.create(TrackErrorCode.INVALID_COVER));
        return new StagedCover(file, new Cover(format, Files.size(file), ids.nextCoverToken()));
    }

    /** Copies {@code in} to a new staging file, reading at most {@code limit + 1} bytes. */
    private Path stage(InputStream in, long limit, ErrorCode tooLarge, List<Path> staged) throws IOException {
        Path file = Files.createTempFile(staging, "loft-upload-", ".part");
        staged.add(file);
        try (OutputStream out = Files.newOutputStream(file)) {
            byte[] buffer = new byte[BUFFER];
            long total = 0;
            while (true) {
                int n = in.read(buffer, 0, (int) Math.min(buffer.length, limit + 1 - total));
                if (n < 0) {
                    return file;
                }
                total += n;
                if (total > limit) {
                    throw ExceptionCreator.create(tooLarge);
                }
                out.write(buffer, 0, n);
            }
        }
    }

    private static void deleteStaged(List<Path> staged) {
        for (Path file : staged) {
            try {
                Files.deleteIfExists(file);
            } catch (IOException e) {
                // A leftover staging file in the temp directory; the OS cleans it eventually.
            }
        }
    }

    private static TrackTitle derivedTitle(ProbedMp3 probed, @Nullable String filename) {
        Optional<String> title = probed.title();
        Optional<String> artist = probed.artist();
        if (title.isPresent()) {
            return TrackTitle.derived(artist.map(a -> a + " - " + title.get()).orElse(title.get()));
        }
        return TrackTitle.derived(baseName(filename));
    }

    private static String baseName(@Nullable String filename) {
        if (filename == null) {
            return "";
        }
        String name = filename.substring(Math.max(filename.lastIndexOf('/'), filename.lastIndexOf('\\')) + 1);
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private static byte[] head(byte[] bytes) {
        return Arrays.copyOf(bytes, Math.min(bytes.length, CoverFormat.SNIFF_BYTES));
    }

    private static TransactionTemplate requiresNew(PlatformTransactionManager transactionManager) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return template;
    }

    private record StagedCover(Path file, Cover cover) {
        CoverFormat format() {
            return cover.format();
        }
    }
}
