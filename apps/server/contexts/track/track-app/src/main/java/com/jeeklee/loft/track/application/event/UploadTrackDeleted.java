package com.jeeklee.loft.track.application.event;

import com.jeeklee.loft.track.domain.model.common.MemberId;
import com.jeeklee.loft.track.domain.model.track.TrackId;

/**
 * An upload is gone (its owner deleted it, or the owner's account was deleted). Published inside the deleting
 * transaction; consumers listen after commit ({@code @TransactionalEventListener(AFTER_COMMIT)}). playback removes
 * the queue items that play it (M5 P6). The stored objects are removed after commit by upload itself.
 */
public record UploadTrackDeleted(TrackId uploadId, MemberId ownerId) {
    public String uploadIdValue() {
        return uploadId.value();
    }
}
