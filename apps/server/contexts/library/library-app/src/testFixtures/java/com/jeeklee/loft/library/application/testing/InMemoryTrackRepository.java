package com.jeeklee.loft.library.application.testing;

import com.jeeklee.loft.library.application.repository.TrackRepository;
import com.jeeklee.loft.library.domain.model.common.MemberId;
import com.jeeklee.loft.library.domain.model.track.TrackId;
import com.jeeklee.loft.library.domain.model.track.UploadTrack;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** {@link TrackRepository} in memory (no transactions: the lock only records that it was taken). */
public final class InMemoryTrackRepository implements TrackRepository {

    private final Map<TrackId, UploadTrack> uploads = new LinkedHashMap<>();
    private final Set<String> removalQueue = new LinkedHashSet<>();
    private final List<MemberId> locks = new ArrayList<>();
    private int finds;
    private boolean failQueueing;

    /** From now on {@link #queueObjectRemoval} throws (the database refuses the write) until set back. */
    public void failQueueing(boolean fail) {
        failQueueing = fail;
    }

    @Override
    public void lockOwner(MemberId owner) {
        locks.add(owner);
    }

    @Override
    public long usedBytes(MemberId owner) {
        return uploads.values().stream()
                .filter(u -> u.ownedBy(owner))
                .mapToLong(UploadTrack::storedBytes)
                .sum();
    }

    @Override
    public void add(UploadTrack upload) {
        if (uploads.putIfAbsent(upload.id(), upload) != null) {
            throw new IllegalStateException("duplicate " + upload.id());
        }
    }

    @Override
    public Optional<UploadTrack> find(TrackId id) {
        finds++;
        return Optional.ofNullable(uploads.get(id));
    }

    @Override
    public List<UploadTrack> byOwner(MemberId owner) {
        return uploads.values().stream()
                .filter(u -> u.ownedBy(owner))
                .sorted(Comparator.comparing(UploadTrack::createdAt).reversed())
                .toList();
    }

    @Override
    public void update(UploadTrack upload) {
        if (uploads.replace(upload.id(), upload) == null) {
            throw new IllegalStateException("missing " + upload.id());
        }
    }

    @Override
    public void remove(TrackId id) {
        uploads.remove(id);
    }

    @Override
    public void queueObjectRemoval(Collection<String> keys) {
        if (failQueueing) {
            throw new IllegalStateException("removal queue unavailable (test)");
        }
        removalQueue.addAll(keys);
    }

    @Override
    public List<String> queuedObjectRemovals(int limit) {
        return removalQueue.stream().limit(limit).toList();
    }

    @Override
    public void dequeueObjectRemoval(String key) {
        removalQueue.remove(key);
    }

    /** How many times {@link #find} ran. */
    public int finds() {
        return finds;
    }

    public List<MemberId> locks() {
        return List.copyOf(locks);
    }

    public Set<String> removalQueue() {
        return Set.copyOf(removalQueue);
    }
}
