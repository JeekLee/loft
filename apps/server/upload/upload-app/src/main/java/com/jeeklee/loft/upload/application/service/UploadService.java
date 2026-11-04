package com.jeeklee.loft.upload.application.service;

import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.shared.exception.ErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.upload.application.event.UploadDeleted;
import com.jeeklee.loft.upload.application.port.Mp3Probe;
import com.jeeklee.loft.upload.application.port.ObjectStore;
import com.jeeklee.loft.upload.application.port.ObjectStoreException;
import com.jeeklee.loft.upload.application.port.ProbedMp3;
import com.jeeklee.loft.upload.application.repository.UploadRepository;
import com.jeeklee.loft.upload.domain.exception.UploadErrorCode;
import com.jeeklee.loft.upload.domain.model.Cover;
import com.jeeklee.loft.upload.domain.model.CoverFormat;
import com.jeeklee.loft.upload.domain.model.Lyrics;
import com.jeeklee.loft.upload.domain.model.MemberId;
import com.jeeklee.loft.upload.domain.model.StorageQuota;
import com.jeeklee.loft.upload.domain.model.Upload;
import com.jeeklee.loft.upload.domain.model.UploadId;
import com.jeeklee.loft.upload.domain.model.UploadLimits;
import com.jeeklee.loft.upload.domain.model.UploadTitle;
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
 * <p>An upload goes through the server (ruling R8). The body is copied to a staging file and reading stops one byte
 * past 20 MB ({@code UPL-002}); then the file is checked as an mp3 ({@code UPL-001}), its tags read and the quota
 * pre-checked, the objects stored, and finally the row inserted in a short transaction that takes the owner's lock
 * and checks the quota again ({@code UPL-003}), so concurrent uploads of one person never pass 200 MB together. A
 * store failure is {@code UPL-008} with no row; objects stored for an upload that then fails are removed again.
 *
 * <p>Objects of deleted uploads (and replaced covers whose key changed) are queued in the same transaction as the
 * change and removed after it commits; a removal that fails stays queued for {@link #removeQueuedObjects()}, which
 * upload-infra also runs periodically.
 *
 * <p>Writes run in their own transaction ({@code REQUIRES_NEW}): {@link #deleteAllOf} is called from an after-commit
 * listener (KNOWN_ISSUES D-1).
 */
@Service
public class UploadService {

    static final String MP3_CONTENT_TYPE = "audio/mpeg";
    private static final int BUFFER = 64 * 1024;
    private static final int REMOVAL_BATCH = 100;

    private final UploadRepository uploads;
    private final ObjectStore objects;
    private final Mp3Probe probe;
    private final UploadIdGenerator ids;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final TransactionOperations transaction;
    private final Path staging;

    @Autowired
    public UploadService(
            UploadRepository uploads,
            ObjectStore objects,
            Mp3Probe probe,
            UploadIdGenerator ids,
            ApplicationEventPublisher events,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this(
                uploads,
                objects,
                probe,
                ids,
                events,
                clock,
                requiresNew(transactionManager),
                Path.of(System.getProperty("java.io.tmpdir")));
    }

    public UploadService(
            UploadRepository uploads,
            ObjectStore objects,
            Mp3Probe probe,
            UploadIdGenerator ids,
            ApplicationEventPublisher events,
            Clock clock,
            TransactionOperations transaction,
            Path staging) {
        this.uploads = uploads;
        this.objects = objects;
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
     *     quota, {@code UPL-005} bad lyrics, {@code UPL-006} bad title, {@code UPL-007} bad cover, {@code UPL-008}
     *     the store failed
     */
    public UploadView upload(
            MemberId owner, InputStream mp3, @Nullable String filename, UploadMeta meta, @Nullable CoverInput cover) {
        UploadTitle sentTitle = meta.title() == null ? null : UploadTitle.of(meta.title());
        Lyrics lyrics = Lyrics.of(meta.lyrics(), meta.lyricsKind());
        List<Path> staged = new ArrayList<>(2);
        try {
            Path audioFile = stage(mp3, UploadLimits.MAX_MP3_BYTES, UploadErrorCode.FILE_TOO_LARGE, staged);
            long size = Files.size(audioFile);
            if (size == 0) {
                throw ExceptionCreator.create(UploadErrorCode.NOT_MP3);
            }
            StagedCover sentCover = cover == null ? null : stageCover(cover.data(), staged);
            ProbedMp3 probed = probe.probe(audioFile);
            StagedCover finalCover = sentCover != null ? sentCover : tagCover(probed, staged);
            UploadTitle title = sentTitle != null ? sentTitle : derivedTitle(probed, filename);

            Upload upload = Upload.create(
                    ids.next(),
                    owner,
                    title,
                    probed.audio(),
                    size,
                    lyrics,
                    finalCover == null ? null : finalCover.cover(),
                    clock.instant());
            StorageQuota.requireRoom(uploads.usedBytes(owner), upload.storedBytes());

            List<String> stored = new ArrayList<>(2);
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
                });
            } catch (RuntimeException e) {
                discard(stored);
                throw e;
            }
            return UploadView.of(upload);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            deleteStaged(staged);
        }
    }

    /**
     * Changes the title and/or lyrics of the owner's upload. A missing field stays as it is; a kind without text
     * re-checks the current text under that kind ({@code NONE} clears the lyrics).
     *
     * @throws AbstractException {@code UPL-004} no such upload of {@code owner}, {@code UPL-005}, {@code UPL-006}
     */
    public UploadView update(MemberId owner, UploadId id, UploadMeta meta) {
        UploadTitle title = meta.title() == null ? null : UploadTitle.of(meta.title());
        Upload saved = transaction.execute(status -> {
            uploads.lockOwner(owner);
            Upload upload = owned(owner, id);
            if (title != null) {
                upload = upload.rename(title);
            }
            if (meta.lyrics() != null || meta.lyricsKind() != null) {
                String text =
                        meta.lyrics() != null ? meta.lyrics() : upload.lyrics().text();
                upload = upload.changeLyrics(Lyrics.of(text, meta.lyricsKind()));
            }
            uploads.update(upload);
            return upload;
        });
        return UploadView.of(Objects.requireNonNull(saved));
    }

    /**
     * Replaces (or adds) the cover of the owner's upload. The new cover counts against the quota instead of the old.
     *
     * @throws AbstractException {@code UPL-003}, {@code UPL-004}, {@code UPL-007}, {@code UPL-008}
     */
    public UploadView replaceCover(MemberId owner, UploadId id, CoverInput cover) {
        Upload current = owned(owner, id);
        List<Path> staged = new ArrayList<>(1);
        try {
            StagedCover next = stageCover(cover.data(), staged);
            Upload preview = current.replaceCover(next.cover());
            StorageQuota.requireRoom(uploads.usedBytes(owner), preview.storedBytes() - current.storedBytes());
            String newKey = preview.coverKey().orElseThrow();
            List<String> stored = new ArrayList<>(1);
            Upload saved;
            try {
                put(newKey, next.file(), next.format().contentType(), stored);
                saved = transaction.execute(status -> {
                    uploads.lockOwner(owner);
                    Upload fresh = owned(owner, id);
                    Upload changed = fresh.replaceCover(next.cover());
                    StorageQuota.requireRoom(uploads.usedBytes(owner), changed.storedBytes() - fresh.storedBytes());
                    uploads.update(changed);
                    fresh.coverKey()
                            .filter(oldKey -> !oldKey.equals(newKey))
                            .ifPresent(oldKey -> uploads.queueObjectRemoval(List.of(oldKey)));
                    return changed;
                });
            } catch (RuntimeException e) {
                // The live cover may share the key (same format): then it is already overwritten and must stay. If
                // the upload is gone meanwhile (deleted concurrently), nothing points at the object any more.
                boolean liveKey = current.coverKey().filter(newKey::equals).isPresent()
                        && uploads.find(id).isPresent();
                if (!liveKey) {
                    discard(stored);
                }
                throw e;
            }
            removeQueuedObjects();
            return UploadView.of(Objects.requireNonNull(saved));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            deleteStaged(staged);
        }
    }

    /**
     * Deletes the owner's upload and publishes {@link UploadDeleted}; its objects are removed after commit.
     *
     * @throws AbstractException {@code UPL-004} no such upload of {@code owner}
     */
    public void delete(MemberId owner, UploadId id) {
        transaction.executeWithoutResult(status -> {
            uploads.lockOwner(owner);
            remove(owned(owner, id));
        });
        removeQueuedObjects();
    }

    /** Deletes every upload of {@code owner} (their account is gone); one {@link UploadDeleted} each. */
    public int deleteAllOf(MemberId owner) {
        Integer removed = transaction.execute(status -> {
            uploads.lockOwner(owner);
            List<Upload> all = uploads.byOwner(owner);
            all.forEach(this::remove);
            return all.size();
        });
        removeQueuedObjects();
        return removed == null ? 0 : removed;
    }

    /**
     * Removes queued objects from the store; one that fails stays queued for the next run.
     *
     * @return how many objects were removed
     */
    public int removeQueuedObjects() {
        int removed = 0;
        while (true) {
            List<String> keys = transaction.execute(status -> uploads.queuedObjectRemovals(REMOVAL_BATCH));
            if (keys == null || keys.isEmpty()) {
                return removed;
            }
            int batch = 0;
            for (String key : keys) {
                try {
                    objects.delete(key);
                } catch (ObjectStoreException e) {
                    continue;
                }
                transaction.executeWithoutResult(status -> uploads.dequeueObjectRemoval(key));
                batch++;
            }
            removed += batch;
            if (batch < keys.size()) {
                return removed; // the store is failing; keep the rest for the next run
            }
        }
    }

    private void remove(Upload upload) {
        uploads.remove(upload.id());
        uploads.queueObjectRemoval(upload.objectKeys());
        events.publishEvent(new UploadDeleted(upload.id(), upload.owner()));
    }

    private Upload owned(MemberId owner, UploadId id) {
        return uploads.find(id)
                .filter(upload -> upload.ownedBy(owner))
                .orElseThrow(() -> ExceptionCreator.create(UploadErrorCode.UPLOAD_NOT_FOUND));
    }

    private void put(String key, Path file, String contentType, List<String> stored) {
        try {
            objects.put(key, file, contentType);
        } catch (ObjectStoreException e) {
            throw ExceptionCreator.create(UploadErrorCode.STORAGE_UNAVAILABLE, e);
        }
        stored.add(key);
    }

    /** Best effort: removes what was stored for a failed change; what cannot be removed now is queued. */
    private void discard(List<String> stored) {
        List<String> left = new ArrayList<>();
        for (String key : stored) {
            try {
                objects.delete(key);
            } catch (ObjectStoreException e) {
                left.add(key);
            }
        }
        if (!left.isEmpty()) {
            try {
                transaction.executeWithoutResult(status -> uploads.queueObjectRemoval(left));
            } catch (RuntimeException e) {
                // Nothing else to do: the original failure is what the caller must see.
            }
        }
    }

    private @Nullable StagedCover tagCover(ProbedMp3 probed, List<Path> staged) throws IOException {
        Optional<byte[]> picture = probed.picture();
        if (picture.isEmpty() || picture.get().length > UploadLimits.MAX_COVER_BYTES) {
            return null;
        }
        Optional<CoverFormat> format = CoverFormat.sniff(head(picture.get()));
        if (format.isEmpty() || picture.get().length == 0) {
            return null;
        }
        Path file = Files.createTempFile(staging, "loft-cover-", ".img");
        staged.add(file);
        Files.write(file, picture.get());
        return new StagedCover(file, new Cover(format.get(), picture.get().length));
    }

    private StagedCover stageCover(InputStream data, List<Path> staged) throws IOException {
        Path file = stage(data, UploadLimits.MAX_COVER_BYTES, UploadErrorCode.INVALID_COVER, staged);
        byte[] head;
        try (InputStream in = Files.newInputStream(file)) {
            head = in.readNBytes(CoverFormat.SNIFF_BYTES);
        }
        CoverFormat format =
                CoverFormat.sniff(head).orElseThrow(() -> ExceptionCreator.create(UploadErrorCode.INVALID_COVER));
        return new StagedCover(file, new Cover(format, Files.size(file)));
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

    private static UploadTitle derivedTitle(ProbedMp3 probed, @Nullable String filename) {
        Optional<String> title = probed.title();
        Optional<String> artist = probed.artist();
        if (title.isPresent()) {
            return UploadTitle.derived(artist.map(a -> a + " - " + title.get()).orElse(title.get()));
        }
        return UploadTitle.derived(baseName(filename));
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
