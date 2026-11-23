package com.jeeklee.loft.upload.application.port;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

/** Upload write intents: recorded before put and claimed in the row transaction. */
public interface ObjectWriteJournal {
    void record(String key, Instant startedAt);

    void lock(String key);

    void remove(String key);

    /**
     * Removes the intents of {@code keys} in the caller's transaction, waiting for a reconciliation that holds one.
     *
     * @return how many of them were still there; fewer than {@code keys} means reconciliation already took one
     */
    int claim(Collection<String> keys);

    List<String> abandonedBefore(Instant cutoff, int limit);
}
