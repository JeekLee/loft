package com.jeeklee.loft.library.application.port;

import java.util.List;

/** Best effort removal of released upload files; failures remain durably queued for retry. */
public interface TrackObjectRemovals {
    void removeObjects(List<String> keys);

    int removeQueuedObjects();
}
