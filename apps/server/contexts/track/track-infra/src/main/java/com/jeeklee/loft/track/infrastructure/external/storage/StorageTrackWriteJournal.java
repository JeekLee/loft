package com.jeeklee.loft.track.infrastructure.external.storage;

import com.jeeklee.loft.shared.setting.storage.ObjectWriteJournal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class StorageTrackWriteJournal implements com.jeeklee.loft.track.application.port.TrackWriteJournal {
    private final ObjectWriteJournal objectWriteJournal;

    public void record(String key, Instant startedAt) {
        objectWriteJournal.record(key, startedAt);
    }

    public void lock(String key) {
        objectWriteJournal.lock(key);
    }

    public void remove(String key) {
        objectWriteJournal.remove(key);
    }

    public int claim(Collection<String> keys) {
        return objectWriteJournal.claim(keys);
    }

    public List<String> abandonedBefore(Instant cutoff, int limit) {
        return objectWriteJournal.abandonedBefore(cutoff, limit);
    }
}
