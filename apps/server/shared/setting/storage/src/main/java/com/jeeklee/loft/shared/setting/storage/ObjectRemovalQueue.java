package com.jeeklee.loft.shared.setting.storage;

import java.util.Collection;
import java.util.List;

/** Durable removal intents, written in the transaction that releases an object reference. */
public interface ObjectRemovalQueue {
    void queue(Collection<String> keys);

    List<String> queued(int limit);

    void dequeue(String key);
}
