package com.jeeklee.loft.library.infrastructure.external.storage;

import com.jeeklee.loft.library.application.repository.TrackRepository;
import com.jeeklee.loft.library.domain.model.track.UploadTrack;
import com.jeeklee.loft.shared.storage.StoredObjectReferences;
import org.springframework.stereotype.Component;

@Component
class TrackStoredObjectReferences implements StoredObjectReferences {
    private final TrackRepository uploads;

    TrackStoredObjectReferences(TrackRepository uploads) {
        this.uploads = uploads;
    }

    @Override
    public boolean inUse(String key) {
        return UploadTrack.trackOf(key)
                .flatMap(uploads::find)
                .map(upload -> upload.objectKeys().contains(key))
                .orElse(false);
    }
}
