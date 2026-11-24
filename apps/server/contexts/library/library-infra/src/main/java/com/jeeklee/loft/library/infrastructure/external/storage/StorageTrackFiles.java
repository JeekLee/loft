package com.jeeklee.loft.library.infrastructure.external.storage;

import com.jeeklee.loft.library.application.port.TrackFileException;
import com.jeeklee.loft.library.application.port.TrackReadUrl;
import com.jeeklee.loft.shared.storage.ObjectStore;
import java.nio.file.Path;
import java.time.Duration;
import org.springframework.stereotype.Component;

@Component
class StorageTrackFiles implements com.jeeklee.loft.library.application.port.TrackFiles {
    private final ObjectStore objects;

    StorageTrackFiles(ObjectStore objects) {
        this.objects = objects;
    }

    @Override
    public void put(String key, Path file, String contentType) {
        try {
            objects.put(key, file, contentType);
        } catch (com.jeeklee.loft.shared.storage.ObjectStoreException e) {
            throw new TrackFileException("Object storage unavailable", e);
        }
    }

    @Override
    public byte[] read(String key) {
        try {
            return objects.read(key);
        } catch (com.jeeklee.loft.shared.storage.ObjectStoreException e) {
            throw new TrackFileException("Object storage unavailable", e);
        }
    }

    @Override
    public void delete(String key) {
        try {
            objects.delete(key);
        } catch (com.jeeklee.loft.shared.storage.ObjectStoreException e) {
            throw new TrackFileException("Object storage unavailable", e);
        }
    }

    @Override
    public TrackReadUrl readUrl(String key, Duration ttl) {
        try {
            var url = objects.readUrl(key, ttl);
            return new TrackReadUrl(url.uri(), url.expiresAt());
        } catch (com.jeeklee.loft.shared.storage.ObjectStoreException e) {
            throw new TrackFileException("Object storage unavailable", e);
        }
    }
}
