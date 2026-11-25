package com.jeeklee.loft.moderation.api.controller;

import com.jeeklee.loft.moderation.domain.model.common.MemberId;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.security.Principal;

/** User ids from the web: the logged-in principal (its name is the {@code UserId}) and ids in paths or bodies. */
final class MemberIds {

    private MemberIds() {}

    static MemberId viewer(Principal principal) {
        return new MemberId(principal.getName());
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
