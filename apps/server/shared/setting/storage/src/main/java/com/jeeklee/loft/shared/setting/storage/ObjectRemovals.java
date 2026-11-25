package com.jeeklee.loft.shared.setting.storage;

import com.jeeklee.loft.shared.setting.storage.config.StorageBeanDependencies;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Best effort deletion after commit, with retry of queued failures and protection for live references. */
@Service
@org.springframework.context.annotation.Import(StorageBeanDependencies.class)
@RequiredArgsConstructor
public class ObjectRemovals {
    private static final int REMOVAL_BATCH = 100;
    private final ObjectRemovalQueue objectRemovalQueue;
    private final ObjectStore objectStore;
    private final List<StoredObjectReferences> storedObjectReferencesList;
    private final StorageBeanDependencies.StorageTransactions storageTransactions;

    public int removeQueuedObjects() {
        int removed = 0;
        while (true) {
            List<String> keys =
                    storageTransactions.independent().execute(status -> objectRemovalQueue.queued(REMOVAL_BATCH));
            if (keys == null || keys.isEmpty()) {
                return removed;
            }
            Removal batch = removeObjects(keys);
            removed += batch.removed();
            if (batch.failed() > 0) {
                return removed; // the store is failing; keep the rest for the next run
            }
        }
    }

    /** Removes the queued {@code keys} now, best effort (what fails stays queued). */
    public Removal removeObjects(List<String> keys) {
        int removed = 0;
        int failed = 0;
        for (String key : keys) {
            if (!inUse(key)) {
                try {
                    objectStore.delete(key);
                    removed++;
                } catch (ObjectStoreException e) {
                    failed++;
                    continue;
                }
            }
            try {
                storageTransactions.independent().executeWithoutResult(status -> objectRemovalQueue.dequeue(key));
            } catch (RuntimeException e) {
                failed++; // still queued: the next run removes it again (deleting a missing key succeeds)
            }
        }
        return new Removal(removed, failed);
    }

    private boolean inUse(String key) {
        return storedObjectReferencesList.stream().anyMatch(reference -> reference.inUse(key));
    }

    public record Removal(int removed, int failed) {}
}
