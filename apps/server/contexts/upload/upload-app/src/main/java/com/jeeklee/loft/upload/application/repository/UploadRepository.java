package com.jeeklee.loft.upload.application.repository;

import com.jeeklee.loft.upload.domain.model.common.MemberId;
import com.jeeklee.loft.upload.domain.model.upload.Upload;
import com.jeeklee.loft.upload.domain.model.upload.UploadId;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Persistence of {@link Upload}s, with the per-owner lock that keeps the quota exact and the queue of objects waiting
 * to be removed from the object store (a removal happens after the commit that made it safe, retried until it works).
 */
public interface UploadRepository {

    /**
     * Serializes writes of one owner until the current transaction ends: what {@link #usedBytes} reads afterwards is
     * the committed total, so two concurrent uploads cannot both fit into the last free megabytes.
     */
    void lockOwner(MemberId owner);

    /** Bytes {@code owner} stores: every mp3 and cover. */
    long usedBytes(MemberId owner);

    void add(Upload upload);

    Optional<Upload> find(UploadId id);

    /** Newest first. */
    List<Upload> byOwner(MemberId owner);

    /** Saves the changed title or cover of a stored upload. */
    void update(Upload upload);

    void remove(UploadId id);

    /** Adds keys to the removal queue (already queued keys stay queued once). */
    void queueObjectRemoval(Collection<String> keys);

    /** Up to {@code limit} queued keys, oldest first. */
    List<String> queuedObjectRemovals(int limit);

    /** Takes {@code key} off the removal queue (its object is gone). */
    void dequeueObjectRemoval(String key);
}
