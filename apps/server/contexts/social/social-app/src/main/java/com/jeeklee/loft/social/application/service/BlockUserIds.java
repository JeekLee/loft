package com.jeeklee.loft.social.application.service;

import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.shared.id.Uuids;
import com.jeeklee.loft.social.domain.model.common.UserId;

/** Canonical block path ids preserve the existing COM-400 validation. */
final class BlockUserIds {
    private BlockUserIds() {}

    static UserId viewer(String callerId) {
        return UserId.of(callerId);
    }

    static UserId parse(String value) {
        try {
            return UserId.of(Uuids.canonical(value, "MemberId"));
        } catch (IllegalArgumentException e) {
            throw ExceptionCreator.create(CommonErrorCode.INVALID_REQUEST, e);
        }
    }
}
