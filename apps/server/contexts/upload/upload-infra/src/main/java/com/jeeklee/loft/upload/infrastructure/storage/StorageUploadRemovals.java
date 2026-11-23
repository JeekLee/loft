package com.jeeklee.loft.upload.infrastructure.storage;

import com.jeeklee.loft.shared.storage.ObjectRemovals;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
class StorageUploadRemovals implements com.jeeklee.loft.upload.application.port.ObjectRemovals {
    private final ObjectRemovals removals;

    StorageUploadRemovals(ObjectRemovals removals) {
        this.removals = removals;
    }

    public void removeObjects(List<String> keys) {
        removals.removeObjects(keys);
    }

    public int removeQueuedObjects() {
        return removals.removeQueuedObjects();
    }
}
