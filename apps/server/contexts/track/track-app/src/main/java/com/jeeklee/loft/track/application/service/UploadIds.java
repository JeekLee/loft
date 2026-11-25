package com.jeeklee.loft.track.application.service;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.track.domain.exception.TrackErrorCode;
import com.jeeklee.loft.track.domain.model.common.MemberId;
import com.jeeklee.loft.track.domain.model.track.TrackId;

/** Ids from the web: the logged-in callerId (its name is the {@code UserId}) and upload ids in paths. */
final class UploadIds {

    private UploadIds() {}

    static MemberId owner(String callerId) {
        return new MemberId(callerId);
    }

    /** An upload id from a path. Not a UUID → {@code 404 UPL-004} (no such upload). */
    static TrackId parse(String value) {
        try {
            return new TrackId(value);
        } catch (IllegalArgumentException e) {
            throw ExceptionCreator.create(TrackErrorCode.UPLOAD_NOT_FOUND, e);
        }
    }
}
