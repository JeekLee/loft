package com.jeeklee.loft.studio.infrastructure.external.storage;

import com.jeeklee.loft.shared.setting.storage.ImageObjects;
import com.jeeklee.loft.studio.application.port.DoorPhotoStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class StorageDoorPhotoStore implements DoorPhotoStore {
    private final ImageObjects imageObjects;

    public void put(String key, byte[] png) {
        imageObjects.put(key, png, "image/png");
    }

    public byte[] read(String key) {
        return imageObjects.read(key);
    }

    public void confirm(String key) {
        imageObjects.confirm(key);
    }

    public void discard(String key) {
        imageObjects.discard(key);
    }

    public void delete(String key) {
        imageObjects.delete(key);
    }
}
