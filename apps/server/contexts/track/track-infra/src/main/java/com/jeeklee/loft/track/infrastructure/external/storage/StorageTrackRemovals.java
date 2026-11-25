package com.jeeklee.loft.track.infrastructure.external.storage;

import com.jeeklee.loft.shared.setting.storage.ObjectRemovals;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class StorageTrackRemovals implements com.jeeklee.loft.track.application.port.TrackObjectRemovals {
    private final ObjectRemovals objectRemovals;

    public void removeObjects(List<String> keys) {
        objectRemovals.removeObjects(keys);
    }

    public int removeQueuedObjects() {
        return objectRemovals.removeQueuedObjects();
    }
}
