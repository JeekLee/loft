package com.jeeklee.loft.library.application.repository;

import com.jeeklee.loft.library.domain.model.common.MemberId;
import com.jeeklee.loft.library.domain.model.track.Track;
import com.jeeklee.loft.library.domain.model.track.TrackId;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Persistence of {@link Track}s, with the per-owner lock that keeps the quota exact and the queue of objects waiting
 * to be removed from the object store (a removal happens after the commit that made it safe, retried until it works).
 */
public interface TrackRepository {

    /**
     * Serializes writes of one owner until the current transaction ends: what {@link #usedBytes} reads afterwards is
     * the committed total, so two concurrent uploads cannot both fit into the last free megabytes.
     */
    void lockOwner(MemberId owner);

    /** Bytes {@code owner} stores: every mp3 and cover. */
    long usedBytes(MemberId owner);

    void add(Track upload);

    Optional<Track> find(TrackId id);

    /** Newest first. */
    List<Track> byOwner(MemberId owner);

    /** Saves the changed title or cover of a stored upload. */
    void update(Track upload);

    void remove(TrackId id);

    /** Adds keys to the removal queue (already queued keys stay queued once). */
    void queueObjectRemoval(Collection<String> keys);

    /** Up to {@code limit} queued keys, oldest first. */
    List<String> queuedObjectRemovals(int limit);

    /** Takes {@code key} off the removal queue (its object is gone). */
    void dequeueObjectRemoval(String key);
}
