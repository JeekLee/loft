package com.jeeklee.loft.moderation.application.service;

import com.jeeklee.loft.moderation.domain.model.common.MemberId;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;

/** User ids from the web: the logged-in callerId (its name is the {@code UserId}) and ids in paths or bodies. */
final class MemberIds {

    private MemberIds() {}

    static MemberId viewer(String callerId) {
        return new MemberId(callerId);
    }

    /** An id the client sent. Not a UUID → {@code 400 COM-400}. */
    static MemberId parse(String value) {
        try {
            return new MemberId(value);
        } catch (IllegalArgumentException e) {
            throw ExceptionCreator.create(CommonErrorCode.INVALID_REQUEST, e);
        }
    }
}
