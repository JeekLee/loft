package com.jeeklee.loft.upload.application.testing;

import com.jeeklee.loft.upload.application.port.ObjectWriteJournal;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** {@link ObjectWriteJournal} in a map (no transactions: what is written stays, like a committed intent). */
public final class InMemoryObjectWriteJournal implements ObjectWriteJournal {

    private final Map<String, Instant> intents = new LinkedHashMap<>();
    /** Runs at the start of every {@link #claim} (a reconciliation racing the committing transaction). */
    public Runnable beforeClaim = () -> {};

    @Override
    public void record(String key, Instant startedAt) {
        if (intents.putIfAbsent(key, startedAt) != null) {
            throw new IllegalStateException("duplicate intent " + key);
        }
    }

    @Override
    public void lock(String key) {
        if (!intents.containsKey(key)) {
            throw new IllegalStateException("no intent " + key);
        }
    }

    @Override
    public void remove(String key) {
        intents.remove(key);
    }

    @Override
    public int claim(Collection<String> keys) {
        beforeClaim.run();
        int claimed = 0;
        for (String key : keys) {
            if (intents.remove(key) != null) {
                claimed++;
            }
        }
        return claimed;
    }

    @Override
    public List<String> abandonedBefore(Instant cutoff, int limit) {
        return intents.entrySet().stream()
                .filter(e -> e.getValue().isBefore(cutoff))
                .sorted(Map.Entry.<String, Instant>comparingByValue().thenComparing(Map.Entry.comparingByKey()))
                .limit(limit)
                .map(Map.Entry::getKey)
                .toList();
    }

    /** The open intents: key → when its write started. */
    public Map<String, Instant> intents() {
        return Map.copyOf(intents);
    }
}
