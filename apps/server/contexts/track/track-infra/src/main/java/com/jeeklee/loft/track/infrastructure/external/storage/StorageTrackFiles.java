package com.jeeklee.loft.track.infrastructure.external.storage;

import com.jeeklee.loft.shared.setting.storage.ObjectStore;
import com.jeeklee.loft.track.application.dto.TrackReadUrl;
import com.jeeklee.loft.track.application.exception.TrackFileException;
import java.nio.file.Path;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class StorageTrackFiles implements com.jeeklee.loft.track.application.port.TrackFiles {
    private final ObjectStore objectStore;

    @Override
    public void put(String key, Path file, String contentType) {
        try {
            objectStore.put(key, file, contentType);
        } catch (com.jeeklee.loft.shared.setting.storage.ObjectStoreException e) {
            throw new TrackFileException("Object storage unavailable", e);
        }
    }

    @Override
    public byte[] read(String key) {
        try {
            return objectStore.read(key);
        } catch (com.jeeklee.loft.shared.setting.storage.ObjectStoreException e) {
            throw new TrackFileException("Object storage unavailable", e);
        }
    }

    @Override
    public void delete(String key) {
        try {
            objectStore.delete(key);
        } catch (com.jeeklee.loft.shared.setting.storage.ObjectStoreException e) {
            throw new TrackFileException("Object storage unavailable", e);
        }
    }

    @Override
    public TrackReadUrl readUrl(String key, Duration ttl) {
        try {
            var url = objectStore.readUrl(key, ttl);
            return new TrackReadUrl(url.uri(), url.expiresAt());
        } catch (com.jeeklee.loft.shared.setting.storage.ObjectStoreException e) {
            throw new TrackFileException("Object storage unavailable", e);
        }
    }
}
