package com.jeeklee.loft.upload.application.testing;

import com.jeeklee.loft.upload.application.port.ObjectRemovals;
import com.jeeklee.loft.upload.application.port.ObjectStore;
import com.jeeklee.loft.upload.application.port.ObjectStoreException;
import com.jeeklee.loft.upload.application.repository.UploadRepository;
import com.jeeklee.loft.upload.domain.model.upload.Upload;
import java.util.List;

/** In-memory removal port for application tests; shared storage is tested in its own module. */
public class InMemoryObjectRemovals implements ObjectRemovals {
    private final UploadRepository uploads;
    private final ObjectStore objects;

    public InMemoryObjectRemovals(UploadRepository uploads, ObjectStore objects) {
        this.uploads = uploads;
        this.objects = objects;
    }

    public void removeObjects(List<String> keys) {
        remove(keys);
    }

    public int removeQueuedObjects() {
        int removed = 0;
        while (true) {
            List<String> keys = uploads.queuedObjectRemovals(100);
            if (keys == null || keys.isEmpty()) {
                return removed;
            }
            Removal batch = remove(keys);
            removed += batch.removed();
            if (batch.failed() > 0) {
                return removed; // the store is failing; keep the rest for the next run
            }
        }
    }

    /** Removes the queued {@code keys} now, best effort (what fails stays queued). */
    private Removal remove(List<String> keys) {
        int removed = 0;
        int failed = 0;
        for (String key : keys) {
            if (!inUse(key)) {
                try {
                    objects.delete(key);
                    removed++;
                } catch (ObjectStoreException e) {
                    failed++;
                    continue;
                }
            }
            try {
                uploads.dequeueObjectRemoval(key);
            } catch (RuntimeException e) {
                failed++; // still queued: the next run removes it again (deleting a missing key succeeds)
            }
        }
        return new Removal(removed, failed);
    }

    private boolean inUse(String key) {
        return Upload.uploadOf(key)
                .flatMap(uploads::find)
                .map(upload -> upload.objectKeys().contains(key))
                .orElse(false);
    }

    private record Removal(int removed, int failed) {}
}
