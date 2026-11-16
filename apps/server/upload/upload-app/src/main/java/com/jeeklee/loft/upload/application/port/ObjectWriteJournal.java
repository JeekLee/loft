package com.jeeklee.loft.upload.application.port;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

/**
 * Durable write-ahead intents for every object the upload BC stores (mp3s, covers, door photos) whose referencing
 * transaction may fail or never commit (TD-024). An intent is committed before the object is written and removed in
 * the transaction that commits the row naming the object; one left behind past a grace period is an orphan that
 * {@link com.jeeklee.loft.upload.application.service.ImageObjects#reconcile()} hands to the removal queue. Stored in
 * {@code loft.image_write_intents} (the table keeps the name it got for door photos).
 */
public interface ObjectWriteJournal {
    void record(String key, Instant startedAt);

    void lock(String key);

    void remove(String key);

    /**
     * Removes the intents of {@code keys} in the caller's transaction, waiting for a reconciliation that holds one.
     *
     * @return how many of them were still there; fewer than {@code keys} means reconciliation already took one
     */
    int claim(Collection<String> keys);

    List<String> abandonedBefore(Instant cutoff, int limit);
}
