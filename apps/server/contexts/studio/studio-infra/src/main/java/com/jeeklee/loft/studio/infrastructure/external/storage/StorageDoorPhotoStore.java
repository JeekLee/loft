package com.jeeklee.loft.studio.infrastructure.external.storage;

import com.jeeklee.loft.shared.storage.ImageObjects;
import com.jeeklee.loft.studio.application.port.DoorPhotoStore;
import org.springframework.stereotype.Component;

@Component
class StorageDoorPhotoStore implements DoorPhotoStore {
    private final ImageObjects images;

    StorageDoorPhotoStore(ImageObjects images) {
        this.images = images;
    }

    public void put(String key, byte[] png) {
        images.put(key, png, "image/png");
    }

    public byte[] read(String key) {
        return images.read(key);
    }

    public void confirm(String key) {
        images.confirm(key);
    }

    public void discard(String key) {
        images.discard(key);
    }

    public void delete(String key) {
        images.delete(key);
    }
}
