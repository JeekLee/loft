package com.jeeklee.loft.upload.api;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.upload.domain.exception.UploadErrorCode;
import com.jeeklee.loft.upload.domain.model.common.MemberId;
import com.jeeklee.loft.upload.domain.model.upload.UploadId;
import java.security.Principal;

/** Ids from the web: the logged-in principal (its name is the {@code UserId}) and upload ids in paths. */
final class UploadIds {

    private UploadIds() {}

    static MemberId owner(Principal principal) {
        return new MemberId(principal.getName());
    }

    /** An upload id from a path. Not a UUID → {@code 404 UPL-004} (no such upload). */
    static UploadId parse(String value) {
        try {
            return new UploadId(value);
        } catch (IllegalArgumentException e) {
            throw ExceptionCreator.create(UploadErrorCode.UPLOAD_NOT_FOUND, e);
        }
    }
}
