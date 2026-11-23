package com.jeeklee.loft.upload.domain.model.upload;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.upload.domain.exception.UploadErrorCode;

/** The per-person storage budget: mp3s and covers together at most {@value UploadLimits#QUOTA_BYTES} bytes. */
public final class StorageQuota {

    private StorageQuota() {}

    /**
     * Checks that {@code addedBytes} more still fit next to {@code usedBytes}.
     *
     * @throws com.jeeklee.loft.shared.exception.ConflictException {@code UPL-003} when the total would pass 200 MB
     */
    public static void requireRoom(long usedBytes, long addedBytes) {
        if (addedBytes > 0 && usedBytes + addedBytes > UploadLimits.QUOTA_BYTES) {
            throw ExceptionCreator.create(UploadErrorCode.QUOTA_EXCEEDED);
        }
    }
}
