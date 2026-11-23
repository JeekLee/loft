package com.jeeklee.loft.moderation.application.port;

import com.jeeklee.loft.moderation.domain.model.common.MemberId;
import java.util.Optional;

/** Active allocated studios in moderation's terms. Version zero means the photo was removed. */
public interface ReportableDoorPhotos {
    Optional<Photo> find(String studioId);

    default Optional<Photo> describe(String studioId) {
        return find(studioId);
    }

    default Optional<Photo> current(String studioId) {
        return find(studioId).filter(photo -> photo.photoVersion() > 0);
    }

    record Photo(MemberId owner, long photoVersion, String studioName, int floor, int slot) {}
}
