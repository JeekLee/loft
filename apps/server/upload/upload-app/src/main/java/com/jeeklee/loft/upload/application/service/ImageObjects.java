package com.jeeklee.loft.upload.application.service;

import com.jeeklee.loft.upload.application.port.ObjectStore;
import com.jeeklee.loft.upload.application.port.ObjectStoreException;
import com.jeeklee.loft.upload.application.repository.UploadRepository;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Small sanitized images, served through the caller's authenticated same-origin endpoint. */
@Service
public class ImageObjects {
    private final ObjectStore objects;
    private final UploadRepository uploads;

    public ImageObjects(ObjectStore objects, UploadRepository uploads) {
        this.objects = objects;
        this.uploads = uploads;
    }

    public void put(String key, byte[] bytes, String contentType) {
        if (bytes.length > 16384) throw new IllegalArgumentException("Small images only");
        try {
            Path file = Files.createTempFile("loft-image-", ".png");
            try {
                Files.write(file, bytes);
                objects.put(key, file, contentType);
            } finally {
                Files.deleteIfExists(file);
            }
        } catch (IOException e) {
            throw new ObjectStoreException("Could not store image", e);
        }
    }

    public byte[] read(String key) {
        return objects.read(key);
    }
    /** Durable retry through the existing object sweeper, independent of the caller's completed transaction. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void delete(String key) {
        uploads.queueObjectRemoval(List.of(key));
    }
}
