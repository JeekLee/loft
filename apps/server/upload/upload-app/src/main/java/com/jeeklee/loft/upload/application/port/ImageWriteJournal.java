package com.jeeklee.loft.upload.application.port;

import java.time.Instant;
import java.util.List;

/** Durable write-ahead intents for images whose referencing transaction may fail or disappear. */
public interface ImageWriteJournal {
    void record(String key, Instant startedAt);

    void lock(String key);

    void remove(String key);

    List<String> abandonedBefore(Instant cutoff, int limit);
}
