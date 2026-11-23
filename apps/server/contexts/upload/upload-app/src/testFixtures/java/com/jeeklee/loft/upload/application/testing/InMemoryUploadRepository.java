package com.jeeklee.loft.upload.application.testing;

import com.jeeklee.loft.upload.application.repository.UploadRepository;
import com.jeeklee.loft.upload.domain.model.common.MemberId;
import com.jeeklee.loft.upload.domain.model.upload.Upload;
import com.jeeklee.loft.upload.domain.model.upload.UploadId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** {@link UploadRepository} in memory (no transactions: the lock only records that it was taken). */
public final class InMemoryUploadRepository implements UploadRepository {

    private final Map<UploadId, Upload> uploads = new LinkedHashMap<>();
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
                .mapToLong(Upload::storedBytes)
                .sum();
    }

    @Override
    public void add(Upload upload) {
        if (uploads.putIfAbsent(upload.id(), upload) != null) {
            throw new IllegalStateException("duplicate " + upload.id());
        }
    }

    @Override
    public Optional<Upload> find(UploadId id) {
        finds++;
        return Optional.ofNullable(uploads.get(id));
    }

    @Override
    public List<Upload> byOwner(MemberId owner) {
        return uploads.values().stream()
                .filter(u -> u.ownedBy(owner))
                .sorted(Comparator.comparing(Upload::createdAt).reversed())
                .toList();
    }

    @Override
    public void update(Upload upload) {
        if (uploads.replace(upload.id(), upload) == null) {
            throw new IllegalStateException("missing " + upload.id());
        }
    }

    @Override
    public void remove(UploadId id) {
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
