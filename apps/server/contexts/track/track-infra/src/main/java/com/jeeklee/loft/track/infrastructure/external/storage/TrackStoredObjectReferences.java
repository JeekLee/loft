package com.jeeklee.loft.track.infrastructure.external.storage;

import com.jeeklee.loft.shared.setting.storage.StoredObjectReferences;
import com.jeeklee.loft.track.application.repository.TrackRepository;
import com.jeeklee.loft.track.domain.model.track.UploadTrack;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class TrackStoredObjectReferences implements StoredObjectReferences {
    private final TrackRepository trackRepository;

    @Override
    public boolean inUse(String key) {
        return UploadTrack.trackOf(key)
                .flatMap(trackRepository::find)
                .map(upload -> upload.objectKeys().contains(key))
                .orElse(false);
    }
}
