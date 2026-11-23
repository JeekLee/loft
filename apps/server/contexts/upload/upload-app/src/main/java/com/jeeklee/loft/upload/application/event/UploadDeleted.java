package com.jeeklee.loft.upload.application.event;

import com.jeeklee.loft.upload.domain.model.common.MemberId;
import com.jeeklee.loft.upload.domain.model.upload.UploadId;

/**
 * An upload is gone (its owner deleted it, or the owner's account was deleted). Published inside the deleting
 * transaction; consumers listen after commit ({@code @TransactionalEventListener(AFTER_COMMIT)}). playback removes
 * the queue items that play it (M5 P6). The stored objects are removed after commit by upload itself.
 */
public record UploadDeleted(UploadId uploadId, MemberId ownerId) {}
