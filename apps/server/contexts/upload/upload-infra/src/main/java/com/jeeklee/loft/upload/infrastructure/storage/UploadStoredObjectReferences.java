package com.jeeklee.loft.upload.infrastructure.storage;

import com.jeeklee.loft.shared.storage.StoredObjectReferences;
import com.jeeklee.loft.upload.application.repository.UploadRepository;
import com.jeeklee.loft.upload.domain.model.upload.Upload;
import org.springframework.stereotype.Component;

@Component
class UploadStoredObjectReferences implements StoredObjectReferences {
    private final UploadRepository uploads;

    UploadStoredObjectReferences(UploadRepository uploads) {
        this.uploads = uploads;
    }

    @Override
    public boolean inUse(String key) {
        return Upload.uploadOf(key)
                .flatMap(uploads::find)
                .map(upload -> upload.objectKeys().contains(key))
                .orElse(false);
    }
}
