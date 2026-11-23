package com.jeeklee.loft.upload.infrastructure.storage;

import com.jeeklee.loft.shared.storage.ObjectStore;
import com.jeeklee.loft.upload.application.port.ObjectStoreException;
import com.jeeklee.loft.upload.application.port.ReadUrl;
import java.nio.file.Path;
import java.time.Duration;
import org.springframework.stereotype.Component;

@Component
class StorageUploadObjects implements com.jeeklee.loft.upload.application.port.ObjectStore {
    private final ObjectStore objects;

    StorageUploadObjects(ObjectStore objects) {
        this.objects = objects;
    }

    @Override
    public void put(String key, Path file, String contentType) {
        try {
            objects.put(key, file, contentType);
        } catch (com.jeeklee.loft.shared.storage.ObjectStoreException e) {
            throw new ObjectStoreException("Object storage unavailable", e);
        }
    }

    @Override
    public byte[] read(String key) {
        try {
            return objects.read(key);
        } catch (com.jeeklee.loft.shared.storage.ObjectStoreException e) {
            throw new ObjectStoreException("Object storage unavailable", e);
        }
    }

    @Override
    public void delete(String key) {
        try {
            objects.delete(key);
        } catch (com.jeeklee.loft.shared.storage.ObjectStoreException e) {
            throw new ObjectStoreException("Object storage unavailable", e);
        }
    }

    @Override
    public ReadUrl readUrl(String key, Duration ttl) {
        try {
            var url = objects.readUrl(key, ttl);
            return new ReadUrl(url.uri(), url.expiresAt());
        } catch (com.jeeklee.loft.shared.storage.ObjectStoreException e) {
            throw new ObjectStoreException("Object storage unavailable", e);
        }
    }
}
