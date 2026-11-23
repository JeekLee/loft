package com.jeeklee.loft.upload.application.port;

import java.util.List;

/** Best effort removal of released upload files; failures remain durably queued for retry. */
public interface ObjectRemovals {
    void removeObjects(List<String> keys);

    int removeQueuedObjects();
}
