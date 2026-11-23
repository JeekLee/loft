package com.jeeklee.loft.upload.infrastructure.storage;

import com.jeeklee.loft.shared.storage.ObjectWriteJournal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
class StorageUploadWriteJournal implements com.jeeklee.loft.upload.application.port.ObjectWriteJournal {
    private final ObjectWriteJournal journal;

    StorageUploadWriteJournal(ObjectWriteJournal journal) {
        this.journal = journal;
    }

    public void record(String key, Instant startedAt) {
        journal.record(key, startedAt);
    }

    public void lock(String key) {
        journal.lock(key);
    }

    public void remove(String key) {
        journal.remove(key);
    }

    public int claim(Collection<String> keys) {
        return journal.claim(keys);
    }

    public List<String> abandonedBefore(Instant cutoff, int limit) {
        return journal.abandonedBefore(cutoff, limit);
    }
}
