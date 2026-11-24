package com.jeeklee.loft.library.infrastructure.external.storage;

import com.jeeklee.loft.shared.storage.ObjectRemovals;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
class StorageTrackRemovals implements com.jeeklee.loft.library.application.port.TrackObjectRemovals {
    private final ObjectRemovals removals;

    StorageTrackRemovals(ObjectRemovals removals) {
        this.removals = removals;
    }

    public void removeObjects(List<String> keys) {
        removals.removeObjects(keys);
    }

    public int removeQueuedObjects() {
        return removals.removeQueuedObjects();
    }
}
