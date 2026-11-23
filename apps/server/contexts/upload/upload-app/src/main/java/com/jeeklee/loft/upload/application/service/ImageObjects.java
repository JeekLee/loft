package com.jeeklee.loft.upload.application.service;

import com.jeeklee.loft.upload.application.port.ObjectStore;
import com.jeeklee.loft.upload.application.port.ObjectStoreException;
import com.jeeklee.loft.upload.application.port.ObjectWriteJournal;
import com.jeeklee.loft.upload.application.repository.UploadRepository;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Small sanitized images, with durable write-ahead recovery and atomic removal intents. */
@Service
public class ImageObjects {
    public static final Duration ORPHAN_GRACE = Duration.ofHours(1);
    private final ObjectStore objects;
    private final UploadRepository uploads;
    private final ObjectWriteJournal journal;
    private final Clock clock;
    private final TransactionTemplate independent;

    public ImageObjects(
            ObjectStore objects,
            UploadRepository uploads,
            ObjectWriteJournal journal,
            Clock clock,
            PlatformTransactionManager transactions) {
        this.objects = objects;
        this.uploads = uploads;
        this.journal = journal;
        this.clock = clock;
        independent = new TransactionTemplate(transactions);
        independent.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void put(String key, byte[] bytes, String contentType) {
        if (bytes.length > ObjectStore.MAX_IMAGE_BYTES) throw new IllegalArgumentException("Small images only");
        // This commits before any external write. A process crash or failed rollback enqueue leaves a durable intent.
        independent.executeWithoutResult(status -> journal.record(key, clock.instant()));
        // Hold this row through the caller's transaction so reconciliation skips even an unusually long put.
        journal.lock(key);
        try {
            Path file = Files.createTempFile("loft-image-", ".png");
            try {
                Files.write(file, bytes);
                objects.put(key, file, contentType);
            } finally {
                Files.deleteIfExists(file);
            }
        } catch (IOException e) {
            throw new ObjectStoreException("Could not store image", e);
        }
    }
    /** Atomically forget recovery only when the caller commits its new object reference. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void confirm(String key) {
        journal.remove(key);
    }

    public byte[] read(String key) {
        return objects.read(key);
    }
    /** The old reference and its removal intent change in the very same caller transaction. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void delete(String key) {
        uploads.queueObjectRemoval(List.of(key));
    }
    /** Best effort immediate rollback cleanup; journal reconciliation remains durable if this enqueue fails. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void discard(String key) {
        uploads.queueObjectRemoval(List.of(key));
        journal.remove(key);
    }
    /** Moves abandoned writes to the ordinary removal queue, without listing storage or crossing back into studio. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int reconcile() {
        List<String> abandoned = journal.abandonedBefore(clock.instant().minus(ORPHAN_GRACE), 100);
        uploads.queueObjectRemoval(abandoned);
        abandoned.forEach(journal::remove);
        return abandoned.size();
    }
}
