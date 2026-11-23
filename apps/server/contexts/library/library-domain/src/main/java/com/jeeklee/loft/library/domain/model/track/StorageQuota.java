package com.jeeklee.loft.library.domain.model.track;

import com.jeeklee.loft.library.domain.exception.TrackErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;

/** The per-person storage budget: mp3s and covers together at most {@value TrackLimits#QUOTA_BYTES} bytes. */
public final class StorageQuota {

    private StorageQuota() {}

    /**
     * Checks that {@code addedBytes} more still fit next to {@code usedBytes}.
     *
     * @throws com.jeeklee.loft.shared.exception.ConflictException {@code UPL-003} when the total would pass 200 MB
     */
    public static void requireRoom(long usedBytes, long addedBytes) {
        if (addedBytes > 0 && usedBytes + addedBytes > TrackLimits.QUOTA_BYTES) {
            throw ExceptionCreator.create(TrackErrorCode.QUOTA_EXCEEDED);
        }
    }
}
